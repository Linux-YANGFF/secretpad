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
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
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
     * CRITICAL: Fix inconsistent job states on startup
     * 
     * Problem: Some jobs have finished_time but status is not terminal state (FI_PSI_COMPLETED, FI_SERVING_READY)
     * This causes them to be recovered/restarted on every server restart, creating resource leaks.
     * 
     * Solution: Find all inconsistent jobs and update them to FAILED status.
     * 
     * Uses ApplicationReadyEvent instead of @PostConstruct to ensure:
     * 1. Transaction manager is fully initialized
     * 2. All Spring Beans are ready
     * 3. Database connections are established
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void fixInconsistentJobsOnStartup() {
        try {
            log.info("Checking for inconsistent FI job states on startup...");
            
            List<FiProjectJobDO> allJobs = fiProjectJobRepository.findAll();
            List<FiProjectJobDO> inconsistentJobs = allJobs.stream()
                .filter(job -> job.getFinishedTime() != null && !job.isTerminalState())
                .toList();
            
            if (inconsistentJobs.isEmpty()) {
                log.info("No inconsistent FI jobs found");
                return;
            }
            
            log.warn("Found {} FI jobs with inconsistent state (has finished_time but not terminal state), fixing...", 
                    inconsistentJobs.size());
            
            for (FiProjectJobDO job : inconsistentJobs) {
                String oldStatus = job.getStatus();
                job.setStatus("FAILED");
                job.setErrMsg(String.format(
                    "Recovered from inconsistent state during startup: status was %s but had finished_time=%s", 
                    oldStatus, job.getFinishedTime()));
                job.setGmtModified(java.time.LocalDateTime.now());
                fiProjectJobRepository.save(job);
                
                log.info("Fixed inconsistent FI job: jobId={}, oldStatus={}, finishedTime={}", 
                        job.getJobId(), oldStatus, job.getFinishedTime());
            }
            
            log.info("Successfully fixed {} inconsistent FI jobs", inconsistentJobs.size());
            
        } catch (Exception e) {
            log.error("Failed to fix inconsistent FI jobs on startup (non-fatal): {}", e.getMessage(), e);
            // Don't throw - this is a non-fatal cleanup operation
        }
    }
    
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
                String errorMsg = String.format("Cannot determine current stage for resume: status=%s", 
                        context.getStatus());
                log.error("Resume job failed: jobId={}, {}", jobId, errorMsg);
                
                // CRITICAL FIX: Update job status to FAILED when resume fails
                handleResumeFailure(jobId, errorMsg);
                return false;
            }
            
            log.info("Resuming job from stage: jobId={}, stage={}", jobId, currentStage);
            
            // Delegate to orchestrate method
            orchestrate(jobId, currentStage);
            
            return true;
            
        } catch (Exception e) {
            log.error("Failed to resume job: jobId={}, error={}", jobId, e.getMessage(), e);
            
            // CRITICAL FIX: Update job status to FAILED on exception
            handleResumeFailure(jobId, "Resume failed: " + e.getMessage());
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
            // 检查点1: 在每个阶段开始前检查任务是否已被停止
            FiProjectJobDO currentJob = fiProjectJobRepository.findByJobId(context.getJobId()).orElse(null);
            if (currentJob != null && currentJob.isTerminalState()) {
                log.info("Job reached terminal state during stage chain: jobId={}, status={}", 
                        context.getJobId(), currentJob.getStatus());
                // 设置停止标志，通知正在执行的阶段
                context.requestStop();
                break;
            }
            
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
                FiJobContext newContext = loadContext(context.getJobId());
                // 保持停止标志状态
                if (context.isStopRequested()) {
                    newContext.requestStop();
                }
                context = newContext;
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
            case "FI_PSI_COMPLETED" -> FiJobStateMachine.ExecutionStage.SERVING_CREATION;
            case "FI_SERVING_READY", "PREDICTING" -> FiJobStateMachine.ExecutionStage.PREDICTION;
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
     * CRITICAL: Must cleanup resources and update status to FAILED
     *
     * @param jobId job ID
     * @param error the error that occurred
     */
    private void handleOrchestrationError(String jobId, Exception error) {
        try {
            fiProjectJobRepository.findByJobId(jobId).ifPresent(job -> {
                // Update job status to FAILED
                job.setStatus("FAILED");
                job.setErrMsg(String.format("Orchestration failed: %s", error.getMessage()));
                job.setGmtModified(java.time.LocalDateTime.now());
                job.setFinishedTime(java.time.LocalDateTime.now());
                fiProjectJobRepository.save(job);
                
                log.error("Job marked as FAILED: jobId={}, error={}", jobId, error.getMessage());
            });
        } catch (Exception e) {
            log.error("CRITICAL: Failed to update job status after orchestration error: jobId={}", jobId, e);
        }
    }
    
    /**
     * Handle resume failure
     * CRITICAL: This method MUST update job status to FAILED to prevent job from getting stuck
     *
     * @param jobId job ID
     * @param errorMessage the error message
     */
    private void handleResumeFailure(String jobId, String errorMessage) {
        try {
            fiProjectJobRepository.findByJobId(jobId).ifPresent(job -> {
                job.setStatus("FAILED");
                job.setErrMsg(String.format("Resume failed: %s", errorMessage));
                job.setGmtModified(java.time.LocalDateTime.now());
                job.setFinishedTime(java.time.LocalDateTime.now());
                fiProjectJobRepository.save(job);
            });
            log.error("Job status updated to FAILED after resume failure: jobId={}, error={}", 
                    jobId, errorMessage);
        } catch (Exception e) {
            log.error("CRITICAL: Failed to update job status after resume failure: jobId={}", jobId, e);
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
    
    /**
     * Listen to FI job status change events and resume execution when PSI completes
     * This is the ONLY event listener in the new architecture - it triggers orchestration continuation
     * 
     * CRITICAL: This method MUST handle all exceptions and update job status to FAILED if resume fails
     * 
     * @param event status change event
     */
    /**
     * 监听任务状态变更事件（数据库同步驱动架构的核心）
     * 
     * 工作流程：
     * 1. 中心节点 PSI 完成：PsiJobSyncProcessor 更新状态 -> 发布 FI_PSI_COMPLETED 事件
     *    -> 本监听器调用 resumeJob() -> 中心节点继续执行 SERVING_CREATION
     * 
     * 2. 中心节点 Serving 创建完成：状态更新为 FI_SERVING_READY -> EntityChangeListener 捕获
     *    -> SSE 推送到边缘节点 -> 边缘节点 syncData() 更新本地数据库并发布事件
     *    -> 边缘节点本监听器接收到 FI_SERVING_READY -> 调用 resumeJob() -> 边缘节点执行 PREDICTION
     * 
     * 3. resumeJob() 内部会根据当前节点类型和部署策略，判断是否应该执行对应阶段
     * 
     * CRITICAL: 必须处理所有关键状态变更（FI_PSI_COMPLETED, FI_SERVING_READY），
     *           因为这些是触发下一阶段执行的唯一入口
     */
    @org.springframework.context.event.EventListener
    @org.springframework.scheduling.annotation.Async
    public void onFiJobStatusChange(FiProjectJobDO.StatusChangeEvent event) {
        String toStatus = event.getToStatus();
        String fromStatus = event.getFromStatus();
        String jobId = event.getJobId();
        
        log.info("FiJobOrchestrator received status change event: jobId={}, fromStatus={}, toStatus={}", 
                jobId, fromStatus, toStatus);
        
        // CRITICAL: 优先检查终态，如果任务变更为终态（STOPPED/FAILED/SUCCEED等），立即返回
        // 这避免了停止请求和继续执行之间的竞态条件
        if (isTerminalStatus(toStatus)) {
            log.info("Job reached terminal status, skip orchestration: jobId={}, status={}", 
                    jobId, toStatus);
            return;
        }
        
        // 双重检查：从数据库再次验证任务状态（防止事件延迟）
        FiProjectJobDO job = fiProjectJobRepository.findByJobId(jobId).orElse(null);
        if (job != null && job.isTerminalState()) {
            log.info("Job already in terminal state (from DB), skip orchestration: jobId={}, status={}", 
                    jobId, job.getStatus());
            return;
        }
        
        // 处理关键状态变更，调用 resumeJob 继续执行下一阶段
        // resumeJob 内部会判断当前节点是否应该执行对应的阶段
        try {
            if ("FI_PSI_COMPLETED".equals(toStatus)) {
                log.info("PSI completed, resuming job for SERVING_CREATION: jobId={}", jobId);
                boolean resumed = resumeJob(jobId);
                if (!resumed) {
                    log.error("CRITICAL: Failed to resume job after PSI completion: jobId={}", jobId);
                }
            } else if ("FI_SERVING_READY".equals(toStatus)) {
                log.info("Serving ready, resuming job for PREDICTION: jobId={}", jobId);
                boolean resumed = resumeJob(jobId);
                if (!resumed) {
                    log.error("CRITICAL: Failed to resume job after serving ready: jobId={}", jobId);
                }
            }
        } catch (Exception e) {
            log.error("CRITICAL: Uncaught exception while resuming job: jobId={}, toStatus={}, error={}", 
                    jobId, toStatus, e.getMessage(), e);
            handleResumeFailure(jobId, "Uncaught exception: " + e.getMessage());
        }
    }
    
    /**
     * 检查状态是否为终态
     * 
     * @param status 任务状态
     * @return true 如果是终态, false 否则
     */
    private boolean isTerminalStatus(String status) {
        return "STOPPED".equals(status) || 
               "FAILED".equals(status) || 
               "SUCCEED".equals(status) || 
               "CANCELED".equals(status);
    }
}

