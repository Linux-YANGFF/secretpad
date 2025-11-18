package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.errorcode.*;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.constant.KusciaDataSourceConstants;
import org.secretflow.secretpad.common.constant.ServingConstants;
import org.secretflow.secretpad.common.util.*;
import org.secretflow.secretpad.manager.integration.data.DataManager;
import org.secretflow.secretpad.manager.integration.serving.AbstractKusciaServingManager;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.constant.JobConstants;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;
import org.secretflow.secretpad.service.model.serving.*;
import org.secretflow.v1alpha1.kusciaapi.Serving;
import org.secretflow.v1alpha1.kusciaapi.Domaindata;
import org.secretflow.v1alpha1.kusciaapi.Serving.QueryServingResponseData;
import org.secretflow.secretpad.service.util.CSVUtils;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import static org.secretflow.secretpad.service.util.JobUtils.parseMemorySize;
import org.secretflow.secretpad.service.model.fi.*;
import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.persistence.model.ResultKind;
import secretflow.serving.kuscia.ServingConfig;
import secretflow.serving.*;

import com.google.common.collect.ImmutableMap;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.util.StringUtils;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.file.Paths;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.util.JsonFormat;
import com.secretflow.spec.v1.IndividualTable;
import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Autowired;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;

import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

import java.io.IOException;
import java.io.FileWriter;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import com.opencsv.CSVWriter;

/**
 * 联合预测服务实现
 * 
 * @author yangfangfan
 * @date 2025/04/28
 */
@Slf4j
@Configuration
@Service
public class FiServingServiceImpl extends AbstractKusciaServingManager implements FiServingService {

    // 协议常量
    private static final String PROTOCOL_HTTP = "http";
    
    // URL常量
    private static final String HTTP_PREFIX = "http://";
    private static final String DEFAULT_PORT = ":80";
    private static final String PREDICTION_API_PATH = "/PredictionService/Predict";
    
    // HTTP头常量
    private static final String HEADER_HOST = "Host";
    private static final String HEADER_KUSCIA_SOURCE = "Kuscia-Source";
    private static final String HEADER_CONTENT_TYPE = "Content-Type";
    private static final String CONTENT_TYPE_JSON = "application/json";
    
    // 服务状态常量
    private static final String SERVICE_STATUS_AVAILABLE = "Available";
    private static final int BATCH_SIZE = 1000; // Process 1000 records per batch
    private static final int MAX_RETRIES = 3;
    
    private static final String SERVICE_ENDPOINT_NAME = "service";
    
    // JSON字段常量
    private static final String JSON_FIELD_SERVICE_SPEC = "service_spec";
    private static final String JSON_FIELD_ID = "id";
    private static final String JSON_FIELD_FS_PARAMS = "fs_params";
    private static final String JSON_FIELD_QUERY_DATAS = "query_datas";
    private static final String JSON_FIELD_RESULTS = "results";
    private static final String JSON_FIELD_SCORES = "scores";
    private static final String JSON_FIELD_VALUE = "value";
    
    // 超时和批处理常量
    private static final int CONNECTION_TIMEOUT_MILLIS = 30 * 1000;
    private static final int READ_TIMEOUT_SECONDS = 30;
    private static final int WRITE_TIMEOUT_SECONDS = 60;
    private static final int DEFAULT_BUFFER_SIZE = 8192; // 8KB buffer for file operations
    
    @Autowired
    private ProjectModelServiceRepository projectModelServiceRepository;
    @Autowired
    private NodeRepository nodeRepository;
    @Autowired
    private EnvService envService;
    @Autowired
    private FiProjectJobRepository fiProjectJobRepository;
    @Autowired
    private ProjectResultRepository projectResultRepository;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    @Value("${secretpad.serving.ready-timeout-seconds:1800}")
    private int servingReadyTimeoutSeconds;
    @Value("${secretpad.gateway}")
    private String kusciaLiteGateway;
    @Value("${secretpad.data.dir-path:/app/data/}")
    private String storeDir;
    @Value("${secretpad.center-platform-service::secretpad.master.svc}")
    private String centerPlatformService;
    @Resource
    private DataManager dataManager;

    
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    // 幂等性保护：跟踪正在执行的预测任务
    private final ConcurrentHashMap<String, AtomicBoolean> executingPredictions = new ConcurrentHashMap<>();
    // 幂等性保护：跟踪正在创建的Serving
    private final ConcurrentHashMap<String, AtomicBoolean> creatingServings = new ConcurrentHashMap<>();
    
    private final JsonFormat.TypeRegistry typeRegistry = JsonFormat.TypeRegistry.newBuilder()
            .add(IndividualTable.getDescriptor()).build();

    /**
     * Extract service endpoint from serving status
     * 
     * @param status serving status
     * @param initiatorNodeId initiator node ID
     * @return service endpoint
     * @throws SecretpadException if endpoint not found
     */
    private String extractServiceEndpoint(ServingStatusVO status, String initiatorNodeId) {
        return status.getPartyStatuses().stream()
                .filter(party -> party.getNodeId().equals(initiatorNodeId))
                .findFirst()
                .map(party -> party.getEndpoints().get(SERVICE_ENDPOINT_NAME))
                .orElseThrow(() -> SecretpadException.of(ServingErrorCode.SERVING_ENDPOINT_NOT_FOUND,
                        "Service endpoint not found for initiator: " + initiatorNodeId));
    }
    
    /**
     * Extract other node ID from serving status
     * 
     * @param status serving status
     * @param initiatorNodeId initiator node ID
     * @return other node ID
     * @throws SecretpadException if other node not found
     */
    private String extractOtherNodeId(ServingStatusVO status, String initiatorNodeId) {
        return status.getPartyStatuses().stream()
                .map(ServingStatusVO.PartyStatus::getNodeId)
                .filter(nodeId -> !nodeId.equals(initiatorNodeId))
                .findFirst()
                .orElseThrow(() -> SecretpadException.of(ServingErrorCode.PARAM_ERROR,
                        "Unable to determine participant node ID"));
    }
    
    /**
     * Optimized method to write predictions to output file with complete CSV row data
     * Preserves all original columns and adds prediction result column at the end
     * 
     * @param outputFilePath output file path
     * @param headers original CSV headers
     * @param rowDataList complete row data from input CSV
     * @param predictions prediction results
     * @param outputResultColumn output result column name
     * @param isFirstBatch whether this is the first batch (for header writing)
     * @throws IOException if file writing fails
     */
    public static void writePredictionsToFileOptimized(String outputFilePath, String[] headers, 
                                               List<String[]> rowDataList, List<String> predictions,
                                               String outputResultColumn, boolean isFirstBatch) throws IOException {
        
        // Validate input parameters
        if (headers == null || rowDataList == null || predictions == null) {
            throw new IllegalArgumentException("Headers, row data and predictions cannot be null");
        }
        
        int minSize = Math.min(rowDataList.size(), predictions.size());
        if (minSize == 0) {
            log.warn("No data to write - row data or predictions list is empty");
            return;
        }
        
        if (isFirstBatch) {
            // For first batch, create new file with extended headers
            try (FileWriter fileWriter = new FileWriter(outputFilePath, StandardCharsets.UTF_8);
                 BufferedWriter bufferedWriter = new BufferedWriter(fileWriter, DEFAULT_BUFFER_SIZE);
                 CSVWriter csvWriter = new CSVWriter(bufferedWriter)) {
                
                // Remove quotes from output column name if present
                String cleanedColumnName = outputResultColumn;
                if (cleanedColumnName != null && cleanedColumnName.length() >= 2
                    && cleanedColumnName.startsWith("\"") && cleanedColumnName.endsWith("\"")) {
                    cleanedColumnName = cleanedColumnName.substring(1, cleanedColumnName.length() - 1);
                }
                
                // Create extended headers with prediction column
                String[] extendedHeaders = new String[headers.length + 1];
                System.arraycopy(headers, 0, extendedHeaders, 0, headers.length);
                extendedHeaders[headers.length] = cleanedColumnName;
                
                // Write extended headers
                csvWriter.writeNext(extendedHeaders);
                
                // Stream write complete row data with predictions
                writeCompleteRowsStreaming(csvWriter, rowDataList, predictions, minSize);
                csvWriter.flush();
            }
        } else {
            // For subsequent batches, append data without headers
            try (FileWriter fileWriter = new FileWriter(outputFilePath, StandardCharsets.UTF_8, true);
                 BufferedWriter bufferedWriter = new BufferedWriter(fileWriter, DEFAULT_BUFFER_SIZE);
                 CSVWriter csvWriter = new CSVWriter(bufferedWriter)) {
                
                // Stream write complete row data with predictions
                writeCompleteRowsStreaming(csvWriter, rowDataList, predictions, minSize);
                csvWriter.flush();
            }
        }
        
        log.debug("Successfully wrote {} prediction records to file: {}", minSize, outputFilePath);
    }
    
    /**
     * Stream write complete CSV rows with predictions appended
     * This preserves all original columns and adds prediction result at the end
     * 
     * @param csvWriter CSV writer instance
     * @param rowDataList Complete row data from input CSV
     * @param predictions Predictions list
     * @param size Number of records to write
     * @throws IOException If writing fails
     */
    private static void writeCompleteRowsStreaming(CSVWriter csvWriter, List<String[]> rowDataList,
                                                  List<String> predictions, int size) throws IOException {
        // Direct streaming write without intermediate ArrayList creation
        for (int i = 0; i < size; i++) {
            String[] originalRow = rowDataList.get(i);
            String prediction = predictions.get(i);

            // Create extended row with prediction appended
            String[] extendedRow = new String[originalRow.length + 1];
            System.arraycopy(originalRow, 0, extendedRow, 0, originalRow.length);
            extendedRow[originalRow.length] = prediction;
            
            csvWriter.writeNext(extendedRow);
            
            // Periodic flush for large datasets to prevent memory buildup
            if (i > 0 && i % BATCH_SIZE == 0) {
                csvWriter.flush();
            }
        }
    }
    
    private static class ServingConfigInfo {
        private final List<Serving.ServingParty> servingParties;
        private final List<String> servingPartiesStr;
        private final String servingInputConfig;
        private final String initiator;
        
        public ServingConfigInfo(List<Serving.ServingParty> servingParties, 
                               List<String> servingPartiesStr,
                               String servingInputConfig,
                               String initiator) {
            this.servingParties = servingParties;
            this.servingPartiesStr = servingPartiesStr;
            this.servingInputConfig = servingInputConfig;
            this.initiator = initiator;
        }
    }
 
    /**
     * Build prediction request headers
     * 
     * @param endpoint service endpoint
     * @return headers map
     */
    private Map<String, String> buildPredictionHeaders(String endpoint) {
        Map<String, String> headers = new HashMap<>();
        headers.put(HEADER_HOST, endpoint);
        headers.put(HEADER_KUSCIA_SOURCE, envService.getPlatformNodeId());
        headers.put(HEADER_CONTENT_TYPE, CONTENT_TYPE_JSON);
        return headers;
    }
    
    /**
     * Process data in batches with streaming approach to prevent memory overflow
     * Implements true streaming processing with immediate write-through pattern
     * 
     * @param servingId serving ID
     * @param initiatorNodeId initiator node ID
     * @param otherNodeId other node ID
     * @param inputFilePath input file path
     * @param inputColumnName input column name
     * @param outputResultColumn output result column name
     * @param predictionUrl prediction URL
     * @param headers request headers
     * @throws Exception if processing fails
     */
    private void processDataInBatches(String servingId, String initiatorNodeId, String otherNodeId,
                                    String inputFilePath, String inputColumnName,
                                    String outputResultColumn, String predictionUrl,
                                    Map<String, String> headers) throws Exception {
        
        // Create WebClient for HTTP requests with optimized configuration
        WebClient webClient = createOptimizedWebClient();
        
        // Initialize streaming processing with memory-efficient approach
        AtomicInteger batchCounter = new AtomicInteger(0);
        AtomicInteger totalProcessedRecords = new AtomicInteger(0);
        String outFileName =  Paths.get(storeDir, initiatorNodeId, DatatableConstants.FI_RESULT_TABLE_PREFIX + servingId + 
                                        DatatableConstants.FI_RESULT_TABLE_SUFFIX).toString();
        
        log.info("Starting streaming prediction processing for file: {}, batch size: {}", inputFilePath, BATCH_SIZE);
        
        try {
            // Use optimized CSVUtils with streaming callback for memory efficiency
            CSVUtils.processFullRowDataInBatchesOptimized(inputFilePath, inputColumnName, BATCH_SIZE, (csvHeaders, rowDataList, inputDataList) -> {
                int currentBatchIndex = batchCounter.getAndIncrement();
                
                try {
                    // Validate batch data
                    if (inputDataList == null || inputDataList.isEmpty() || rowDataList == null || rowDataList.isEmpty()) {
                        log.warn("Empty or null batch {} encountered, skipping processing", currentBatchIndex);
                        return;
                    }
                    
                    log.debug("Processing batch {}: {} records", currentBatchIndex, inputDataList.size());
                    
                    // Build prediction request with memory-conscious approach
                    Map<String, Object> requestBody = buildPredictionRequestBody(servingId, initiatorNodeId, otherNodeId, inputDataList);
                    
                    // Execute prediction with streaming response handling
                    List<String> predictions = executePredictionWithStreamingResponse(webClient, predictionUrl, headers, requestBody);
                    
                    // Immediate write-through to prevent memory accumulation
                    writePredictionsToFileOptimized(outFileName, csvHeaders, rowDataList, predictions, 
                                                  outputResultColumn, currentBatchIndex == 0);

                    int processedInBatch = Math.min(inputDataList.size(), predictions.size());
                    totalProcessedRecords.addAndGet(processedInBatch);
                    
                    log.info("Batch {} completed: {} input records, {} predictions, total processed: {}", 
                            currentBatchIndex, inputDataList.size(), predictions.size(), totalProcessedRecords.get());
                    
                    inputDataList.clear();
                    predictions.clear();
                    requestBody.clear();
                    
                } catch (Exception e) {
                    log.error("Critical error processing batch {}: {}", currentBatchIndex, e.getMessage(), e);
                    throw new RuntimeException(String.format("Batch %d processing failed: %s", currentBatchIndex, e.getMessage()), e);
                }
            });
            
            log.info("Stream prediction processing completed successfully. Total records processed: {}, results written to: {}", 
                    totalProcessedRecords.get(), outFileName);
                    
        } catch (Exception e) {
            log.error("Stream prediction processing failed: {}", e.getMessage(), e);
            throw new Exception("Stream prediction processing failed", e);
        } finally {
            // Cleanup WebClient resources
            if (webClient != null) {
                // WebClient cleanup is handled by Spring's lifecycle management
                log.debug("WebClient resources cleanup completed");
            }
        }
    }
    
    /**
     * Execute prediction with streaming response handling to prevent memory overflow
     * This method replaces executePredictionWithRetry for better memory management
     * 
     * @param webClient WebClient instance
     * @param url prediction URL
     * @param headers request headers
     * @param requestBody request body
     * @return prediction results list
     * @throws Exception if prediction fails
     */
    private List<String> executePredictionWithStreamingResponse(WebClient webClient, String url,
                                                               Map<String, String> headers,
                                                               Map<String, Object> requestBody) throws Exception {
        
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                log.debug("Executing prediction request, attempt {}/{}", attempt, MAX_RETRIES);
                
                // Execute request with streaming response handling
                String response = webClient.post()
                        .uri(url)
                        .headers(httpHeaders -> headers.forEach(httpHeaders::set))
                        .bodyValue(requestBody)
                        .retrieve()
                        .onStatus(HttpStatusCode::isError, clientResponse -> {
                            return clientResponse.bodyToMono(String.class)
                                    .flatMap(errorBody -> {
                                        String errorMsg = String.format("HTTP %d: %s", 
                                                clientResponse.statusCode().value(), errorBody);
                                        return Mono.error(new RuntimeException(errorMsg));
                                    });
                        })
                        .bodyToMono(String.class)
                        .block();
                
                // Parse response with memory-efficient approach
                List<String> predictions = parsePredictionResponse(response);
                
                if (predictions == null || predictions.isEmpty()) {
                    log.warn("Empty prediction response received on attempt {}", attempt);
                    if (attempt == MAX_RETRIES) {
                        throw new RuntimeException("All prediction attempts returned empty results");
                    }
                    continue;
                }
                
                log.debug("Prediction request successful on attempt {}, received {} predictions", attempt, predictions.size());
                return predictions;
                
            } catch (Exception e) {
                log.warn("Prediction attempt {}/{} failed: {}", attempt, MAX_RETRIES, e.getMessage());
                
                if (attempt == MAX_RETRIES) {
                    throw new Exception(String.format("Prediction failed after %d attempts: %s", MAX_RETRIES, e.getMessage()), e);
                }
                
                // Exponential backoff with jitter
                try {
                    long backoffMs = (long) (Math.pow(2, attempt - 1) * 1000 + Math.random() * 1000);
                    Thread.sleep(Math.min(backoffMs, 10000)); // Cap at 10 seconds
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new Exception("Prediction retry interrupted", ie);
                }
            }
        }
        
        throw new Exception("Prediction execution failed - should not reach here");
    }
    
    /**
     * Create optimized WebClient for HTTP requests
     * 
     * @return configured WebClient
     */
    private static WebClient createOptimizedWebClient() {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECTION_TIMEOUT_MILLIS)
                .doOnConnected(conn -> conn
                        .addHandlerLast(new ReadTimeoutHandler(READ_TIMEOUT_SECONDS))
                        .addHandlerLast(new WriteTimeoutHandler(WRITE_TIMEOUT_SECONDS)));
        
        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }

    @Override
    public String createServing(String projectId, String modelId, String jobId,
                               List<PredictModelServingRequest.PartyConfig> partyConfigs) {
        if (!hasServingCreationPermission(partyConfigs)) {
            log.debug("Skip serving creation: no permission, platformType={}, nodeId={}", 
                    platformType, envService.getPlatformNodeId());
            return jobId;
        }
        
        // 幂等性保护：检查是否已存在或正在创建
        Optional<ProjectModelServingDO> existingServing = projectModelServiceRepository.findById(jobId);
        if (existingServing.isPresent()) {
            log.info("Serving already exists, returning existing servingId: {}", jobId);
            return jobId;
        }
        
        AtomicBoolean isCreating = creatingServings.computeIfAbsent(jobId, k -> new AtomicBoolean(false));
        if (!isCreating.compareAndSet(false, true)) {
            log.warn("Serving creation already in progress for servingId={}, waiting for completion", jobId);
            // 等待其他线程完成创建
            waitForServingCreation(jobId);
            return jobId;
        }
        
        String targetNode = getTargetNode(partyConfigs.stream()
                .map(PredictModelServingRequest.PartyConfig::getNodeId)
                .collect(Collectors.toSet()));
        
        try {
            ServingConfigInfo configInfo = processPartyConfigs(projectId, modelId, jobId, partyConfigs, targetNode);
            createKusciaServingWithManager(jobId, configInfo);
            saveServingToDatabase(projectId, jobId, configInfo);
            
            return jobId;
        } catch (Exception e) {
            log.error("Create serving failed: projectId={}, modelId={}", projectId, modelId, e);
            
            throw SecretpadException.of(ServingErrorCode.CREATE_SERVING_ERROR, e.getMessage());
        } finally {
            creatingServings.remove(jobId);
        }
    }

    private String buildPredictionUrl() {
        return HTTP_PREFIX + kusciaLiteGateway + PREDICTION_API_PATH;
    }
    
    @Override
    public ServingStatusVO queryServingStatus(String servingId) {
        try {
            Serving.QueryServingRequest queryRequest = Serving.QueryServingRequest.newBuilder()
                    .setServingId(servingId)
                    .build();
            
            Serving.QueryServingResponse response = super.query(queryRequest);
            
            if (response.getStatus().getCode() != 0 || !response.hasData()) {
                if (PlatformTypeEnum.EDGE.name().equals(platformType)) {
                    log.debug("Edge node serving not found: servingId={}", servingId);
                    return null;
                }
                throw SecretpadException.of(ServingErrorCode.QUERY_SERVING_ERROR, 
                        "Query serving failed: " + response.getStatus().getMessage());
            }
            
            return buildServingStatusVO(servingId, response.getData());
            
        } catch (Exception e) {
            if (PlatformTypeEnum.EDGE.name().equals(platformType)) {
                log.debug("Edge node query exception: servingId={}", servingId);
                return null;
            }
            log.error("Query serving status failed: servingId={}", servingId, e);
            throw SecretpadException.of(ServingErrorCode.QUERY_SERVING_ERROR, 
                    "Query serving status failed: " + e.getMessage());
        }
    }
    
    public void deleteServing(String servingId) {
        log.info("Starting serving deletion: servingId={}", servingId);
        
        try {
            // Check permissions
            if (!hasServingDeletionPermission(servingId)) {
                if (PlatformTypeEnum.EDGE.name().equals(platformType)) {
                    log.debug("Skip serving deletion: no permission, servingId={}", servingId);
                    return;
                }
                throw SecretpadException.of(ServingErrorCode.DELETE_SERVING_ERROR, 
                        "No permission to delete serving");
            }
            
            // Check if serving exists in database
            Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(servingId);
            if (servingOpt.isEmpty()) {
                log.info("Serving not found in database, skip deletion: servingId={}", servingId);
                return;
            }
            
            boolean kusciaDeleteSuccess = false;
            
            // Step 1: Try to delete from Kuscia
            try {
                Serving.DeleteServingRequest deleteRequest = Serving.DeleteServingRequest.newBuilder()
                        .setServingId(servingId)
                        .build();
                
                super.delete(deleteRequest);
                kusciaDeleteSuccess = true;
                log.info("Kuscia serving deleted successfully: servingId={}", servingId);
            } catch (Exception e) {
                // Log warning but continue to delete database record
                log.warn("Failed to delete Kuscia serving (will still delete DB record): servingId={}, error={}", 
                        servingId, e.getMessage());
                // Don't throw here - we still want to cleanup DB record
            }
            
            // Step 2: Delete from database (always attempt, even if Kuscia delete failed)
            try {
                projectModelServiceRepository.deleteById(servingId);
                log.info("Database serving record deleted successfully: servingId={}", servingId);
            } catch (Exception e) {
                log.error("Failed to delete serving from database: servingId={}, error={}", 
                        servingId, e.getMessage(), e);
                // Only throw if this is a critical error
                throw SecretpadException.of(ServingErrorCode.DELETE_SERVING_ERROR, 
                        "Failed to delete serving from database: " + e.getMessage());
            }
            
            // Log final status
            if (kusciaDeleteSuccess) {
                log.info("Serving deletion completed successfully (Kuscia + DB): servingId={}", servingId);
            } else {
                log.warn("Serving deletion partially completed (DB only, Kuscia failed): servingId={}", servingId);
            }
            
        } catch (SecretpadException e) {
            // Re-throw SecretpadException as-is
            throw e;
        } catch (Exception e) {
            if (PlatformTypeEnum.EDGE.name().equals(platformType)) {
                log.debug("Edge node delete exception ignored: servingId={}", servingId);
                return;
            }
            log.error("Delete serving failed with unexpected error: servingId={}", servingId, e);
            throw SecretpadException.of(ServingErrorCode.DELETE_SERVING_ERROR, 
                    "Delete serving failed: " + e.getMessage());
        }
    }
    
    /**
     * 构建预测请求体
     */
    public static Map<String, Object> buildPredictionRequestBody(String servingId, String initiatorNodeId, 
                                                        String otherNodeId, List<String> queryData) {
        Map<String, Object> requestBody = new HashMap<>();
        Map<String, Object> serviceSpec = new HashMap<>();
        serviceSpec.put(JSON_FIELD_ID, servingId);
        requestBody.put(JSON_FIELD_SERVICE_SPEC, serviceSpec);
        
        Map<String, Object> fsParams = new HashMap<>();
        fsParams.put(initiatorNodeId, Map.of(JSON_FIELD_QUERY_DATAS, queryData));
        fsParams.put(otherNodeId, Map.of(JSON_FIELD_QUERY_DATAS, queryData));
        requestBody.put(JSON_FIELD_FS_PARAMS, fsParams);
        
        return requestBody;
    }
    
    /**
     * 解析预测响应
     */
    public List<String> parsePredictionResponse(String response) throws IOException {
        List<String> results = new ArrayList<>();
        JsonNode rootNode = objectMapper.readTree(response);
        for (JsonNode result : rootNode.path(JSON_FIELD_RESULTS)) {
            for (JsonNode score : result.path(JSON_FIELD_SCORES)) {
                results.add(score.path(JSON_FIELD_VALUE).asText());
            }
        }
        return results;
    }
    
    /**
     * Execute stream prediction and write results to file
     * Processes large datasets in batches to optimize memory usage and performance
     * 
     * @param servingId serving identifier for prediction service
     * @param initiatorNodeId initiator node identifier
     * @param inputFilePath path to input CSV file containing data to predict
     * @param inputColumnName column name to extract data from input file
     * @param outputFilePath path to output CSV file to write results
     * @param outputJoinIdColumn column name for join ID in output file
     * @param outputResultColumn column name for prediction results in output file
     * @throws SecretpadException if prediction execution fails
     */
    @Override
    public void executeStreamPrediction(String servingId, String projectId, String initiatorNodeId,
                                       String inputFilePath, String inputColumnName,
                                       String outputResultColumn) {
        
        // Validate input parameters
        if (!StringUtils.hasText(servingId)) {
            throw new IllegalArgumentException("Serving ID cannot be empty");
        }
        if (!StringUtils.hasText(initiatorNodeId)) {
            throw new IllegalArgumentException("Initiator node ID cannot be empty");
        }
        if (!StringUtils.hasText(inputFilePath)) {
            throw new IllegalArgumentException("Input file path cannot be empty");
        }
        if (!StringUtils.hasText(inputColumnName)) {
            throw new IllegalArgumentException("Input column name cannot be empty");
        }
        
        // Idempotency protection for concurrent executions
        String executionKey = servingId + ":" + initiatorNodeId;
        AtomicBoolean isExecuting = executingPredictions.computeIfAbsent(executionKey, k -> new AtomicBoolean(false));
        if (!isExecuting.compareAndSet(false, true)) {
            log.warn("Stream prediction already in progress: servingId={}, initiatorNodeId={}", servingId, initiatorNodeId);
            throw SecretpadException.of(FiErrorCode.FI_PREDICTION_CONCURRENT_FAILED, 
                    "Stream prediction already in progress for serving: " + servingId);
        }
        
        try {
            log.info("Starting stream prediction: servingId={}, inputFile={}", 
                    servingId, inputFilePath);
            
            // Get serving status and validate service availability
            ServingStatusVO status = queryServingStatus(servingId);
            if (status == null || !SERVICE_STATUS_AVAILABLE.equals(status.getState())) {
                throw SecretpadException.of(ServingErrorCode.SERVING_NOT_AVAILABLE, 
                        "Serving service is not available: " + servingId);
            }
            
            // Extract endpoint and other node information
            String endpoint = extractServiceEndpoint(status, initiatorNodeId);
            String otherNodeId = extractOtherNodeId(status, initiatorNodeId);
            
            // Build prediction URL and headers
            String predictionUrl = buildPredictionUrl();
            Map<String, String> headers = buildPredictionHeaders(endpoint);
            
            // Process data in batches and execute predictions
            processDataInBatches(servingId, initiatorNodeId, otherNodeId, inputFilePath, 
                               inputColumnName, outputResultColumn, predictionUrl, headers);
            
            // Save project result for P2P deployment
            try {
                String resultFileName = DatatableConstants.generateFiResultFileName(servingId);
                ProjectResultDO.UPK upk = new ProjectResultDO.UPK(
                        projectId, 
                        ResultKind.FedTable, 
                        initiatorNodeId, 
                        resultFileName);
                
                ProjectResultDO projectResult = ProjectResultDO.builder()
                        .upk(upk)
                        .jobId(servingId)
                        .taskId(servingId)
                        .build();
                
                projectResultRepository.save(projectResult);
                log.info("Project result saved for P2P deployment: servingId={}, projectId={}, nodeId={}", 
                        servingId, projectId, initiatorNodeId);
            } catch (Exception e) {
                log.error("Failed to save project result for P2P deployment: servingId={}, error={}", 
                        servingId, e.getMessage(), e);
                // Don't throw exception to avoid breaking the main flow
            }

            log.info("Stream prediction completed successfully: servingId={}", 
                    servingId);
            
        } catch (Exception e) {
            log.error("Stream prediction failed: servingId={}, error={}", servingId, e.getMessage(), e);
            throw SecretpadException.of(FiErrorCode.FI_PREDICTION_EXECUTION_FAILED, e, 
                    "Stream prediction execution failed: " + e.getMessage());
        } finally {
            executingPredictions.remove(executionKey);
        }
    }

    public boolean waitForServingReady(String servingId) {
        long startTime = System.currentTimeMillis();
        long timeoutMillis = servingReadyTimeoutSeconds * 1000L;
        String lastState = null;

        while (System.currentTimeMillis() - startTime < timeoutMillis) {
            long elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
            
            try {
                var status = queryServingStatus(servingId);
                String currentState = status.getState();
                
                if (!Objects.equals(lastState, currentState)) {
                    log.info("Serving status changed: servingId={}, state: {} -> {}, elapsed: {}s", 
                            servingId, lastState, currentState, elapsedSeconds);
                    lastState = currentState;
                }
                
                if (status.isAvailable()) {
                    log.info("Serving ready: servingId={}, elapsed: {}s", servingId, elapsedSeconds);
                    return true;
                }
                
                if ("Failed".equals(currentState)) {
                    log.warn("Serving startup failed: servingId={}, elapsed: {}s", 
                            servingId, elapsedSeconds);
                    return false;
                }
                
                Thread.sleep(3000);
                
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Serving status check interrupted: servingId={}, elapsed: {}s, error: {}", 
                        servingId, elapsedSeconds, e.getMessage());
                return false;
            } catch (SecretpadException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Serving status query failed: servingId={}, elapsed: {}s, error: {}", 
                        servingId, elapsedSeconds, e.getMessage());
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    log.warn("Serving status check interrupted: servingId={}, elapsed: {}s, error: {}", 
                            servingId, elapsedSeconds, ie.getMessage());
                    return false;
                }
            }
        }
        
        long totalElapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
        String errorMsg = String.format("Serving startup timeout: servingId=%s, timeout=%ds, elapsed=%ds", 
                servingId, servingReadyTimeoutSeconds, totalElapsedSeconds);
        log.error(errorMsg);
        return false;
    }

    
    /**
     * Execute stream prediction with status notification
     * This method extends the basic stream prediction with job status updates
     * 
     * @param servingId serving identifier for prediction service
     * @param initiatorNodeId initiator node identifier
     * @param inputFilePath path to input CSV file containing data to predict
     * @param inputColumnName column name to extract data from input file
     * @param outputResultColumn column name for prediction results in output file
     * @throws SecretpadException if prediction execution fails
     */
    @Override
    public void executeStreamPredictionWithStatusNotification(String servingId, String projectId, String initiatorNodeId,
                                                            String inputFilePath, String inputColumnName,
                                                            String outputResultColumn) {
        log.info("Starting stream prediction with status notification: servingId={}", servingId);
        
        try {
            // Execute the standard stream prediction
            executeStreamPrediction(servingId, projectId, initiatorNodeId, inputFilePath, inputColumnName, outputResultColumn);
            
            // Notify job success after successful prediction
            notifyJobSuccess(servingId);
            log.info("Stream prediction with status notification completed successfully: servingId={}", 
                    servingId);
            
        } catch (Exception e) {
            log.error("Stream prediction with status notification failed: servingId={}, error={}", 
                    servingId, e.getMessage(), e);
            notifyJobFailure(servingId, e.getMessage());
            throw e; // Re-throw to maintain error handling behavior
        }
    }
    
    /**
     * Wait for serving creation to complete with timeout and status checking
     * 
     * @param servingId serving identifier to wait for
     * @throws SecretpadException if interrupted or timeout occurs
     */
    private void waitForServingCreation(String servingId) {
        if (!StringUtils.hasText(servingId)) {
            throw new IllegalArgumentException("Serving ID cannot be null or empty");
        }
        
        final int maxWaitTimeMs = 30000; // 30 seconds maximum wait time
        final int checkIntervalMs = 500;  // Check every 500 milliseconds
        int elapsedTimeMs = 0;
        
        log.debug("Waiting for serving creation to complete: servingId={}", servingId);
        
        while (elapsedTimeMs < maxWaitTimeMs) {
            if (!creatingServings.containsKey(servingId) || 
                projectModelServiceRepository.findById(servingId).isPresent()) {
                log.debug("Serving creation completed: servingId={}, elapsedTime={}ms", 
                         servingId, elapsedTimeMs);
                return;
            }
            
            try {
                Thread.sleep(checkIntervalMs);
                elapsedTimeMs += checkIntervalMs;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Wait for serving creation interrupted: servingId={}", servingId, e);
                throw SecretpadException.of(ConcurrentErrorCode.TASK_INTERRUPTED_ERROR, e,
                        "Wait for serving creation interrupted");
            }
        }
        
        // Timeout occurred
        log.warn("Timeout waiting for serving creation: servingId={}, maxWaitTime={}ms", 
                servingId, maxWaitTimeMs);
        throw SecretpadException.of(ServingErrorCode.SERVING_TIMEOUT,
                "Timeout waiting for serving creation: " + servingId);
    }
    
    /**
     * Notify job success to center node
     * 
     * @param jobId job identifier
     */
    private void notifyJobSuccess(String jobId) {
        log.info("Notifying job success to center node: jobId={}", jobId);
        notifyJobStatusToCenter(jobId, "SUCCESS", null);
    }
    
    /**
     * Notify job failure to center node
     * 
     * @param jobId job identifier
     * @param errorMessage error message describing the failure
     */
    private void notifyJobFailure(String jobId, String errorMessage) {
        log.info("Notifying job failure to center node: jobId={}, error={}", jobId, errorMessage);
        notifyJobStatusToCenter(jobId, "FAILED", errorMessage);
    }

    /**
     * Notify center node about job status change
     * 
     * @param jobId job identifier
     * @param status job status (SUCCESS, FAILED, etc.)
     * @param errorMessage error message if status is FAILED
     */
    private void notifyJobStatusToCenter(String jobId, String status, String errorMessage) {
        try {
            // Check for thread interruption before proceeding
            if (Thread.currentThread().isInterrupted()) {
                log.warn("Thread interrupted, skipping center node notification: jobId={}, status={}", jobId, status);
                Thread.currentThread().interrupt(); // Restore interrupt status
                return;
            }
            
            PlatformTypeEnum platformTypeEnum = PlatformTypeEnum.valueOf(platformType);
            if (!DeploymentModeUtils.isEdge(platformTypeEnum)) {
                log.debug("Skip center notification for non-edge deployment: jobId={}, status={}", jobId, status);
                return;
            }
            
            FiJobStatusNotificationRequest request = new FiJobStatusNotificationRequest();
            request.setJobId(jobId);
            request.setNodeId(envService.getPlatformNodeId());
            request.setStatus(status);
            request.setErrorMessage(errorMessage);
            
            String centerUrl = HTTP_PREFIX + this.kusciaLiteGateway + "/api/v1alpha1/fi/job/status/notification";
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.debug("Notifying center node: jobId={}, status={}", jobId, status);
            
            FiJobStatusNotificationResponse response = RestTemplateUtil.sendPostJson(
                    centerUrl, request, headers, FiJobStatusNotificationResponse.class);
            
            if (response.isSuccess()) {
                log.info("Center node notification successful: jobId={}, status={}", jobId, status);
            } else {
                log.warn("Center node notification failed: jobId={}, status={}, response={}", 
                        jobId, status, response != null ? response.getMessage() : "null response");
            }
            
        } catch (Exception e) {
            // Check if the exception is due to thread interruption
            if (Thread.currentThread().isInterrupted() || e.getCause() instanceof InterruptedException) {
                log.warn("Thread interrupted during center node notification: jobId={}, status={}, error={}", 
                        jobId, status, e.getMessage());
                Thread.currentThread().interrupt(); // Restore interrupt status
            } else {
                log.error("Failed to notify center node: jobId={}, status={}, error={}", 
                        jobId, status, e.getMessage(), e);
            }
        }
    }
    
    /**
     * 处理参与方配置
     */
    private ServingConfigInfo processPartyConfigs(String projectId, String modelId, String jobId,
            List<PredictModelServingRequest.PartyConfig> partyConfigs, String targetNode) {
        
        ServingConfigBuilder builder = new ServingConfigBuilder();
        
        // 处理每个参与方的配置
        partyConfigs.forEach(party -> builder.addPartyConfig(modelId, party, targetNode));
        
        return builder.build(projectId, jobId, partyConfigs);
    }
    
    /**
     * 配置构建器 - 统一处理配置构建逻辑
     */
    private class ServingConfigBuilder {
        private final List<Serving.ServingParty> servingParties = new ArrayList<>();
        private final List<String> servingPartiesStr = new ArrayList<>();
        private final ServingConfig.KusciaServingConfig.Builder kusciaConfigBuilder = ServingConfig.KusciaServingConfig.newBuilder();
        private final List<String> inputFeaturelist = new ArrayList<>();
        
        public void addPartyConfig(String modelId, PredictModelServingRequest.PartyConfig party, String targetNode) {
            String domainId = party.getNodeId();
            Map<String, String> featureMapping = processFeatures(party);
            Domaindata.DomainData domainData = dataManager.queryDomainData(domainId, modelId, targetNode);
            
            // 构建并添加配置
            kusciaConfigBuilder.putPartyConfigs(domainId, createPartyConfig(featureMapping, modelId, domainData, party));
            
            // 构建并添加服务参与方
            Serving.ServingParty servingParty = createServingParty(domainId, party);
            servingParties.add(servingParty);
            servingPartiesStr.add(ProtoUtils.toJsonString(servingParty, typeRegistry));
        }
        
        private Map<String, String> processFeatures(PredictModelServingRequest.PartyConfig party) {
            Map<String, String> featureMapping = new HashMap<>();
            party.getFeatures().forEach(feature -> {
                validateFeatureNames(feature);
                inputFeaturelist.add(feature.getOfflineName());
                featureMapping.put(feature.getOnlineName(), feature.getOfflineName());
            });
            return featureMapping;
        }
        
        private void validateFeatureNames(PredictModelServingRequest.PartyConfig.Feature feature) {
            if (!feature.getOnlineName().equals(feature.getOfflineName())) {
                throw SecretpadException.of(ServingErrorCode.PARAM_ERROR, 
                    String.format("特征名称不匹配: %s != %s", feature.getOnlineName(), feature.getOfflineName()));
            }
        }
        
        private ServingConfig.KusciaServingConfig.PartyConfig createPartyConfig(
                Map<String, String> featureMapping, String modelId, Domaindata.DomainData domainData, 
                PredictModelServingRequest.PartyConfig party) {
            return ServingConfig.KusciaServingConfig.PartyConfig.newBuilder()
                .setServerConfig(ServerConfigOuterClass.ServerConfig.newBuilder()
                    .putAllFeatureMapping(featureMapping).build())
                .setModelConfig(createModelConfig(modelId, domainData))
                .setFeatureSourceConfig(createFeatureSourceConfig(party))
                .setChannelDesc(ClusterConfigOuterClass.ChannelDesc.newBuilder()
                    .setProtocol(PROTOCOL_HTTP).build())
                .build();
        }
        
        private Serving.ServingParty createServingParty(String domainId, PredictModelServingRequest.PartyConfig party) {
            Serving.ServingParty.Builder builder = Serving.ServingParty.newBuilder()
                .setDomainId(domainId)
                .setAppImage(JobConstants.SECRETFLOW_SERVING_IMAGE);
            
            party.getResources().forEach(resource -> ServingResourceManager.addResourceToParty(resource, party.getNodeId(), builder));
            return builder.build();
        }
        
        public ServingConfigInfo build(String projectId, String jobId, 
                List<PredictModelServingRequest.PartyConfig> partyConfigs) {
            return new ServingConfigInfo(
                ServingResourceManager.optimizeResourceConfig(servingParties),
                servingPartiesStr,
                ProtoUtils.toJsonString(kusciaConfigBuilder.build(), typeRegistry),
                determineInitiator(projectId, jobId, servingParties, partyConfigs)
            );
        }
    }
    

    
    /**
     * 创建模型配置
     */
    private ModelConfigOuterClass.ModelConfig createModelConfig(String modelId, Domaindata.DomainData domainData) {
        return ModelConfigOuterClass.ModelConfig.newBuilder()
                .setModelId(modelId)
                .setBasePath("/")
                .setSourcePath(domainData.getDomaindataId())
                .setSourceType(ModelConfigOuterClass.SourceType.ST_DP)
                .build();
    }
    
    /**
     * 创建特征源配置
     */
    private FeatureConfig.FeatureSourceConfig createFeatureSourceConfig(PredictModelServingRequest.PartyConfig party) {
        FeatureConfig.FeatureSourceConfig featureSourceConfig = FeatureConfig.FeatureSourceConfig.newBuilder().build();
        String kusciaDataPath = KusciaDataSourceConstants.DEFAULT_DATA_SOURCE_PATH + "/" + party.getFeaturesCscFileName();
        return featureSourceConfig.toBuilder()
                .setCsvOpts(FeatureConfig.CsvOptions.newBuilder()
                        .setFilePath(kusciaDataPath)
                        .setIdName(party.getJoinId())
                        .build())
                .build();
    }

    /**
     * 资源管理器 - 统一处理资源配置逻辑
     */
    private static class ServingResourceManager {
        
        /**
         * 添加资源配置到参与方
         */
        public static void addResourceToParty(ResourceVO resource, String nodeId, Serving.ServingParty.Builder servingPartyBuilder) {
            validateResourceConfig(resource, nodeId);
            
            Serving.Resource.Builder resourceBuilder = Serving.Resource.newBuilder()
                    .setMinCpu(resource.getMinCPU())
                    .setMaxCpu(resource.getMaxCPU())
                    .setMinMemory(resource.getMinMemory())
                    .setMaxMemory(resource.getMaxMemory());
            
            servingPartyBuilder.addResources(resourceBuilder);
        }

        /**
         * 优化资源配置
         */
        public static List<Serving.ServingParty> optimizeResourceConfig(List<Serving.ServingParty> servingParties) {
            return servingParties.stream()
                    .map(ServingResourceManager::optimizePartyResource)
                    .collect(Collectors.toList());
        }
        
        /**
         * 优化单个参与方的资源配置
         */
        private static Serving.ServingParty optimizePartyResource(Serving.ServingParty originalParty) {
            Serving.ServingParty.Builder filteredBuilder = originalParty.toBuilder();
            filteredBuilder.clearResources();
            
            for (Serving.Resource resource : originalParty.getResourcesList()) {
                addOptimizedResource(resource, originalParty.getDomainId(), filteredBuilder);
            }
            
            return filteredBuilder.build();
        }

        /**
         * 添加优化后的资源配置
         */
        private static void addOptimizedResource(Serving.Resource resource, String domainId, Serving.ServingParty.Builder filteredBuilder) {
            ResourceValues values = parseResourceValues(resource, domainId);
            
            if (isInvalidResource(values)) {
                log.warn("无效的资源配置，节点: {}, 跳过", domainId);
                return;
            }
            
            ResourceValues optimizedValues = optimizeResourceValues(values);
            Serving.Resource optimizedResource = buildOptimizedResource(optimizedValues);
            
            filteredBuilder.addResources(optimizedResource);
        }
        
        /**
         * 解析资源值
         */
        private static ResourceValues parseResourceValues(Serving.Resource resource, String domainId) {
            return new ResourceValues(
                stringToDouble(resource.getMinCpu(), domainId),
                stringToDouble(resource.getMaxCpu(), domainId),
                parseMemorySize(resource.getMinMemory(), domainId),
                parseMemorySize(resource.getMaxMemory(), domainId)
            );
        }
        
        /**
         * 检查资源配置是否无效
         */
        private static boolean isInvalidResource(ResourceValues values) {
            return values.maxCPU == 0 && values.minCPU == values.maxCPU && 
                   values.maxMemory == 0 && values.minMemory == values.maxMemory;
        }
        
        /**
         * 优化资源值
         */
        private static ResourceValues optimizeResourceValues(ResourceValues values) {
            double minCPU = buildMinCpuValue(values.minCPU);
            double minMemory = buildMinMemoryValue(values.minMemory);
            double maxCPU = buildMaxCpuValue(values.maxCPU, minCPU);
            double maxMemory = buildMaxMemoryValue(values.maxMemory, minMemory);
            
            return new ResourceValues(minCPU, maxCPU, minMemory, maxMemory);
        }
        
        /**
         * 构建优化后的资源对象
         */
        private static Serving.Resource buildOptimizedResource(ResourceValues values) {
            return Serving.Resource.newBuilder()
                    .setMinCpu(String.valueOf(values.minCPU))
                    .setMaxCpu(String.valueOf(values.maxCPU))
                    .setMinMemory(String.valueOf(values.minMemory).concat(ServingConstants.DEFAULT_MEMORY_UNIT))
                    .setMaxMemory(String.valueOf(values.maxMemory).concat(ServingConstants.DEFAULT_MEMORY_UNIT))
                    .build();
        }
        
        /**
         * 资源值封装类
         */
        private static class ResourceValues {
            final double minCPU;
            final double maxCPU;
            final double minMemory;
            final double maxMemory;
            
            ResourceValues(double minCPU, double maxCPU, double minMemory, double maxMemory) {
                this.minCPU = minCPU;
                this.maxCPU = maxCPU;
                this.minMemory = minMemory;
                this.maxMemory = maxMemory;
            }
        }
        
        /**
         * 校验资源配置
         */
        private static void validateResourceConfig(ResourceVO resource, String nodeId) {
            double minCPU = stringToDouble(resource.getMinCPU(), nodeId);
            double maxCPU = stringToDouble(resource.getMaxCPU(), nodeId);
            if (minCPU > maxCPU || maxCPU < 0) {
                throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "CPU value setting error for nodeId: " + nodeId);
            }

            double minMemory = parseMemorySize(resource.getMinMemory(), nodeId);
            double maxMemory = parseMemorySize(resource.getMaxMemory(), nodeId);
            if (minMemory > maxMemory || maxMemory < 0) {
                throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "Memory value setting error for nodeId: " + nodeId);
            }
        }
        
        /**
         * 字符串转双精度浮点数
         */
        private static double stringToDouble(String str, String nodeId) {
            try {
                return Double.parseDouble(str);
            } catch (NumberFormatException e) {
                throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, e, "Invalid resource value for nodeId: " + nodeId);
            }
        }
        
        /**
         * 构建最小CPU值
         */
        private static double buildMinCpuValue(double minCpu) {
            return Math.max(minCpu, ServingConstants.DEFAULT_CPU);
        }
        
        /**
         * 构建最大CPU值
         */
        private static double buildMaxCpuValue(double maxCpu, double minCpu) {
            maxCpu = Math.max(maxCpu, ServingConstants.DEFAULT_CPU);
            return Math.max(maxCpu, minCpu);
        }
        
        /**
         * 构建最小内存值
         */
        private static double buildMinMemoryValue(double minMemory) {
            return Math.max(minMemory, ServingConstants.DEFAULT_MEMORY);
        }
        
        /**
         * 构建最大内存值
         */
        private static double buildMaxMemoryValue(double maxMemory, double minMemory) {
            maxMemory = Math.max(maxMemory, ServingConstants.DEFAULT_MEMORY);
            return Math.max(maxMemory, minMemory);
        }
    }
    
    /**
     * 确定发起方节点
     * 优先从FiProjectJobDO的parties字段中查找role=initiator的节点
     */
    private String determineInitiator(String projectId, String jobId, 
            List<Serving.ServingParty> servingParties, 
            List<PredictModelServingRequest.PartyConfig> partyConfigs) {
        
        // 获取FiProjectJobDO的parties字段
        String partiesJson = null;
        try {
            Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
            if (jobOptional.isPresent()) {
                partiesJson = jobOptional.get().getParties();
                log.debug("Found parties JSON for jobId {}: {}", jobId, partiesJson);
            } else {
                log.warn("FiProjectJobDO not found for jobId: {}", jobId);
            }
        } catch (Exception e) {
            log.error("Failed to get parties from FiProjectJobDO for jobId: {}, error: {}", 
                    jobId, e.getMessage(), e);
        }
        
        return DeploymentModeUtils.determineServingInitiatorWithParties(
              PlatformTypeEnum.valueOf(platformType), servingParties, partiesJson, envService
          );
    }

    /**
     * 统一的权限管理器
     */
    private static class ServingPermissionManager {
        private final PlatformTypeEnum platformType;
        private final EnvService envService;
        private final ProjectModelServiceRepository servingRepository;
        
        public ServingPermissionManager(PlatformTypeEnum platformType, EnvService envService, 
                                      ProjectModelServiceRepository servingRepository) {
            this.platformType = platformType;
            this.envService = envService;
            this.servingRepository = servingRepository;
        }
        
        public boolean hasServingCreationPermission(List<PredictModelServingRequest.PartyConfig> partyConfigs) {
            if (DeploymentModeUtils.isP2P(platformType)) {
                return partyConfigs.stream()
                        .anyMatch(config -> envService.isCurrentNodeEnvironment(config.getNodeId()));
            }
            return DeploymentModeUtils.isCentralized(platformType) && DeploymentModeUtils.isCenter(platformType);
        }
        
        public boolean hasServingDeletionPermission(String servingId) {
            if (DeploymentModeUtils.isP2P(platformType)) {
                return servingRepository.findById(servingId)
                        .map(serving -> envService.isCurrentNodeEnvironment(serving.getInitiator()))
                        .orElse(false);
            }
            return DeploymentModeUtils.isCentralized(platformType) && DeploymentModeUtils.isCenter(platformType);
        }
    }
    
    private ServingPermissionManager permissionManager;

    /**
     * Get permission manager instance with lazy initialization
     * 
     * @return permission manager instance
     */
    private ServingPermissionManager getPermissionManager() {
        if (permissionManager == null) {
            permissionManager = new ServingPermissionManager(
                PlatformTypeEnum.valueOf(platformType), 
                envService, 
                projectModelServiceRepository
            );
        }
        return permissionManager;
    }

    private boolean hasServingCreationPermission(List<PredictModelServingRequest.PartyConfig> partyConfigs) {
        return getPermissionManager().hasServingCreationPermission(partyConfigs);
    }

    private boolean hasServingDeletionPermission(String servingId) {
        return getPermissionManager().hasServingDeletionPermission(servingId);
    }
    
    /**
     * 使用AbstractKusciaServingManager创建Kuscia Serving
     */
    private Serving.CreateServingResponse createKusciaServingWithManager(String servingId, ServingConfigInfo configInfo) {
        // 创建Serving请求
        Serving.CreateServingRequest createServingRequest = Serving.CreateServingRequest.newBuilder()
                .setInitiator(configInfo.initiator)
                .setServingId(servingId)
                .setServingInputConfig(configInfo.servingInputConfig)
                .addAllParties(configInfo.servingParties)
                .build();
        
        // 使用父类的create方法，会自动发布事件
        Serving.CreateServingResponse response = super.create(createServingRequest);
        log.info("Create serving result: {}", response.getStatus());
        
        if (response.getStatus().getCode() != 0) {
            throw SecretpadException.of(ServingErrorCode.CREATE_SERVING_ERROR, 
                "Create serving failed: " + response.getStatus().getMessage());
        }
        
        // Serving creation completed - status will be monitored by ServingManager
        log.info("Serving created successfully: servingId={}, initiator={}", servingId, configInfo.initiator);
        
        return response;
    }
    
    /**
     * 保存服务信息到数据库
     */
    private void saveServingToDatabase(String projectId, String servingId, ServingConfigInfo configInfo) {
        ProjectModelServingDO projectModelServingDO = ProjectModelServingDO.builder()
                .servingId(servingId)
                .projectId(projectId)
                .servingStats("init")
                .parties(JsonUtils.toJSONString(configInfo.servingPartiesStr))
                .servingInputConfig(configInfo.servingInputConfig)
                .initiator(configInfo.initiator)
                .build();
        
        projectModelServiceRepository.save(projectModelServingDO);
    }

    /**
     * 构建服务状态对象
     */
    private ServingStatusVO buildServingStatusVO(String servingId, QueryServingResponseData responseData) {
        Serving.ServingStatusDetail status = responseData.getStatus();
        if (status == null) {
            log.debug("Serving status not available: servingId={}", servingId);
            return null;
        }
        
        String state = Optional.ofNullable(status.getState()).filter(s -> !s.isEmpty()).orElse("Pending");
        boolean available = SERVICE_STATUS_AVAILABLE.equals(state);
        String createTime = Optional.ofNullable(status.getCreateTime()).orElse("");
        
        List<ServingStatusVO.PartyStatus> partyStatuses = status.getPartyStatusesList().stream()
                .map(partyStatus -> {
                    String nodeId = partyStatus.getDomainId();
                    Map<String, String> endpoints = partyStatus.getEndpointsList().stream()
                            .collect(Collectors.toMap(
                                    Serving.ServingPartyEndpoint::getPortName,
                                    Serving.ServingPartyEndpoint::getEndpoint
                            ));
                    
                    NodeDO nodeDO = nodeRepository.findByNodeId(nodeId);
                    String nodeName = (nodeDO != null) ? nodeDO.getName() : nodeId;
                    
                    return ServingStatusVO.PartyStatus.builder()
                            .nodeId(nodeId)
                            .state(partyStatus.getState())
                            .nodeName(nodeName)
                            .endpoints(endpoints)
                            .build();
                })
                .collect(Collectors.toList());
        
        return ServingStatusVO.builder()
                .servingId(servingId)
                .state(state)
                .available(available)
                .createTime(createTime)
                .partyStatuses(partyStatuses)
                .build();
    }

    /**
     * 获取目标节点
     */
    private String getTargetNode(Set<String> nodeIdSet) {
        if (envService.isAutonomy()) {
            return nodeIdSet.stream()
                    .filter(party -> envService.isNodeInCurrentInst(party))
                    .findFirst()
                    .orElse(null);
        }
        return null;
    }
    
}