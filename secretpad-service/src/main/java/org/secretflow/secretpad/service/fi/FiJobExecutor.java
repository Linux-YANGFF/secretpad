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

package org.secretflow.secretpad.service.fi;

import org.secretflow.secretpad.common.errorcode.FiErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.manager.integration.job.JobManager;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.job.convert.FiKusciaJobConverter;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * FI job executor
 *
 * @author yangfangfan
 * @date 2025/07/09
 */
@Service
@RequiredArgsConstructor
public class FiJobExecutor {

    private final static Logger LOGGER = LoggerFactory.getLogger(FiJobExecutor.class);

    private final FiProjectJobRepository fiProjectJobRepository;
    private final FiJobConfigRepository fiJobConfigRepository;
    private final FiKusciaJobConverter fiKusciaJobConverter;
    private final JobManager jobManager;
    private final FiServingService fiServingService;
    private final EnvService envService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${secretpad.data.dir-path:/app/data/}")
    private String dataDir;

    @Value("${secretpad.serving.ready-timeout-seconds:1800}")
    private int servingReadyTimeoutSeconds;

    /**
     * Execute FI job
     *
     * @param jobId job id
     * @param stage execution stage
     * @return execution result
     */
    public FiJobResult execute(String jobId, ExecuteStage stage) {
        LOGGER.info("Execute FI job: jobId={}, stage={}", jobId, stage);
        
        JobContext context = loadJobContext(jobId);
        boolean isInitiator = envService.isCurrentNodeEnvironment(context.getConfig().getInitiatorNodeId());

        try {
            switch (stage) {
                case PSI -> {
                    if (!isInitiator) {
                        return FiJobResult.skipped("PSI stage: non-initiator node");
                    }
                    executePsiStage(context);
                }
                case PREDICTION -> {
                    if (!isInitiator) {
                        return FiJobResult.skipped("Prediction stage: non-initiator node");
                    }
                    executePredictionStage(context);
                }
                default -> throw SecretpadException.of(FiErrorCode.FI_UNSUPPORTED_OPERATION, "Unsupported stage: " + stage);
            }
            return FiJobResult.success();
        } catch (SecretpadException e) {
            if (isInitiator) {
                handleJobFailure(context, e);
            }
            return FiJobResult.failed(e.getErrorCode().getCode(), e.getMessage());
        } catch (Exception e) {
            LOGGER.error("FI job execution failed: jobId={}", jobId, e);
            SecretpadException wrappedException = SecretpadException.of(FiErrorCode.FI_INTERNAL_ERROR, e.getMessage());
            if (isInitiator) {
                handleJobFailure(context, wrappedException);
            }
            return FiJobResult.failed(wrappedException.getErrorCode().getCode(), e.getMessage());
        }
    }

    private void executePsiStage(JobContext context) {
        updateJobStatus(context.getJob(), CommonJobStatusEnum.RUNNING, null);
        
        var kusciaRequest = fiKusciaJobConverter.convert(context.getJob().getJobId(), context.getConfig());
        jobManager.createJob(kusciaRequest);
        
        LOGGER.info("PSI job submitted: jobId={}", context.getJob().getJobId());
    }

    private void executePredictionStage(JobContext context) {
        updateJobStatus(context.getJob(), CommonJobStatusEnum.FI_PREDICTION_RUNNING, null);
        
        String servingId = context.getJob().getJobId();
        List<PredictModelServingRequest.PartyConfig> partyConfigs = parsePartyConfigs(
                context.getConfig().getPartyConfig(), 
                servingId, 
                context.getConfig().getInitiatorNodeId());
        
        fiServingService.createServing(
                context.getConfig().getSourceProjectId(),
                context.getConfig().getModelId(),
                servingId,
                partyConfigs);

        waitForServingReady(servingId);

        String inputFilePath = buildInputFilePath(context);
        String outputFilePath = buildOutputFilePath(context);
        String joinId = getJoinId(partyConfigs, context.getConfig().getInitiatorNodeId());

        fiServingService.executeStreamPrediction(
                servingId,
                context.getConfig().getInitiatorNodeId(),
                inputFilePath,
                joinId,
                outputFilePath,
                joinId,
                context.getConfig().getResultColumns());

        updateJobStatus(context.getJob(), CommonJobStatusEnum.SUCCEED, null);
        LOGGER.info("Prediction completed: jobId={}, output={}", context.getJob().getJobId(), outputFilePath);
    }

    private JobContext loadJobContext(String jobId) {
        FiProjectJobDO job = fiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_JOB_NOT_FOUND, "Job not found: " + jobId));

        FiJobConfigDO config = fiJobConfigRepository.findByJobId(jobId)
                .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_JOB_CONFIG_NOT_FOUND, "Job config not found: " + jobId));

        return new JobContext(job, config);
    }

    private List<PredictModelServingRequest.PartyConfig> parsePartyConfigs(String partyConfigJson, String jobId, String initiatorNodeId) {
        try {
            List<PredictModelServingRequest.PartyConfig> partyConfigs = objectMapper.readValue(partyConfigJson, new TypeReference<List<PredictModelServingRequest.PartyConfig>>() {});
            
            String fileName = DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + 
                    initiatorNodeId + "-" + jobId + "-output";
            
            for (PredictModelServingRequest.PartyConfig partyConfig : partyConfigs) {
                if (partyConfig.getFeaturesCscFileName() == null) {
                    partyConfig.setFeaturesCscFileName(fileName);
                }
            }
            
            return partyConfigs;
        } catch (Exception e) {
            throw SecretpadException.of(FiErrorCode.FI_PARTY_CONFIG_ERROR, "Failed to parse party config: " + e.getMessage());
        }
    }
    
    private void waitForServingReady(String servingId) {
        long startTime = System.currentTimeMillis();
        long timeoutMillis = servingReadyTimeoutSeconds * 1000L;
        String lastState = null;

        while (System.currentTimeMillis() - startTime < timeoutMillis) {
            long elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
            
            try {
                var status = fiServingService.queryServingStatus(servingId);
                String currentState = status.getState();
                
                if (!Objects.equals(lastState, currentState)) {
                    LOGGER.info("Serving status changed: servingId={}, state: {} -> {}, elapsed: {}s", 
                            servingId, lastState, currentState, elapsedSeconds);
                    lastState = currentState;
                }
                
                if (status.isAvailable()) {
                    LOGGER.info("Serving ready: servingId={}, elapsed: {}s", servingId, elapsedSeconds);
                    return;
                }
                
                if ("Failed".equals(currentState)) {
                    throw SecretpadException.of(FiErrorCode.FI_SERVING_STARTUP_FAILED, 
                            "Serving startup failed: " + servingId);
                }
                
                Thread.sleep(3000);
                
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw SecretpadException.of(FiErrorCode.FI_TASK_INTERRUPTED, 
                        "Serving status check interrupted: " + servingId);
            } catch (SecretpadException e) {
                throw e;
            } catch (Exception e) {
                LOGGER.warn("Serving status query failed: servingId={}, elapsed: {}s, error: {}", 
                        servingId, elapsedSeconds, e.getMessage());
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw SecretpadException.of(FiErrorCode.FI_TASK_INTERRUPTED, 
                            "Serving status check interrupted: " + servingId);
                }
            }
        }
        
        long totalElapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
        String errorMsg = String.format("Serving startup timeout: servingId=%s, timeout=%ds, elapsed=%ds", 
                servingId, servingReadyTimeoutSeconds, totalElapsedSeconds);
        LOGGER.error(errorMsg);
        throw SecretpadException.of(FiErrorCode.FI_SERVING_STARTUP_TIMEOUT, errorMsg);
    }

    private String buildInputFilePath(JobContext context) {
        String fileName = DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + 
                context.getConfig().getInitiatorNodeId() + "-" + context.getJob().getJobId() + "-output";
        return Paths.get(dataDir, context.getConfig().getInitiatorNodeId(), fileName).toString();
    }

    private String buildOutputFilePath(JobContext context) {
        String fileName = DatatableConstants.FI_RESULT_TABLE_PREFIX + 
                context.getJob().getJobId() + DatatableConstants.FI_RESULT_TABLE_SUFFIX;
        return Paths.get(dataDir, context.getConfig().getInitiatorNodeId(), fileName).toString();
    }

    private String getJoinId(List<PredictModelServingRequest.PartyConfig> partyConfigs, String nodeId) {
        return partyConfigs.stream()
                .filter(p -> p.getNodeId().equals(nodeId))
                .map(PredictModelServingRequest.PartyConfig::getJoinId)
                .findFirst()
                .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_PARTY_CONFIG_ERROR, "Join id not found for node: " + nodeId));
    }

    private void updateJobStatus(FiProjectJobDO job, CommonJobStatusEnum status, String errorMessage) {
        String oldStatus = job.getStatus();
        
        job.setStatus(status.name());
        job.setErrMsg(errorMessage);
        job.setGmtModified(LocalDateTime.now());
        
        if (status == CommonJobStatusEnum.SUCCEED || status == CommonJobStatusEnum.FAILED) {
            job.setFinishedTime(LocalDateTime.now());
        }
        
        fiProjectJobRepository.save(job);
        
        FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
                job, oldStatus, status.name(), errorMessage);
        eventPublisher.publishEvent(event);
    }

    private void handleJobFailure(JobContext context, SecretpadException e) {
        try {
            updateJobStatus(context.getJob(), CommonJobStatusEnum.FAILED, e.getMessage());
            
            try {
                fiServingService.deleteServing(context.getJob().getJobId());
            } catch (Exception cleanupEx) {
                LOGGER.warn("Failed to cleanup serving: servingId={}, error={}", 
                        context.getJob().getJobId(), cleanupEx.getMessage());
            }
        } catch (Exception ex) {
            LOGGER.error("Failed to handle job failure: jobId={}", context.getJob().getJobId(), ex);
        }
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class JobContext {
        private FiProjectJobDO job;
        private FiJobConfigDO config;
    }

    public enum ExecuteStage {
        PSI, PREDICTION
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class FiJobResult {
        private boolean success;
        private boolean skipped;
        private String message;
        private Integer errorCode;

        public static FiJobResult success() {
            return new FiJobResult(true, false, null, null);
        }

        public static FiJobResult skipped(String message) {
            return new FiJobResult(true, true, message, null);
        }

        public static FiJobResult failed(Integer errorCode, String message) {
            return new FiJobResult(false, false, message, errorCode);
        }
    }
} 