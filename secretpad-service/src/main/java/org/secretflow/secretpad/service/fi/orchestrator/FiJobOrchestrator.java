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

package org.secretflow.secretpad.service.fi.orchestrator;

import org.secretflow.secretpad.common.errorcode.FiErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.fi.context.FiJobContext;
import org.secretflow.secretpad.service.fi.executor.AbstractStageExecutor;
import org.secretflow.secretpad.service.fi.executor.PredictionStageExecutor;
import org.secretflow.secretpad.service.fi.executor.PsiStageExecutor;
import org.secretflow.secretpad.service.fi.executor.ServingCreationStageExecutor;
import org.secretflow.secretpad.service.fi.executor.StageResult;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.fi.strategy.DeploymentStrategy;
import org.secretflow.secretpad.service.fi.strategy.DeploymentStrategyFactory;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * FI job orchestrator
 * Coordinates the execution of FI job stages
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FiJobOrchestrator {
    
    private final FiProjectJobRepository fiProjectJobRepository;
    private final FiJobStateMachine stateMachine;
    private final DeploymentStrategyFactory strategyFactory;
    private final PsiStageExecutor psiStageExecutor;
    private final ServingCreationStageExecutor servingCreationStageExecutor;
    private final PredictionStageExecutor predictionStageExecutor;
    
    /**
     * Orchestrate FI job execution
     * This is the main entry point for executing a FI job
     *
     * @param jobId the job ID to execute
     */
    public void orchestrate(String jobId) {
        orchestrate(jobId, null);
    }
    
    /**
     * Orchestrate FI job execution starting from a specific stage
     *
     * @param jobId the job ID to execute
     * @param startStage the stage to start from (null to determine from job status)
     */
    public void orchestrate(String jobId, FiJobStateMachine.ExecutionStage startStage) {
        log.info("Starting job orchestration: jobId={}, startStage={}", jobId, startStage);
        
        try {
            // Load job context
            FiJobContext context = loadContext(jobId);
            
            // Determine starting stage
            FiJobStateMachine.ExecutionStage currentStage = startStage != null 
                ? startStage 
                : getCurrentStage(context);
            
            if (currentStage == null) {
                log.warn("Cannot determine current stage for job: {}, status={}", 
                    jobId, context.getStatus());
                return;
            }
            
            // Check if should execute on this node
            if (!shouldExecuteOnCurrentNode(context, currentStage)) {
                log.info("Job should not execute on current node: jobId={}, stage={}", 
                    jobId, currentStage);
                return;
            }
            
            // Execute stages sequentially
            executeStageChain(context, currentStage);
            
            log.info("Job orchestration completed: jobId={}", jobId);
            
        } catch (Exception e) {
            log.error("Job orchestration failed: jobId={}, error={}", jobId, e.getMessage(), e);
            handleOrchestrationError(jobId, e);
        }
    }
    
    /**
     * Resume a job from its current state
     * This is the dedicated entry point for job recovery
     * 
     * @param jobId the job ID to resume
     * @return true if resume was initiated successfully, false otherwise
     */
    public boolean resumeJob(String jobId) {
        log.info("Resuming job: jobId={}", jobId);
        
        try {
            // Load job context
            FiJobContext context = loadContext(jobId);
            
            // Determine current stage from job status
            FiJobStateMachine.ExecutionStage currentStage = getCurrentStage(context);
            
            if (currentStage == null) {
                log.warn("Cannot determine current stage for resume: jobId={}, status={}", 
                    jobId, context.getStatus());
                return false;
            }
            
            log.info("Resuming job from stage: jobId={}, stage={}", jobId, currentStage);
            
            // Delegate to orchestrate method
            orchestrate(jobId, currentStage);
            
            return true;
            
        } catch (Exception e) {
            log.error("Failed to resume job: jobId={}, error={}", jobId, e.getMessage(), e);
            return false;
        }
    }
    
    /**
     * Execute a chain of stages starting from the given stage
     *
     * @param context job execution context
     * @param startStage the stage to start from
     */
    private void executeStageChain(FiJobContext context, FiJobStateMachine.ExecutionStage startStage) {
        FiJobStateMachine.ExecutionStage currentStage = startStage;
        
        while (currentStage != null) {
            // Get executor for current stage
            AbstractStageExecutor executor = getExecutor(currentStage);
            if (executor == null) {
                log.error("No executor found for stage: {}", currentStage);
                break;
            }
            
            // Execute stage
            StageResult result = executor.execute(context);
            
            // Check result
            if (!result.isSuccess()) {
                log.error("Stage execution failed: jobId={}, stage={}, error={}", 
                    context.getJobId(), currentStage, result.getErrorMessage());
                break;
            }
            
            if (result.isSkipped()) {
                log.info("Stage skipped: jobId={}, stage={}, reason={}", 
                    context.getJobId(), currentStage, result.getErrorMessage());
            }
            
            // Determine next stage
            if (!result.isShouldContinue()) {
                log.info("Stage execution chain terminated: jobId={}, stage={}", 
                    context.getJobId(), currentStage);
                break;
            }
            
            currentStage = getNextStage(currentStage, result);
            
            // Reload context for next stage
            if (currentStage != null) {
                context = loadContext(context.getJobId());
            }
        }
    }
    
    /**
     * Load job execution context
     *
     * @param jobId job ID
     * @return job execution context
     */
    private FiJobContext loadContext(String jobId) {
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
     * Get current execution stage from job status
     *
     * @param context job execution context
     * @return current execution stage, or null if cannot determine
     */
    private FiJobStateMachine.ExecutionStage getCurrentStage(FiJobContext context) {
        String status = context.getStatus();
        
        return switch (status) {
            case "RUNNING" -> FiJobStateMachine.ExecutionStage.PSI;
            case "PSI_COMPLETED", "SERVING_CREATING" -> FiJobStateMachine.ExecutionStage.SERVING_CREATION;
            case "SERVING_READY", "PREDICTING" -> FiJobStateMachine.ExecutionStage.PREDICTION;
            default -> {
                log.warn("Cannot map status to stage: status={}", status);
                yield null;
            }
        };
    }
    
    /**
     * Check if job should execute on current node
     *
     * @param context job execution context
     * @param stage execution stage
     * @return true if should execute, false otherwise
     */
    private boolean shouldExecuteOnCurrentNode(FiJobContext context, FiJobStateMachine.ExecutionStage stage) {
        DeploymentStrategy strategy = context.getDeploymentStrategy();
        if (strategy == null) {
            log.warn("No deployment strategy available");
            return false;
        }
        
        return strategy.shouldExecuteStage(context.getJob(), stage);
    }
    
    /**
     * Get executor for a specific stage
     *
     * @param stage execution stage
     * @return stage executor, or null if not found
     */
    private AbstractStageExecutor getExecutor(FiJobStateMachine.ExecutionStage stage) {
        return switch (stage) {
            case PSI -> psiStageExecutor;
            case SERVING_CREATION -> servingCreationStageExecutor;
            case PREDICTION -> predictionStageExecutor;
        };
    }
    
    /**
     * Get next stage after current stage
     *
     * @param currentStage current execution stage
     * @param result stage execution result
     * @return next stage, or null if no next stage
     */
    private FiJobStateMachine.ExecutionStage getNextStage(
            FiJobStateMachine.ExecutionStage currentStage, 
            StageResult result) {
        
        // Check if result specifies next stage
        if (result.getNextStage() != null) {
            try {
                return FiJobStateMachine.ExecutionStage.valueOf(result.getNextStage());
            } catch (IllegalArgumentException e) {
                log.warn("Invalid next stage specified: {}", result.getNextStage());
            }
        }
        
        // Default sequence
        return switch (currentStage) {
            case PSI -> FiJobStateMachine.ExecutionStage.SERVING_CREATION;
            case SERVING_CREATION -> FiJobStateMachine.ExecutionStage.PREDICTION;
            case PREDICTION -> null; // Last stage
        };
    }
    
    /**
     * Handle orchestration error
     *
     * @param jobId job ID
     * @param error the error that occurred
     */
    private void handleOrchestrationError(String jobId, Exception error) {
        try {
            fiProjectJobRepository.findByJobId(jobId).ifPresent(job -> {
                job.setStatus("FAILED");
                job.setErrMsg(String.format("Orchestration failed: %s", error.getMessage()));
                fiProjectJobRepository.save(job);
            });
        } catch (Exception e) {
            log.error("Failed to update job status after orchestration error: jobId={}", jobId, e);
        }
    }
    
    /**
     * Get stage executors map (for testing/debugging)
     *
     * @return map of stage to executor
     */
    public Map<FiJobStateMachine.ExecutionStage, AbstractStageExecutor> getStageExecutors() {
        Map<FiJobStateMachine.ExecutionStage, AbstractStageExecutor> executors = new HashMap<>();
        executors.put(FiJobStateMachine.ExecutionStage.PSI, psiStageExecutor);
        executors.put(FiJobStateMachine.ExecutionStage.SERVING_CREATION, servingCreationStageExecutor);
        executors.put(FiJobStateMachine.ExecutionStage.PREDICTION, predictionStageExecutor);
        return executors;
    }
}

