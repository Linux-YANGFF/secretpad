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

import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.fi.context.FiJobContext;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;

/**
 * Abstract base class for stage executors
 * Implements the template method pattern for stage execution
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@RequiredArgsConstructor
public abstract class AbstractStageExecutor {
    
    protected final FiProjectJobRepository fiProjectJobRepository;
    protected final FiJobStateMachine stateMachine;
    
    /**
     * Template method for executing a stage
     * Defines the overall execution flow with hooks for customization
     *
     * @param context job execution context
     * @return stage execution result
     */
    public final StageResult execute(FiJobContext context) {
        String jobId = context.getJobId();
        String stageName = getStageName();
        
        log.info("Starting stage execution: jobId={}, stage={}", jobId, stageName);
        
        try {
            // 检查点1: 在开始执行前检查停止信号
            if (context.isStopRequested()) {
                log.info("Stage aborted due to stop request: jobId={}, stage={}", jobId, stageName);
                return StageResult.skipped("Job stopped by user request");
            }
            
            // 1. Pre-check
            preCheck(context);
            
            // 2. CRITICAL: Check if job is already in terminal state
            FiProjectJobDO currentJob = fiProjectJobRepository.findByJobId(jobId).orElse(null);
            if (currentJob != null && currentJob.isTerminalState()) {
                log.info("Job already in terminal state, abort stage execution: jobId={}, status={}, stage={}", 
                        jobId, currentJob.getStatus(), stageName);
                return StageResult.skipped("Job already in terminal state: " + currentJob.getStatus());
            }
            
            // 检查点2: 再次检查停止信号
            if (context.isStopRequested()) {
                log.info("Stage aborted during pre-check due to stop request: jobId={}, stage={}", 
                        jobId, stageName);
                return StageResult.skipped("Job stopped by user request");
            }
            
            // 3. Check if should skip
            if (shouldSkip(context)) {
                String reason = String.format("Stage %s skipped for job %s", stageName, jobId);
                log.info(reason);
                return StageResult.skipped(reason);
            }
            
            // 4. Execute stage logic
            StageResult result = doExecute(context);
            
            // 5. Post-process
            postProcess(context, result);
            
            log.info("Stage execution completed: jobId={}, stage={}, success={}", 
                jobId, stageName, result.isSuccess());
            
            return result;
            
        } catch (FiJobContext.StopRequestedException e) {
            // 协作式停止：这是正常的停止流程，不应该记录为错误
            log.info("Stage stopped by user request: jobId={}, stage={}", jobId, stageName);
            return StageResult.skipped("Job stopped by user request");
        } catch (SecretpadException e) {
            log.error("Stage execution failed with SecretpadException: jobId={}, stage={}, error={}", 
                jobId, stageName, e.getMessage(), e);
            return handleException(context, e);
        } catch (Exception e) {
            log.error("Stage execution failed with unexpected exception: jobId={}, stage={}, error={}", 
                jobId, stageName, e.getMessage(), e);
            return handleException(context, e);
        }
    }
    
    /**
     * Pre-check before executing stage
     * Can be overridden by subclasses for custom validation
     *
     * @param context job execution context
     * @throws SecretpadException if pre-check fails
     */
    protected void preCheck(FiJobContext context) {
        // Default implementation: check if job is stopped
        if (isJobStopped(context.getJobId())) {
            throw new RuntimeException("Job is already stopped: " + context.getJobId());
        }
    }
    
    /**
     * Check if stage should be skipped
     *
     * @param context job execution context
     * @return true if stage should be skipped, false otherwise
     */
    protected boolean shouldSkip(FiJobContext context) {
        // Default implementation: check deployment strategy
        FiJobStateMachine.ExecutionStage stage = getExecutionStage();
        if (stage != null && context.getDeploymentStrategy() != null) {
            return !context.getDeploymentStrategy().shouldExecuteStage(context.getJob(), stage);
        }
        return false;
    }
    
    /**
     * Execute the stage logic
     * Must be implemented by subclasses
     *
     * @param context job execution context
     * @return stage execution result
     * @throws Exception if execution fails
     */
    protected abstract StageResult doExecute(FiJobContext context) throws Exception;
    
    /**
     * Post-process after stage execution
     * Can be overridden by subclasses for custom post-processing
     *
     * @param context job execution context
     * @param result  stage execution result
     */
    protected void postProcess(FiJobContext context, StageResult result) {
        // Default implementation: update job status if successful
        if (result.isSuccess() && !result.isSkipped()) {
            String nextStatus = getNextStatus(context, result);
            if (nextStatus != null) {
                updateJobStatus(context.getJob(), nextStatus, null);
            }
        }
    }
    
    /**
     * Handle exception during stage execution
     *
     * @param context job execution context
     * @param exception the exception that occurred
     * @return stage execution result
     */
    protected StageResult handleException(FiJobContext context, Exception exception) {
        String jobId = context.getJobId();
        String errorMessage = String.format("Stage %s failed: %s", 
            getStageName(), exception.getMessage());
        
        // CRITICAL: 检查任务是否已被停止（防止停止后仍更新为 FAILED）
        // 重新从数据库加载最新状态
        FiProjectJobDO currentJob = fiProjectJobRepository.findByJobId(jobId).orElse(null);
        if (currentJob != null && currentJob.isTerminalState()) {
            log.info("Job already in terminal state, skip FAILED update: jobId={}, status={}", 
                    jobId, currentJob.getStatus());
            return StageResult.skipped("Job already in terminal state: " + currentJob.getStatus());
        }
        
        // Update job status to FAILED
        updateJobStatus(context.getJob(), "FAILED", errorMessage);
        
        return StageResult.failed(errorMessage, exception);
    }
    
    /**
     * Update job status
     *
     * @param job job entity
     * @param status new status
     * @param errorMessage error message if failed
     */
    protected void updateJobStatus(FiProjectJobDO job, String status, String errorMessage) {
        if (job == null) {
            return;
        }
        
        String oldStatus = job.getStatus();
        
        // Validate state transition
        try {
            stateMachine.validateTransition(oldStatus, status);
        } catch (Exception e) {
            log.warn("Invalid state transition: {} -> {}, skipping update", oldStatus, status);
            return;
        }
        
        job.setStatus(status);
        job.setErrMsg(errorMessage);
        job.setGmtModified(LocalDateTime.now());
        
        // Set finishedTime for all terminal states
        if ("SUCCEED".equals(status) || "FAILED".equals(status) || 
            "STOPPED".equals(status) || "CANCELED".equals(status)) {
            job.setFinishedTime(LocalDateTime.now());
        }
        
        fiProjectJobRepository.save(job);
        
        log.info("Job status updated: jobId={}, from={}, to={}", 
            job.getJobId(), oldStatus, status);
    }
    
    /**
     * Check if job is stopped
     *
     * @param jobId job ID
     * @return true if job is stopped, false otherwise
     */
    protected boolean isJobStopped(String jobId) {
        return fiProjectJobRepository.findByJobId(jobId)
            .map(job -> "STOPPED".equals(job.getStatus()))
            .orElse(false);
    }
    
    /**
     * Get the stage name
     * Must be implemented by subclasses
     *
     * @return stage name
     */
    protected abstract String getStageName();
    
    /**
     * Get the execution stage enum
     * Must be implemented by subclasses
     *
     * @return execution stage
     */
    protected abstract FiJobStateMachine.ExecutionStage getExecutionStage();
    
    /**
     * Get the next status after successful execution
     * Can be overridden by subclasses
     *
     * @param context job execution context
     * @param result stage execution result
     * @return next status, or null to keep current status
     */
    protected abstract String getNextStatus(FiJobContext context, StageResult result);
}



