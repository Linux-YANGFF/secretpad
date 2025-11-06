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
import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.secretpad.manager.integration.job.JobManager;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.job.convert.FiKusciaJobConverter;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;

import org.secretflow.v1alpha1.kusciaapi.Job;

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

import java.util.Optional;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;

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
    private final FiKusciaJobConverter fiKusciaJobConverter;
    private final JobManager jobManager;
    private final FiServingService fiServingService;
    private final EnvService envService;
    private final ApplicationEventPublisher eventPublisher;
    private final KusciaGrpcClientAdapter kusciaGrpcClientAdapter;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${secretpad.data.dir-path:/app/data/}")
    private String dataDir;

    @Value("${secretpad.node-id:}")
    private String localNodeId;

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
        
        // 检查任务状态，如果任务已停止则直接返回
        if (isJobStopped(jobId)) {
            LOGGER.info("Job is already stopped, skipping execution: jobId={}, stage={}", jobId, stage);
            return FiJobResult.skipped("Job is already stopped");
        }
        
        boolean isInitiator = envService.isCurrentNodeEnvironment(context.getJob().getInitiatorNodeIdFromParties()) 
                                || localNodeId.equals("kuscia-system");
    
        try {
            switch (stage) {
                case PSI -> {
                    if (!isInitiator) {
                        return FiJobResult.skipped("PSI stage: non-initiator node");
                    }
                    executePsiStage(context);
                }
                case PREDICTION_CREATE_SERVING -> {
                    // Only center node in centralized mode should create serving
                    if (envService.isAutonomy() && !isInitiator) {
                        LOGGER.info("Prediction create serving stage: non-initiator node in P2P mode, jobId={}", context.getJob().getJobId());
                        return FiJobResult.skipped("Prediction create serving stage: non-initiator node in P2P mode");
                    }
                    executePredictionCreateServingStage(context);
                }
                case PREDICTION_EXECUTE -> {
                    // Only initiator should execute prediction
                    if (!isInitiator) {
                        LOGGER.info("Prediction execute stage: non-initiator node, jobId={}", context.getJob().getJobId());
                        return FiJobResult.skipped("Prediction execute stage: non-initiator node");
                    }
                    executePredictionExecuteStage(context);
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
        
        String jobId = context.getJob().getJobId();
        
        // Check if job already exists in Kuscia
        if (isJobExistsInKuscia(jobId)) {
            LOGGER.info("Job already exists in Kuscia, attempting to restart: jobId={}", jobId);
            boolean restartSuccessful = restartKusciaJob(jobId);
            
            if (!restartSuccessful) {
                // Job already succeeded, skip PSI stage and proceed to next stage
                LOGGER.info("PSI job already succeeded, skipping PSI stage and proceeding to serving creation: jobId={}", jobId);
                updateJobStatus(context.getJob(), CommonJobStatusEnum.FI_PSI_COMPLETED, null);
                executePredictionCreateServingStage(context);
                return;
            }
        } else {
            LOGGER.info("Job not exists in Kuscia, creating new job: jobId={}", jobId);
            var kusciaRequest = fiKusciaJobConverter.convert(context.getJob());
            jobManager.createJob(kusciaRequest);
            LOGGER.info("PSI job submitted: jobId={}", jobId);
        }
    }

    /**
     * Execute prediction create serving stage
     * Only responsible for creating serving and waiting for it to be ready
     */
    private void executePredictionCreateServingStage(JobContext context) {
        
        try {
            String servingId = context.getJob().getJobId();
            String initiatorNodeId = context.getJob().getInitiatorNodeIdFromParties();
            
            // Check if serving already exists
            if (isServingExistsAndReady(servingId)) {
                LOGGER.info("Serving already exists and ready, skipping creation: servingId={}", servingId);
                if (envService.isAutonomy() && initiatorNodeId.equals(localNodeId)) {
                    executePredictionExecuteStage(context);
                } else {
                    updateJobStatus(context.getJob(), CommonJobStatusEnum.FI_SERVING_READY, null);
                }
                return;
            }
            
            List<PredictModelServingRequest.PartyConfig> partyConfigs = parsePartyConfigs(
                    context.getJob().getPartyConfigs(), servingId, initiatorNodeId);
            
            fiServingService.createServing(
                    context.getJob().getSourceProjectId(),
                    context.getJob().getModelId(),
                    servingId,
                    partyConfigs);
            
            if (!fiServingService.waitForServingReady(servingId)) {
                throw SecretpadException.of(FiErrorCode.FI_SERVING_STARTUP_FAILED, 
                        "Serving startup failed: " + servingId);
            }
            
            if (isJobStopped(context.getJob().getJobId())) {
                LOGGER.info("fi job stopped");
                return;
            }
            
            if (envService.isAutonomy() && initiatorNodeId.equals(localNodeId)) {
                executePredictionExecuteStage(context);
            } else {
                updateJobStatus(context.getJob(), CommonJobStatusEnum.FI_SERVING_READY, null);
            }
            
        } catch (Exception e) {
            throw SecretpadException.of(FiErrorCode.FI_SERVING_STARTUP_FAILED, 
                    "Create serving failed: " + e.getMessage());
        }
    }
    
    /**
     * Execute prediction execute stage
     * Only responsible for executing prediction after serving is ready
     */
    private void executePredictionExecuteStage(JobContext context) {
        LOGGER.info("Prediction execute stage started: jobId={}, nodeId={}", 
                context.getJob().getJobId(), envService.getPlatformNodeId());
        
        try {
            String servingId = context.getJob().getJobId();
            String initiatorNodeId = context.getJob().getInitiatorNodeIdFromParties();
            
            List<PredictModelServingRequest.PartyConfig> partyConfigs = parsePartyConfigs(
                    context.getJob().getPartyConfigs(), servingId, initiatorNodeId);
            
            String inputFilePath = buildInputFilePath(context);
            String inputColumnName = partyConfigs.stream()
                    .filter(party -> party.getNodeId().equals(initiatorNodeId))
                    .findFirst()
                    .map(PredictModelServingRequest.PartyConfig::getJoinId)
                    .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_DATATABLE_FEATURE_FILE_NOT_FOUND, "Join id not found for initiator"));
            String outputResultColumn = context.getJob().getResultColumns();

            // Choose execution method based on deployment mode
            if (envService.isAutonomy()) {
                // P2P mode: direct execution without status notification
                LOGGER.info("P2P mode: executing prediction without status notification");
                fiServingService.executeStreamPrediction(
                        servingId,
                        context.getJob().getProjectId(),
                        initiatorNodeId,
                        inputFilePath,
                        inputColumnName,
                        outputResultColumn);
            } else {
                // Centralized mode: execute with status notification
                LOGGER.debug("Centralized mode: executing prediction with status notification");
                fiServingService.executeStreamPredictionWithStatusNotification(
                        servingId,
                        context.getJob().getProjectId(),
                        initiatorNodeId,
                        inputFilePath,
                        inputColumnName,
                        outputResultColumn);
            }

            updateJobStatus(context.getJob(), CommonJobStatusEnum.SUCCEED, null);
            
        } catch (Exception e) {
            // Handle thread interruption gracefully
            if (e instanceof InterruptedException || Thread.currentThread().isInterrupted()) {
                Thread.currentThread().interrupt();
                LOGGER.warn("Prediction execution interrupted: jobId={}", context.getJob().getJobId());
                handleExecutionException(context, e, "Prediction execution interrupted");
            } else {
                handleExecutionException(context, e, "Prediction execution failed");
            }
        }
    }

    private JobContext loadJobContext(String jobId) {
        FiProjectJobDO job = fiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_JOB_NOT_FOUND, "Job not found: " + jobId));

        return new JobContext(job);
    }
    
    public boolean isJobStopped(String jobId) {
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (jobOpt.isPresent()) {
            String status = jobOpt.get().getStatus();
            return CommonJobStatusEnum.STOPPED.name().equals(status);
        }
        return false;
    }

    private List<PredictModelServingRequest.PartyConfig> parsePartyConfigs(String partyConfigJson, String jobId, String initiatorNodeId) {
        try {
            // Check for null or empty party config JSON
            if (partyConfigJson == null || partyConfigJson.trim().isEmpty()) {
                throw new IllegalArgumentException("Party config JSON cannot be null or empty");
            }
            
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

    private String buildInputFilePath(JobContext context) {
        String initiatorNodeId = context.getJob().getInitiatorNodeIdFromParties();
        String fileName = DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + 
                initiatorNodeId + "-" + context.getJob().getJobId() + "-output";
        return Paths.get(dataDir, initiatorNodeId, fileName).toString();
    }

    /**
     * Update job status with consistent event publishing
     * Ensures both P2P and centralized modes have unified status handling
     */
    private void updateJobStatus(FiProjectJobDO job, CommonJobStatusEnum status, String errorMessage) {
        String oldStatus = job.getStatus();
        job.setStatus(status.name());
        job.setErrMsg(errorMessage);
        job.setGmtModified(LocalDateTime.now());
        
        if (status == CommonJobStatusEnum.SUCCEED || status == CommonJobStatusEnum.FAILED) {
            job.setFinishedTime(LocalDateTime.now());
        }
        fiProjectJobRepository.save(job);

        try {
            FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
                    job, oldStatus, status.name(), errorMessage);
            eventPublisher.publishEvent(event);
            LOGGER.debug("Published job status change event: jobId={}, from={}, to={}", 
                    job.getJobId(), oldStatus, status.name());
        } catch (Exception e) {
            LOGGER.warn("Failed to publish status change event: jobId={}, error={}", 
                    job.getJobId(), e.getMessage());
        }
    }

    /**
     * Unified exception handling for all execution stages
     */
    private void handleExecutionException(JobContext context, Exception e, String operation) {
        String jobId = context.getJob().getJobId();
        
        SecretpadException secretpadException;
        if (e instanceof SecretpadException) {
            secretpadException = (SecretpadException) e;
            LOGGER.error("{}: jobId={}, error={}", operation, jobId, e.getMessage(), e);
        } else {
            secretpadException = SecretpadException.of(FiErrorCode.FI_PREDICTION_EXECUTION_FAILED, 
                    operation + ": " + e.getMessage());
            LOGGER.error("{}: jobId={}, error={}", operation, jobId, e.getMessage(), e);
        }
        
        handleJobFailure(context, secretpadException);
        throw secretpadException;
    }
    
    /**
     * Handle job failure with unified error processing
     */
    private void handleJobFailure(JobContext context, SecretpadException e) {
        String jobId = context.getJob().getJobId();
        
        try {
            updateJobStatus(context.getJob(), CommonJobStatusEnum.FAILED, e.getMessage());
            cleanupServingResources(jobId);
            handleModeSpecificFailure(context, e);
        } catch (Exception ex) {
            LOGGER.error("Failed to handle job failure: jobId={}", jobId, ex);
        }
    }
    
    /**
     * Cleanup serving resources with retry mechanism and error handling
     */
    private void cleanupServingResources(String servingId) {
        final int maxRetries = 3;
        
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                fiServingService.deleteServing(servingId);
                LOGGER.info("Serving cleanup completed: servingId={}, attempt={}/{}", 
                        servingId, attempt, maxRetries);
                return; // Success, exit method
            } catch (Exception e) {
                LOGGER.warn("Failed to cleanup serving: servingId={}, attempt={}/{}, error={}", 
                        servingId, attempt, maxRetries, e.getMessage());
                
                if (attempt == maxRetries) {
                    // All attempts failed
                    LOGGER.error("All serving cleanup attempts failed: servingId={}, giving up after {} attempts", 
                            servingId, maxRetries, e);
                } else {
                    // Wait before retry with exponential backoff
                    try {
                        long backoffMs = 1000L * attempt; // 1s, 2s, 3s
                        LOGGER.debug("Waiting {}ms before retry: servingId={}", backoffMs, servingId);
                        Thread.sleep(backoffMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        LOGGER.warn("Serving cleanup retry interrupted: servingId={}", servingId);
                        break; // Exit retry loop on interruption
                    }
                }
            }
        }
    }
    
    /**
     * Handle deployment mode specific failure processing
     */
    private void handleModeSpecificFailure(JobContext context, SecretpadException e) {
        try {
            if (envService.isAutonomy()) {
                // P2P mode: local error handling only
                LOGGER.debug("P2P mode: local error handling completed for jobId={}", 
                        context.getJob().getJobId());
            } else {
                // Centralized mode: may need additional center/edge coordination
                LOGGER.debug("Centralized mode: error handling completed for jobId={}", 
                        context.getJob().getJobId());
                // Note: Status notification to center is handled by the event system
            }
        } catch (Exception ex) {
            LOGGER.warn("Mode-specific failure handling error: jobId={}, error={}", 
                    context.getJob().getJobId(), ex.getMessage());
        }
    }

    private boolean isJobExistsInKuscia(String jobId) {
        try {
            Job.QueryJobRequest request = Job.QueryJobRequest.newBuilder()
                    .setJobId(jobId)
                    .build();
            Job.QueryJobResponse response = kusciaGrpcClientAdapter.queryJob(request);
            return response.getStatus().getCode() == 0;
        } catch (Exception e) {
            LOGGER.debug("Failed to query job in Kuscia: jobId={}, error={}", jobId, e.getMessage());
            return false;
        }
    }

    private boolean isServingExistsAndReady(String servingId) {
        try {
            var status = fiServingService.queryServingStatus(servingId);
            return status != null && status.isAvailable();
        } catch (Exception e) {
            LOGGER.debug("Failed to query serving status: servingId={}, error={}", servingId, e.getMessage());
            return false;
        }
    }

    /**
     * Restart Kuscia job
     * @param jobId job ID
     * @return true if job restarted successfully, false if job already succeeded (no need to restart)
     */
    private boolean restartKusciaJob(String jobId) {
        try {
            Job.RestartJobRequest restartRequest = Job.RestartJobRequest.newBuilder()
                    .setJobId(jobId)
                    .build();
            Job.RestartJobResponse response = kusciaGrpcClientAdapter.restartJob(restartRequest);
            
            // Check response status
            if (response.getStatus().getCode() == 0) {
                LOGGER.info("Kuscia job restarted successfully: jobId={}", jobId);
                return true;
            } else if (response.getStatus().getCode() == 11211) {
                // Job already succeeded, no need to restart
                LOGGER.info("Kuscia job already succeeded, no need to restart: jobId={}, message={}", 
                    jobId, response.getStatus().getMessage());
                return false;
            } else {
                LOGGER.error("Failed to restart Kuscia job: jobId={}, code={}, message={}", 
                    jobId, response.getStatus().getCode(), response.getStatus().getMessage());
                throw SecretpadException.of(JobErrorCode.JOB_RESTART_ERROR, 
                    "Failed to restart job: " + response.getStatus().getMessage());
            }
        } catch (Exception e) {
            LOGGER.error("Failed to restart Kuscia job: jobId={}, error={}", jobId, e.getMessage());
            throw SecretpadException.of(JobErrorCode.JOB_RESTART_ERROR, "Failed to restart job: " + e.getMessage());
        }
    }
    
    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class JobContext {
        private FiProjectJobDO job;
    }

    public enum ExecuteStage {
        PSI, PREDICTION_CREATE_SERVING, PREDICTION_EXECUTE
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