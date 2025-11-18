/*
 * Copyright 2025 Ant Group Co., Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.secretflow.secretpad.service.fi.executor;

import org.secretflow.secretpad.common.errorcode.FiErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.RestTemplateUtil;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.model.ResultKind;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.ProjectResultRepository;
import org.secretflow.secretpad.persistence.entity.ProjectResultDO;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.fi.context.FiJobContext;
import org.secretflow.secretpad.service.fi.prediction.CsvPredictionProcessor;
import org.secretflow.secretpad.service.fi.serving.ServingLifecycleService;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.model.fi.FiJobStatusNotificationRequest;
import org.secretflow.secretpad.service.model.fi.FiJobStatusNotificationResponse;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;
import org.secretflow.secretpad.common.util.DeploymentModeUtils;
import org.secretflow.secretpad.common.enums.PlatformTypeEnum;

import com.google.common.collect.ImmutableMap;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * Prediction stage executor
 * Handles executing prediction and writing results
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
public class PredictionStageExecutor extends AbstractStageExecutor {

    private static final String HTTP_PREFIX = "http://";
    
    private final CsvPredictionProcessor csvPredictionProcessor;
    private final ServingLifecycleService servingLifecycleService;
    private final ProjectResultRepository projectResultRepository;
    private final EnvService envService;
    private final ObjectMapper objectMapper;

    @Value("${secretpad.data.dir-path:/app/data/}")
    private String dataDir;
    
    @Value("${secretpad.gateway}")
    private String kusciaLiteGateway;
    
    @Value("${secretpad.center-platform-service}")
    private String centerPlatformService;
    
    @Value("${secretpad.platform-type}")
    private String platformType;

    public PredictionStageExecutor(
            FiProjectJobRepository fiProjectJobRepository,
            FiJobStateMachine stateMachine,
            CsvPredictionProcessor csvPredictionProcessor,
            ServingLifecycleService servingLifecycleService,
            ProjectResultRepository projectResultRepository,
            EnvService envService) {
        super(fiProjectJobRepository, stateMachine);
        this.csvPredictionProcessor = csvPredictionProcessor;
        this.servingLifecycleService = servingLifecycleService;
        this.projectResultRepository = projectResultRepository;
        this.envService = envService;
        this.objectMapper = new ObjectMapper();
    }
    
    @Override
    protected StageResult doExecute(FiJobContext context) throws Exception {
        String jobId = context.getJobId();
        FiProjectJobDO job = context.getJob();
        
        log.info("Executing prediction stage for job: {}", jobId);
        
        String servingId = jobId;
        String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        
        // 检查点1: 在开始预测前检查停止信号
        context.checkStopSignal();
        
        // Step 1: Query serving status to verify it's ready
        ServingStatusVO servingStatus = servingLifecycleService.queryServingStatus(servingId);
        if (servingStatus == null || !servingStatus.isAvailable()) {
            throw SecretpadException.of(FiErrorCode.FI_SERVING_NOT_AVAILABLE,
                    "Serving is not available: " + servingId);
        }
        
        // 检查点2: 在解析配置前检查停止信号
        context.checkStopSignal();
        
        // Step 2: Extract partner node ID from serving status
        String partnerNodeId = extractOtherNodeId(servingStatus, initiatorNodeId);
        
        // Step 3: Parse party configurations
        List<Map<String, Object>> partyConfigs = parsePartyConfigs(job.getPartyConfigs());
        
        // Step 4: Build file paths
        String inputFilePath = buildInputFilePath(initiatorNodeId, jobId);
        String outputFilePath = buildOutputFilePath(initiatorNodeId, jobId);
        
        // Step 5: Extract input column name
        String inputColumnName = extractInputColumnName(partyConfigs, initiatorNodeId);
        String outputResultColumn = job.getResultColumns();
        
        // 检查点3: 在执行预测处理前检查停止信号
        context.checkStopSignal();
        
        // Step 6: Execute prediction processing
        log.info("Processing predictions: input={}, output={}", inputFilePath, outputFilePath);
        
        csvPredictionProcessor.processCsvWithPredictions(
                servingId,
                initiatorNodeId,
                partnerNodeId,
                inputFilePath,
                inputColumnName,
                outputFilePath,
                outputResultColumn,
                servingStatus);
        
        // 检查点4: 在保存结果前检查停止信号
        context.checkStopSignal();
        
        // Step 7: Save project result
        saveProjectResult(job, initiatorNodeId);
        
        log.info("Prediction stage completed successfully: jobId={}", jobId);
        
        return StageResult.success();
    }
    
    @Override
    protected String getStageName() {
        return "PREDICTION";
    }
    
    @Override
    protected FiJobStateMachine.ExecutionStage getExecutionStage() {
        return FiJobStateMachine.ExecutionStage.PREDICTION;
    }
    
    @Override
    protected String getNextStatus(FiJobContext context, StageResult result) {
        return "SUCCEED";
    }
    
    /**
     * Post-process after prediction execution
     * 
     * CRITICAL: 边缘节点执行完成后，必须通过 HTTP 通知中心节点
     * 
     * 架构说明：
     * - 中心 → 边缘：通过数据库同步（SSE），因为中心无法直接访问边缘节点
     * - 边缘 → 中心：通过 HTTP 通知，边缘节点可以通过 Kuscia Gateway 访问中心节点
     */
    @Override
    protected void postProcess(FiJobContext context, StageResult result) {
        // 1. 调用父类方法，更新状态到 SUCCEED
        super.postProcess(context, result);
        
        // 2. 边缘节点需要通知中心节点任务完成（仅在成功时）
        if (result.isSuccess() && !result.isSkipped() && shouldNotifyCenterNode()) {
            notifyJobStatusToCenter(context.getJobId(), "SUCCESS", null);
        }
    }
    
    /**
     * Handle exception during stage execution with center node notification
     * 
     * Override父类方法，在更新状态为FAILED后，通知中心节点
     */
    @Override
    protected StageResult handleException(FiJobContext context, Exception exception) {
        String jobId = context.getJobId();
        log.error("Prediction stage execution failed: jobId={}, error={}", jobId, exception.getMessage(), exception);
        
        // 1. 调用父类方法，更新状态到 FAILED 并返回失败结果
        StageResult result = super.handleException(context, exception);
        
        // 2. 边缘节点需要通知中心节点任务失败
        if (shouldNotifyCenterNode()) {
            String errorMessage = exception.getMessage() != null ? exception.getMessage() : "Prediction execution failed";
            notifyJobStatusToCenter(jobId, "FAILED", errorMessage);
        }
        
        return result;
    }

    // Private helper methods
    
    private String extractOtherNodeId(ServingStatusVO status, String initiatorNodeId) {
        if (status.getPartyStatuses() == null || status.getPartyStatuses().isEmpty()) {
            throw SecretpadException.of(FiErrorCode.FI_PARAM_ERROR,
                    "Party statuses not available in serving status");
        }
        
        return status.getPartyStatuses().stream()
                .map(ServingStatusVO.PartyStatus::getNodeId)
                .filter(nodeId -> !nodeId.equals(initiatorNodeId))
                .findFirst()
                .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_PARAM_ERROR,
                        "Unable to determine partner node ID"));
    }
    
    private List<Map<String, Object>> parsePartyConfigs(String partyConfigsJson) {
        try {
            if (partyConfigsJson == null || partyConfigsJson.trim().isEmpty()) {
                throw new IllegalArgumentException("Party config JSON cannot be null or empty");
            }
            
            return objectMapper.readValue(partyConfigsJson, 
                    new TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception e) {
            log.error("Failed to parse party configs: {}", e.getMessage(), e);
            throw SecretpadException.of(FiErrorCode.FI_PARTY_CONFIG_ERROR,
                    "Failed to parse party config: " + e.getMessage());
        }
    }
    
    private String buildInputFilePath(String initiatorNodeId, String jobId) {
        String fileName = DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + 
                initiatorNodeId + "-" + jobId + "-output";
        return Paths.get(dataDir, initiatorNodeId, fileName).toString();
    }
    
    private String buildOutputFilePath(String initiatorNodeId, String jobId) {
        String fileName = DatatableConstants.FI_RESULT_TABLE_PREFIX + jobId + 
                DatatableConstants.FI_RESULT_TABLE_SUFFIX;
        return Paths.get(dataDir, initiatorNodeId, fileName).toString();
    }
    
    private String extractInputColumnName(List<Map<String, Object>> partyConfigs, 
                                         String initiatorNodeId) {
        return partyConfigs.stream()
                .filter(party -> initiatorNodeId.equals(party.get("nodeId")))
                .findFirst()
                .map(party -> (String) party.get("joinId"))
                .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_DATATABLE_FEATURE_FILE_NOT_FOUND,
                        "Join ID not found for initiator"));
    }
    
    private void saveProjectResult(FiProjectJobDO job, String initiatorNodeId) {
        try {
            String resultFileName = DatatableConstants.generateFiResultFileName(job.getJobId());
            
            ProjectResultDO.UPK upk = new ProjectResultDO.UPK(
                    job.getProjectId(),
                    ResultKind.FedTable,
                    initiatorNodeId,
                    resultFileName);
            
            ProjectResultDO projectResult = ProjectResultDO.builder()
                    .upk(upk)
                    .jobId(job.getJobId())
                    .taskId(job.getJobId())
                    .build();
            
            projectResultRepository.save(projectResult);
            
            log.info("Project result saved: jobId={}, projectId={}, nodeId={}, fileName={}",
                    job.getJobId(), job.getProjectId(), initiatorNodeId, resultFileName);
        } catch (Exception e) {
            log.error("Failed to save project result: jobId={}, error={}",
                    job.getJobId(), e.getMessage(), e);
            // Don't throw exception to avoid breaking the main flow
        }
    }
    
    /**
     * Check if should notify center node
     * 
     * @return true if current node is edge node in centralized mode
     */
    private boolean shouldNotifyCenterNode() {
        try {
            PlatformTypeEnum platformTypeEnum = PlatformTypeEnum.valueOf(platformType);
            return DeploymentModeUtils.isEdge(platformTypeEnum);
        } catch (Exception e) {
            log.warn("Failed to determine platform type: {}", e.getMessage());
            return false;
        }
    }
    
    /**
     * Notify center node about job status
     * 
     * @param jobId job identifier
     * @param status job status (SUCCESS, FAILED)
     * @param errorMessage error message if status is FAILED
     */
    private void notifyJobStatusToCenter(String jobId, String status, String errorMessage) {
        try {
            FiJobStatusNotificationRequest request = new FiJobStatusNotificationRequest();
            request.setJobId(jobId);
            request.setNodeId(envService.getPlatformNodeId());
            request.setStatus(status);
            request.setErrorMessage(errorMessage);
            
            String centerUrl = HTTP_PREFIX + this.kusciaLiteGateway + "/api/v1alpha1/fi/job/status/notification";
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Notifying center node: jobId={}, status={}, nodeId={}", 
                    jobId, status, envService.getPlatformNodeId());
            
            FiJobStatusNotificationResponse response = RestTemplateUtil.sendPostJson(
                    centerUrl, request, headers, FiJobStatusNotificationResponse.class);
            
            if (response != null && response.isSuccess()) {
                log.info("Center node notification successful: jobId={}, status={}", jobId, status);
            } else {
                log.warn("Center node notification failed: jobId={}, status={}, response={}", 
                        jobId, status, response != null ? response.getMessage() : "null response");
            }
            
        } catch (Exception e) {
            // Don't throw exception to avoid breaking the main flow
            // Center node can still detect completion through recovery manager
            log.error("Failed to notify center node (non-fatal): jobId={}, status={}, error={}", 
                    jobId, status, e.getMessage(), e);
        }
    }
}

