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
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.fi.context.FiJobContext;
import org.secretflow.secretpad.service.fi.error.FiJobErrorHandler;
import org.secretflow.secretpad.service.fi.orchestrator.FiJobOrchestrator;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.fi.strategy.DeploymentStrategy;
import org.secretflow.secretpad.service.fi.strategy.DeploymentStrategyFactory;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Optional;

/**
 * FI job executor (Refactored)
 * Simplified adapter layer that delegates execution to FiJobOrchestrator
 * 
 * This class maintains backward compatibility by preserving the public API
 * while delegating all business logic to the new orchestration framework.
 *
 * @author yangfangfan
 * @date 2025/07/09
 */
@Service
@RequiredArgsConstructor
public class FiJobExecutor {

    private final static Logger LOGGER = LoggerFactory.getLogger(FiJobExecutor.class);

    private final FiProjectJobRepository fiProjectJobRepository;
    private final FiJobOrchestrator orchestrator;
    private final DeploymentStrategyFactory strategyFactory;
    private final FiJobErrorHandler errorHandler;

    /**
     * Execute FI job
     * 
     * Adapter method that delegates to the orchestrator framework.
     * Maps legacy ExecuteStage enum to FiJobStateMachine.ExecutionStage.
     *
     * @param jobId job id
     * @param stage execution stage
     * @return execution result
     */
    public FiJobResult execute(String jobId, ExecuteStage stage) {
        LOGGER.info("Execute FI job: jobId={}, stage={}", jobId, stage);
        
        try {
            // Check if job is stopped
            if (isJobStopped(jobId)) {
                LOGGER.info("Job is already stopped, skipping execution: jobId={}, stage={}", jobId, stage);
                return FiJobResult.skipped("Job is already stopped");
            }
            
            // Map legacy stage to new execution stage
            FiJobStateMachine.ExecutionStage executionStage = mapToExecutionStage(stage);
            if (executionStage == null) {
                throw SecretpadException.of(FiErrorCode.FI_UNSUPPORTED_OPERATION, 
                    "Unsupported stage: " + stage);
            }
            
            // Load job context
            FiJobContext context = loadJobContext(jobId);
            
            // Check if current node should execute this stage
            if (!shouldExecuteStage(context, executionStage)) {
                LOGGER.info("Stage should not execute on current node: jobId={}, stage={}", 
                    jobId, executionStage);
                return FiJobResult.skipped("Stage not applicable for current node");
            }
            
            // Delegate to orchestrator
            orchestrator.orchestrate(jobId, executionStage);
            
            return FiJobResult.success();
            
        } catch (SecretpadException e) {
            LOGGER.error("FI job execution failed: jobId={}, stage={}, error={}", 
                jobId, stage, e.getMessage(), e);
            return FiJobResult.failed(e.getErrorCode().getCode(), e.getMessage());
        } catch (Exception e) {
            LOGGER.error("FI job execution failed: jobId={}, stage={}", jobId, stage, e);
            SecretpadException wrappedException = SecretpadException.of(
                FiErrorCode.FI_INTERNAL_ERROR, e.getMessage());
            return FiJobResult.failed(wrappedException.getErrorCode().getCode(), e.getMessage());
        }
    }

    /**
     * Load job execution context
     *
     * @param jobId job ID
     * @return job execution context
     */
    private FiJobContext loadJobContext(String jobId) {
        FiProjectJobDO job = fiProjectJobRepository.findByJobId(jobId)
            .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_JOB_NOT_FOUND, 
                "Job not found: " + jobId));
        
        DeploymentStrategy strategy = strategyFactory.getStrategy();
        
        return FiJobContext.builder()
            .job(job)
            .deploymentStrategy(strategy)
            .metadata(new HashMap<>())
            .build();
    }
    
    /**
     * Check if job is stopped
     *
     * @param jobId job ID
     * @return true if stopped, false otherwise
     */
    public boolean isJobStopped(String jobId) {
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (jobOpt.isPresent()) {
            String status = jobOpt.get().getStatus();
            return "STOPPED".equals(status);
        }
        return false;
    }
    
    /**
     * Map legacy ExecuteStage to new ExecutionStage
     *
     * @param stage legacy stage
     * @return new execution stage
     */
    private FiJobStateMachine.ExecutionStage mapToExecutionStage(ExecuteStage stage) {
        return switch (stage) {
            case PSI -> FiJobStateMachine.ExecutionStage.PSI;
            case PREDICTION_CREATE_SERVING -> FiJobStateMachine.ExecutionStage.SERVING_CREATION;
            case PREDICTION_EXECUTE -> FiJobStateMachine.ExecutionStage.PREDICTION;
        };
    }
    
    /**
     * Check if current node should execute the given stage
     *
     * @param context job execution context
     * @param stage execution stage
     * @return true if should execute, false otherwise
     */
    private boolean shouldExecuteStage(FiJobContext context, FiJobStateMachine.ExecutionStage stage) {
        DeploymentStrategy strategy = context.getDeploymentStrategy();
        if (strategy == null) {
            LOGGER.warn("No deployment strategy available for job: {}", context.getJobId());
            return false;
        }
        
        return strategy.shouldExecuteStage(context.getJob(), stage);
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