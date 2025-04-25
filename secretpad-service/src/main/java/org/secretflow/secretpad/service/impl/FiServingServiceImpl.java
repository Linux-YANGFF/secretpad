package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.errorcode.ServingErrorCode;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.constant.KusciaDataSourceConstants;
import org.secretflow.secretpad.common.constant.ServingConstants;
import org.secretflow.secretpad.common.util.*;
import org.secretflow.secretpad.manager.integration.data.DataManager;
import org.secretflow.secretpad.persistence.entity.ProjectModelServingDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.ProjectModelPackRepository;
import org.secretflow.secretpad.persistence.repository.ProjectModelServiceRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.constant.JobConstants;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;
import org.secretflow.secretpad.service.model.serving.ResourceVO;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.v1alpha1.kusciaapi.Serving;
import org.secretflow.v1alpha1.kusciaapi.Domaindata;
import secretflow.serving.kuscia.ServingConfig;
import secretflow.serving.ServerConfigOuterClass;
import secretflow.serving.ModelConfigOuterClass;
import secretflow.serving.FeatureConfig;
import secretflow.serving.ClusterConfigOuterClass;
import org.secretflow.v1alpha1.kusciaapi.Serving.QueryServingResponseData;
import org.secretflow.secretpad.service.executor.OptimizedPredictionExecutor;
import org.secretflow.secretpad.service.executor.PredictionServiceAdapter;
import org.secretflow.secretpad.service.util.CSVUtils;
import static org.secretflow.secretpad.service.util.JobUtils.parseMemorySize;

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
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;

import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * 联合预测服务实现类
 * 
 * @author yangfangfan
 * @date 2025/04/28
 */
@Slf4j
@Service
public class FiServingServiceImpl implements FiServingService, PredictionServiceAdapter {

    /**
     * 服务配置信息类
     */
    private static class ServingConfigInfo {
        private final List<Serving.ServingParty> servingParties;
        private final List<String> servingPartiesStr;
        private final String servingInputConfig;
        private final String initiator;
        
        public ServingConfigInfo(
                List<Serving.ServingParty> servingParties, 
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
     * 通信协议常量
     */
    private static final String PROTOCOL_HTTP = "http";
    
    /**
     * URL和HTTP相关常量
     */
    private static final String HTTP_PREFIX = "http://";
    
    private static final String DEFAULT_PORT = ":80";
    
    private static final String PREDICTION_API_PATH = "/PredictionService/Predict";
    
    private static final String HEADER_HOST = "Host";
    
    private static final String HEADER_KUSCIA_SOURCE = "Kuscia-Source";

    private static final String HEADER_CONTENT_TYPE = "Content-Type";
    
    private static final String CONTENT_TYPE_JSON = "application/json";
    /**
     * 服务状态常量
     */
    private static final String SERVICE_STATUS_AVAILABLE = "Available";
    
    private static final String SERVICE_ENDPOINT_NAME = "service";
    
    /**
     * JSON字段名常量
     */
    private static final String JSON_FIELD_SERVICE_SPEC = "service_spec";
    private static final String JSON_FIELD_ID = "id";
    private static final String JSON_FIELD_FS_PARAMS = "fs_params";
    private static final String JSON_FIELD_QUERY_DATAS = "query_datas";
    private static final String JSON_FIELD_RESULTS = "results";
    private static final String JSON_FIELD_SCORES = "scores";
    private static final String JSON_FIELD_VALUE = "value";
    
    /**
     * 超时和重试相关常量
     */
    private static final int CONNECTION_TIMEOUT_MILLIS = 30 * 1000;
    private static final int READ_TIMEOUT_SECONDS = 30;
    
    private static final int WRITE_TIMEOUT_SECONDS = 30;
    /**
     * 批处理相关常量
     */
    private static final int BATCH_SIZE_DEFAULT = 1000;
    @Resource
    private KusciaGrpcClientAdapter kusciaGrpcClientAdapter;
    @Resource
    private ProjectModelPackRepository projectModelPackRepository;
    @Resource
    private ProjectModelServiceRepository projectModelServiceRepository;
    @Resource
    private NodeRepository nodeRepository;
    @Resource
    private EnvService envService;
    
    @Value("${secretpad.gateway}")
    private String kusciaLiteGateway;
    @Value("${secretpad.data.dir-path:/app/data/}")
    private String storeDir;
    @Resource
    private DataManager dataManager;
    
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    private final JsonFormat.TypeRegistry typeRegistry = JsonFormat.TypeRegistry.newBuilder()
            .add(IndividualTable.getDescriptor()).build();
    
    @Override
    public String createServing(String projectId, String modelId, String jobId,
                             List<PredictModelServingRequest.PartyConfig> partyConfigs) {
        log.info("开始创建联合预测服务: projectId={}, modelId={}", projectId, modelId);
        
        // 获取目标节点
        String targetNode = getTargetNode(partyConfigs.stream()
                .map(PredictModelServingRequest.PartyConfig::getNodeId)
                .collect(Collectors.toSet()));
        
        // 生成服务ID
        String servingId = jobId;
        
        try {
            // 处理参与方配置
            ServingConfigInfo configInfo = processPartyConfigs(modelId, partyConfigs, targetNode);
            
            // 创建Kuscia Serving 
            createKusciaServing(servingId, configInfo);
            
            // 保存服务信息到数据库
            saveServingToDatabase(projectId, servingId, configInfo);
            
            return servingId;
            
        } catch (Exception e) {
            log.error("创建联合预测服务失败: ", e);
            throw SecretpadException.of(ServingErrorCode.CREATE_SERVING_ERROR, "创建联合预测服务失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询服务状态
     * 
     * @param servingId 服务ID
     * @return 服务状态
     */
    public ServingStatusVO queryServingStatus(String servingId) {
        // 直接从Kuscia查询最新状态，不使用缓存
        log.debug("查询服务状态: servingId={}", servingId);
        
        try {
            // 从数据库获取服务信息
            Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(servingId);
            if (servingOpt.isEmpty()) {
                throw SecretpadException.of(ServingErrorCode.SERVING_NOT_FOUND, "Serving不存在: " + servingId);
            }
            
            ProjectModelServingDO serving = servingOpt.get();
            String initiator = serving.getInitiator();
            
            // 查询Kuscia API
            Serving.QueryServingRequest queryRequest = Serving.QueryServingRequest.newBuilder()
                    .setServingId(servingId)
                    .build();
            
            Serving.QueryServingResponse response;
            if (envService.isAutonomy()) {
                response = kusciaGrpcClientAdapter.queryServing(queryRequest, initiator);
            } else {
                response = kusciaGrpcClientAdapter.queryServing(queryRequest);
            }

            log.info("查询联合预测返回: {}", response);
            
            if (response.getStatus().getCode() != 0 || !response.hasData()) {
                throw SecretpadException.of(ServingErrorCode.QUERY_SERVING_ERROR, 
                    "查询Serving状态失败: " + response.getStatus().getMessage());
            }
            
            // 构建状态对象
            ServingStatusVO statusVO = buildServingStatusVO(servingId, response.getData());
            
            return statusVO;
            
        } catch (Exception e) {
            log.error("查询联合预测服务状态失败: ", e);
            throw SecretpadException.of(ServingErrorCode.QUERY_SERVING_ERROR, "查询联合预测服务状态失败: " + e.getMessage());
        }
    }
    
    @Override
    public Map<String, List<String>> executePrediction(String servingId, String initiatorNodeId, 
                                                     List<String> queryData, String joinId, String resultName) {
        log.info("执行联合预测: servingId={}, queryData.size={}", servingId, queryData.size());
        
        Map<String, List<String>> resultMap = new HashMap<>();
        
        try {
            // 检查服务状态
            ServingStatusVO status = queryServingStatus(servingId);
            if (!status.isAvailable()) {
                throw SecretpadException.of(ServingErrorCode.SERVING_NOT_AVAILABLE, 
                    "服务未就绪，当前状态: " + status.getState());
            }
            
            // 查找发起方的端点
            String endpoint = null;
            for (ServingStatusVO.PartyStatus partyStatus : status.getPartyStatuses()) {
                if (partyStatus.getNodeId().equals(initiatorNodeId)) {
                    endpoint = partyStatus.getEndpoints().get(SERVICE_ENDPOINT_NAME);
                    break;
                }
            }
            
            if (endpoint == null) {
                throw SecretpadException.of(ServingErrorCode.SERVING_ENDPOINT_NOT_FOUND, 
                    "未找到服务端点，发起方: " + initiatorNodeId);
            }
            
            // 确定参与方节点ID
            List<String> parties = status.getPartyStatuses().stream()
                    .map(ServingStatusVO.PartyStatus::getNodeId)
                    .collect(Collectors.toList());
            String otherNodeId = parties.stream()
                    .filter(nodeId -> !nodeId.equals(initiatorNodeId))
                    .findFirst()
                    .orElseThrow(() -> SecretpadException.of(ServingErrorCode.PARAM_ERROR, "无法确定参与方节点ID"));
            
            // 创建WebClient
            HttpClient httpClient = HttpClient.create()
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECTION_TIMEOUT_MILLIS)
                    .doOnConnected(conn -> {
                        conn.addHandlerLast(new ReadTimeoutHandler(READ_TIMEOUT_SECONDS));
                        conn.addHandlerLast(new WriteTimeoutHandler(WRITE_TIMEOUT_SECONDS));
                    });
            
            String baseUrl = getBaseUrl(kusciaLiteGateway);
            
            WebClient webClient = WebClient.builder()
                    .baseUrl(baseUrl)
                    .clientConnector(new ReactorClientHttpConnector(httpClient))
                    .defaultStatusHandler(HttpStatusCode::isError, clientResponse -> {
                        log.error("预测服务调用失败: {}", clientResponse.statusCode().value());
                        return Mono.error(new RuntimeException("预测服务调用失败: " + clientResponse.statusCode().value()));
                    }).build();
            
            // 分批处理数据
            int batchSize = BATCH_SIZE_DEFAULT; // 默认批次大小
            int totalSize = queryData.size();
            List<String> predictionResults = new ArrayList<>();
            
            for (int start = 0; start < totalSize; start += batchSize) {
                int end = Math.min(start + batchSize, totalSize);
                List<String> batch = queryData.subList(start, end);
                
                // 构建请求体
                Map<String, Object> requestBody = buildPredictionRequestBody(servingId, initiatorNodeId, otherNodeId, batch);
                
                // 执行预测
                String response = webClient.post()
                        .uri(PREDICTION_API_PATH)
                        .header(HEADER_HOST, endpoint)
                        .header(HEADER_KUSCIA_SOURCE, initiatorNodeId)
                        .header(HEADER_CONTENT_TYPE, CONTENT_TYPE_JSON)
                        .bodyValue(requestBody)
                        .retrieve()
                        .bodyToMono(String.class)
                        .block(); // 阻塞等待结果
                
                // 解析结果
                JsonNode rootNode = objectMapper.readTree(response);
                for (JsonNode result : rootNode.path(JSON_FIELD_RESULTS)) {
                    for (JsonNode score : result.path(JSON_FIELD_SCORES)) {
                        predictionResults.add(score.path(JSON_FIELD_VALUE).asText());
                    }
                }
            }
            
            // 返回结果
            resultMap.put(joinId, queryData);
            resultMap.put(resultName, predictionResults);
            
            return resultMap;
            
        } catch (Exception e) {
            log.error("执行联合预测失败: ", e);
            throw SecretpadException.of(ServingErrorCode.PREDICTION_ERROR, "执行联合预测失败: " + e.getMessage());
        }
    }
    
    @Override
    public void deleteServing(String servingId) {
        log.info("删除联合预测服务: {}", servingId);
        
        try {
            // 查询服务信息
            Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(servingId);
            if (servingOpt.isEmpty()) {
                log.warn("Serving不存在，无需删除: {}", servingId);
                return;
            }
            
            ProjectModelServingDO serving = servingOpt.get();
            String initiator = serving.getInitiator();
            
            // 删除Serving
            Serving.DeleteServingRequest deleteRequest = Serving.DeleteServingRequest.newBuilder()
                    .setServingId(servingId)
                    .build();
            
            if (envService.isAutonomy()) {
                kusciaGrpcClientAdapter.deleteServing(deleteRequest, initiator);
            } else {
                kusciaGrpcClientAdapter.deleteServing(deleteRequest);
            }
            
            log.info("删除联合预测服务成功: {}", servingId);
            
        } catch (Exception e) {
            log.error("删除联合预测服务失败: ", e);
            throw SecretpadException.of(ServingErrorCode.DELETE_SERVING_ERROR, "删除联合预测服务失败: " + e.getMessage());
        }
    }
    
    /**
     * 构建预测请求体
     */
    public Map<String, Object> buildPredictionRequestBody(String servingId, String initiatorNodeId, 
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
     * 创建WebClient
     */
    public WebClient createWebClient(String baseUrl) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECTION_TIMEOUT_MILLIS)
                .doOnConnected(conn -> {
                    conn.addHandlerLast(new ReadTimeoutHandler(READ_TIMEOUT_SECONDS));
                    conn.addHandlerLast(new WriteTimeoutHandler(WRITE_TIMEOUT_SECONDS));
                });
                
        return WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .defaultStatusHandler(HttpStatusCode::isError, clientResponse -> {
                    log.error("预测服务调用失败: {}", clientResponse.statusCode().value());
                    return Mono.error(new RuntimeException("预测服务调用失败: " + clientResponse.statusCode().value()));
                }).build();
    }
    
    /**
     * 流式执行预测并将结果写入文件
     */
    public void executeStreamPrediction(String servingId, String initiatorNodeId,
                                       String inputFilePath, String inputColumnName, // 输入文件和列
                                       String outputFilePath, // 输出文件路径
                                       String outputJoinIdColumn, // 输出文件中的 joinId 列名
                                       String outputResultColumn) // 输出文件中的结果列名
                                       throws SecretpadException { // 明确抛出异常


        try {
            // 检查服务状态
            ServingStatusVO status = queryServingStatus(servingId);
            if (!status.isAvailable()) {
                throw SecretpadException.of(ServingErrorCode.SERVING_NOT_AVAILABLE,
                        "服务未就绪，当前状态: " + status.getState());
            }

            // 创建数据流
            // Stream<String> dataStream = CSVUtils.streamColumnData(inputFilePath, inputColumnName);

            // 异步执行预测并写入文件，然后阻塞等待完成或出错
            OptimizedPredictionExecutor.executeAsyncPredictionAndWriteToFile(
                    this, // 使用 this 作为 PredictionServiceAdapter
                    servingId,
                    status,
                    initiatorNodeId,
                    outputJoinIdColumn,    // 写入文件时使用的 Join ID 列名
                    outputResultColumn,   // 写入文件时使用的结果列名
                    inputFilePath,
                    outputFilePath,       // 指定输出文件路径
                    BATCH_SIZE_DEFAULT,
                    5,                   // 并发数
                    processedCount -> log.info("预测进度: {}", processedCount)
            ).block(); // block() 会在成功时返回 null，在失败时抛出异常

            log.info("流式预测并写入文件成功完成: servingId={}, outputFile={}", servingId, outputFilePath);

        } catch (Exception e) {
            log.error("执行流式联合预测并写入文件失败: servingId={}, outputFile={}", servingId, outputFilePath, e);
            // 将 Reactor 或其他运行时异常包装成业务异常抛出
            throw SecretpadException.of(ServingErrorCode.PREDICTION_ERROR, e, "执行流式联合预测失败: " + e.getMessage());
        }
    }
    
    // 实现 PredictionServiceAdapter 接口方法
    @Override
    public String getBaseUrl() {
        return getBaseUrl(kusciaLiteGateway);
    }
    
    @Override
    public String getPredictionApiPath() {
        return PREDICTION_API_PATH;
    }
    
    @Override
    public String getHeaderHost() {
        return HEADER_HOST;
    }
    
    @Override
    public String getHeaderKusciaSource() {
        return HEADER_KUSCIA_SOURCE;
    }

    @Override
    public String getHeaderContentType() {
        return HEADER_CONTENT_TYPE;
    }
    
    @Override
    public String getContentTypeJson() {
        return CONTENT_TYPE_JSON;
    }
    
    /**
     * 处理参与方配置
     */
    private ServingConfigInfo processPartyConfigs(String modelId, 
            List<PredictModelServingRequest.PartyConfig> partyConfigs, String targetNode) {
        
        // 准备服务配置
        List<Serving.ServingParty> servingParties = new ArrayList<>();
        List<String> servingPartiesStr = new ArrayList<>();
        
        // 使用AtomicReference保持与原代码一致
        AtomicReference<ServingConfig.KusciaServingConfig> kusciaServingConfig = new AtomicReference<>(
            ServingConfig.KusciaServingConfig.newBuilder().build()
        );
        
        // 提取每个参与方的输入特征列表（用于后续验证）
        List<String> inputFeaturelist = new ArrayList<>();
        
        // 处理每个参与方的配置
        for (PredictModelServingRequest.PartyConfig party : partyConfigs) {
            processPartyConfig(modelId, party, targetNode, servingParties, servingPartiesStr, 
                kusciaServingConfig, inputFeaturelist);
        }
        
        // 配置转JSON
        String servingInputConfig = ProtoUtils.toJsonString(kusciaServingConfig.get(), typeRegistry);
        
        // 优化资源配置
        List<Serving.ServingParty> filteredServingParties = optimizeResourceConfig(servingParties);
        
        // 确定发起方
        String initiator = determineInitiator(servingParties, partyConfigs);
        
        return new ServingConfigInfo(filteredServingParties, servingPartiesStr, servingInputConfig, initiator);
    }
    
    /**
     * 处理单个参与方配置
     */
    private void processPartyConfig(String modelId, PredictModelServingRequest.PartyConfig party,
            String targetNode, List<Serving.ServingParty> servingParties, List<String> servingPartiesStr,
            AtomicReference<ServingConfig.KusciaServingConfig> kusciaServingConfig, List<String> inputFeaturelist) {
        
        String domainId = party.getNodeId();
        
        // 特征映射
        Map<String, String> featureMapping = createFeatureMapping(party, inputFeaturelist);
        
        // 服务配置
        ServerConfigOuterClass.ServerConfig serverConfig = ServerConfigOuterClass.ServerConfig.newBuilder()
                .putAllFeatureMapping(featureMapping)
                .build();
        
        // 获取模型数据
        Domaindata.DomainData domainData = dataManager.queryDomainData(domainId, modelId, targetNode);
        
        // 模型配置
        ModelConfigOuterClass.ModelConfig servingModelConfig = createModelConfig(modelId, domainData);
        
        // 特征源配置
        FeatureConfig.FeatureSourceConfig featureSourceConfig = createFeatureSourceConfig(party);
        
        // 通道配置
        ClusterConfigOuterClass.ChannelDesc channelDesc = ClusterConfigOuterClass.ChannelDesc.newBuilder()
                .setProtocol(PROTOCOL_HTTP)
                .build();
        
        // 组合参与方配置
        ServingConfig.KusciaServingConfig.PartyConfig partyConfig = ServingConfig.KusciaServingConfig.PartyConfig.newBuilder()
                .setServerConfig(serverConfig)
                .setModelConfig(servingModelConfig)
                .setFeatureSourceConfig(featureSourceConfig)
                .setChannelDesc(channelDesc)
                .build();
        
        // 更新KusciaServingConfig
        kusciaServingConfig.set(kusciaServingConfig.get().toBuilder()
                .putPartyConfigs(domainId, partyConfig)
                .build());
        
        // 服务参与方构建
        Serving.ServingParty.Builder servingPartyBuilder = Serving.ServingParty.newBuilder()
                .setDomainId(domainId)
                .setAppImage(JobConstants.SECRETFLOW_SERVING_IMAGE);
        
        // 添加资源配置
        for (ResourceVO resource : party.getResources()) {
            addResourceToParty(resource, party.getNodeId(), servingPartyBuilder);
        }
        
        Serving.ServingParty servingParty = servingPartyBuilder.build();
        servingParties.add(servingParty);
        servingPartiesStr.add(ProtoUtils.toJsonString(servingParty, typeRegistry));
    }
    
    /**
     * 创建特征映射
     */
    private Map<String, String> createFeatureMapping(PredictModelServingRequest.PartyConfig party, 
            List<String> inputFeaturelist) {
        Map<String, String> featureMapping = new HashMap<>();
        List<PredictModelServingRequest.PartyConfig.Feature> features = party.getFeatures();
        
        // 检查并添加特征映射
        features.forEach(e -> {
            if(!e.getOnlineName().equals(e.getOfflineName())){
                throw SecretpadException.of(ServingErrorCode.PARAM_ERROR, 
                    String.format("特征名称不匹配: %s != %s", e.getOnlineName(), e.getOfflineName()));
            }
            inputFeaturelist.add(e.getOfflineName());
            featureMapping.put(e.getOnlineName(), e.getOfflineName());
        });
        
        return featureMapping;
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
     * 添加资源配置到参与方
     */
    private void addResourceToParty(ResourceVO resource, String nodeId, Serving.ServingParty.Builder servingPartyBuilder) {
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
    private List<Serving.ServingParty> optimizeResourceConfig(List<Serving.ServingParty> servingParties) {
        return servingParties.stream()
                .map(originalParty -> {
                    Serving.ServingParty.Builder filteredBuilder = originalParty.toBuilder();
                    filteredBuilder.clearResources();
                    
                    for (Serving.Resource resource : originalParty.getResourcesList()) {
                        addOptimizedResource(resource, originalParty.getDomainId(), filteredBuilder);
                    }
                    
                    return filteredBuilder.build();
                })
                .collect(Collectors.toList());
    }

    /**
     * 添加优化后的资源配置
     */
    private void addOptimizedResource(Serving.Resource resource, String domainId, Serving.ServingParty.Builder filteredBuilder) {
        double minCPU = stringToDouble(resource.getMinCpu(), domainId);
        double maxCPU = stringToDouble(resource.getMaxCpu(), domainId);
        double minMemory = parseMemorySize(resource.getMinMemory(), domainId);
        double maxMemory = parseMemorySize(resource.getMaxMemory(), domainId);
        
        if (maxCPU == 0 && minCPU == maxCPU && maxMemory == 0 && minMemory == maxMemory) {
            log.warn("无效的资源配置，节点: {}, 跳过", domainId);
            return;
        }
        
        minCPU = buildMinCpuValue(stringToDouble(resource.getMinCpu(), domainId));
        minMemory = buildMinMemoryValue(parseMemorySize(resource.getMinMemory(), domainId));
        maxCPU = buildMaxCpuValue(stringToDouble(resource.getMaxCpu(), domainId), minCPU);
        maxMemory = buildMaxMemoryValue(parseMemorySize(resource.getMaxMemory(), domainId), minMemory);
        
        Serving.Resource.Builder resourceBuilder = Serving.Resource.newBuilder()
                .setMinCpu(String.valueOf(minCPU))
                .setMaxCpu(String.valueOf(maxCPU))
                .setMinMemory(String.valueOf(minMemory).concat(ServingConstants.DEFAULT_MEMORY_UNIT))
                .setMaxMemory(String.valueOf(maxMemory).concat(ServingConstants.DEFAULT_MEMORY_UNIT));
        
        filteredBuilder.addResources(resourceBuilder);
    }

    /**
     * 确定发起方
     */
    private String determineInitiator(List<Serving.ServingParty> servingParties, 
            List<PredictModelServingRequest.PartyConfig> partyConfigs) {
        return servingParties.stream()
                .filter(party -> envService.isNodeInCurrentInst(party.getDomainId()))
                .findFirst()
                .map(Serving.ServingParty::getDomainId)
                .orElse(partyConfigs.get(0).getNodeId());
    }

    /**
     * 创建Kuscia Serving
     */
    private Serving.CreateServingResponse createKusciaServing(String servingId, ServingConfigInfo configInfo) {
        // 创建Serving请求
        Serving.CreateServingRequest createServingRequest = Serving.CreateServingRequest.newBuilder()
                .setInitiator(configInfo.initiator)
                .setServingId(servingId)
                .setServingInputConfig(configInfo.servingInputConfig)
                .addAllParties(configInfo.servingParties)
                .build();
        
        // 调用Kuscia API创建Serving
        Serving.CreateServingResponse response = kusciaGrpcClientAdapter.createServing(createServingRequest, configInfo.initiator);
        log.info("创建Serving结果: {}", response.getStatus());
        
        if (response.getStatus().getCode() != 0) {
            throw SecretpadException.of(ServingErrorCode.CREATE_SERVING_ERROR, 
                "创建Serving失败: " + response.getStatus().getMessage());
        }
        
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
        // 从响应数据中获取状态详情
        Serving.ServingStatusDetail status = responseData.getStatus();
        
        // 记录状态详情
        log.debug("服务状态详情: servingId={}, state={}, message={}, createTime={}, partyStatusesCount={}", 
                servingId, status.getState(), status.getMessage(), status.getCreateTime(), 
                status.getPartyStatusesCount());
        
        // 判断服务是否可用
        boolean available = SERVICE_STATUS_AVAILABLE.equals(status.getState());
        String state = status.getState();
        
        if (state == null || state.isEmpty()) {
            log.warn("服务状态为空: servingId={}", servingId);
            state = "Pending"; // 设置默认状态
        }
        
        // 构建参与方状态列表
        List<ServingStatusVO.PartyStatus> partyStatuses = new ArrayList<>();
        for (Serving.PartyServingStatus partyStatus : status.getPartyStatusesList()) {
            String nodeId = partyStatus.getDomainId();
            String partyState = partyStatus.getState();
            
            log.debug("参与方状态: servingId={}, nodeId={}, state={}, endpointsCount={}", 
                    servingId, nodeId, partyState, partyStatus.getEndpointsCount());
            
            // 提取端点信息
            Map<String, String> endpoints = new HashMap<>();
            for (Serving.ServingPartyEndpoint endpoint : partyStatus.getEndpointsList()) {
                endpoints.put(endpoint.getPortName(), endpoint.getEndpoint());
                log.debug("服务端点: servingId={}, nodeId={}, portName={}, endpoint={}", 
                        servingId, nodeId, endpoint.getPortName(), endpoint.getEndpoint());
            }
            
            // 获取节点名称
            NodeDO nodeDO = nodeRepository.findByNodeId(nodeId);
            String nodeName = (nodeDO != null) ? nodeDO.getName() : nodeId;
            
            ServingStatusVO.PartyStatus partyStatusVO = ServingStatusVO.PartyStatus.builder()
                    .nodeId(nodeId)
                    .state(partyState)
                    .nodeName(nodeName)
                    .endpoints(endpoints)
                    .build();
            
            partyStatuses.add(partyStatusVO);
        }
        
        return ServingStatusVO.builder()
                .servingId(servingId)
                .state(state)
                .available(available)
                .createTime(status.getCreateTime())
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

    /**
     * 校验资源配置
     */
    private void validateResourceConfig(ResourceVO resource, String nodeId) {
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

    private double stringToDouble(String str, String nodeId) {
        try {
            return Double.parseDouble(str);
        } catch (NumberFormatException e) {
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, e, "Invalid resource value for nodeId: " + nodeId);
        }
    }
    
    private double buildMinCpuValue(double minCpu) {
        return Math.max(minCpu, ServingConstants.DEFAULT_CPU);
    }
    
    private double buildMaxCpuValue(double maxCpu, double minCpu) {
        maxCpu = Math.max(maxCpu, ServingConstants.DEFAULT_CPU);
        return Math.max(maxCpu, minCpu);
    }
    
    private double buildMinMemoryValue(double minMemory) {
        return Math.max(minMemory, ServingConstants.DEFAULT_MEMORY);
    }
    
    private double buildMaxMemoryValue(double maxMemory, double minMemory) {
        maxMemory = Math.max(maxMemory, ServingConstants.DEFAULT_MEMORY);
        return Math.max(maxMemory, minMemory);
    }
    
    /**
     * 获取完整的基础URL
     */
    private String getBaseUrl(String gateway) {
        if (!gateway.contains(":")) {
            return HTTP_PREFIX + gateway + DEFAULT_PORT;
        }
        return HTTP_PREFIX + gateway;
    }
} 