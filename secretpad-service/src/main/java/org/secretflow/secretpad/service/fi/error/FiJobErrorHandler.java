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

package org.secretflow.secretpad.service.fi.error;

import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.fi.kuscia.KusciaJobManager;
import org.secretflow.secretpad.service.fi.serving.ServingLifecycleService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * FI job error handler
 * Centralized error handling and resource cleanup for FI jobs
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FiJobErrorHandler {
    
    private final FiProjectJobRepository fiProjectJobRepository;
    private final ServingLifecycleService servingLifecycleService;
    private final KusciaJobManager kusciaJobManager;
    private final ApplicationEventPublisher eventPublisher;
    
    private static final int MAX_CLEANUP_RETRIES = 3;
    private static final long CLEANUP_RETRY_BACKOFF_MS = 1000L;
    
    /**
     * Handle job failure with comprehensive error handling and cleanup
     *
     * @param jobId job ID
     * @param exception the exception that caused the failure
     * @param errorMessage custom error message
     */
    @Transactional(rollbackFor = Exception.class)
    public void handleJobFailure(String jobId, Exception exception, String errorMessage) {
        log.error("Handling job failure: jobId={}, error={}", jobId, errorMessage, exception);
        
        try {
            // Step 1: Load job
            Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
            if (jobOpt.isEmpty()) {
                log.warn("Job not found for failure handling: jobId={}", jobId);
                return;
            }
            
            FiProjectJobDO job = jobOpt.get();
            String oldStatus = job.getStatus();
            
            // Step 2: Update job status to FAILED
            updateJobStatusToFailed(job, errorMessage);
            
            // Step 3: Clean up resources
            cleanupJobResources(jobId);
            
            // Step 4: Publish failure event
            publishFailureEvent(job, oldStatus, errorMessage);
            
            log.info("Job failure handled successfully: jobId={}, error={}", jobId, errorMessage);
            
        } catch (Exception e) {
            log.error("Failed to handle job failure: jobId={}, error={}", jobId, e.getMessage(), e);
            // Don't throw to avoid cascading failures
        }
    }
    
    /**
     * Handle stage execution failure
     *
     * @param jobId job ID
     * @param stageName stage name that failed
     * @param exception the exception
     * @param errorMessage error message
     */
    @Transactional(rollbackFor = Exception.class)
    public void handleStageFailure(String jobId, String stageName, Exception exception, String errorMessage) {
        String detailedMessage = String.format("Stage '%s' failed: %s", stageName, errorMessage);
        log.error("Handling stage failure: jobId={}, stage={}, error={}", 
                jobId, stageName, errorMessage, exception);
        
        handleJobFailure(jobId, exception, detailedMessage);
    }
    
    /**
     * Clean up all resources associated with a job
     *
     * @param jobId job ID
     */
    public void cleanupJobResources(String jobId) {
        log.info("Starting resource cleanup for job: {}", jobId);
        
        // Step 1: Clean up serving resources
        cleanupServingResources(jobId);
        
        // Step 2: Clean up Kuscia job (optional, best effort)
        cleanupKusciaJob(jobId);
        
        log.info("Resource cleanup completed for job: {}", jobId);
    }
    
    /**
     * Clean up serving resources with retry mechanism
     *
     * @param servingId serving ID (same as job ID)
     */
    public void cleanupServingResources(String servingId) {
        log.info("Starting serving cleanup: servingId={}", servingId);
        
        for (int attempt = 1; attempt <= MAX_CLEANUP_RETRIES; attempt++) {
            try {
                servingLifecycleService.deleteServing(servingId);
                log.info("Serving cleanup completed: servingId={}, attempt={}/{}",
                        servingId, attempt, MAX_CLEANUP_RETRIES);
                return; // Success
                
            } catch (Exception e) {
                log.warn("Serving cleanup attempt failed: servingId={}, attempt={}/{}, error={}",
                        servingId, attempt, MAX_CLEANUP_RETRIES, e.getMessage());
                
                if (attempt == MAX_CLEANUP_RETRIES) {
                    log.error("All serving cleanup attempts failed: servingId={}, giving up after {} attempts",
                            servingId, MAX_CLEANUP_RETRIES, e);
                    return; // Give up after max retries
                }
                
                // Exponential backoff
                try {
                    long backoffMs = CLEANUP_RETRY_BACKOFF_MS * attempt;
                    Thread.sleep(backoffMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    log.warn("Serving cleanup retry interrupted: servingId={}", servingId);
                    return;
                }
            }
        }
    }
    
    /**
     * Clean up Kuscia job (best effort, don't fail if unsuccessful)
     *
     * @param jobId job ID
     */
    public void cleanupKusciaJob(String jobId) {
        try {
            if (kusciaJobManager.exists(jobId)) {
                kusciaJobManager.stop(jobId);
                log.info("Kuscia job stopped: jobId={}", jobId);
                
                // Optionally delete (commented out as it might interfere with debugging)
                // kusciaJobManager.delete(jobId);
                // log.info("Kuscia job deleted: jobId={}", jobId);
            }
        } catch (Exception e) {
            log.warn("Failed to cleanup Kuscia job: jobId={}, error={}", jobId, e.getMessage());
            // Don't throw, this is best effort
        }
    }
    
    /**
     * Classify error for potential retry or recovery decisions
     *
     * @param exception the exception
     * @return error classification
     */
    public ErrorClassification classifyError(Exception exception) {
        if (exception instanceof SecretpadException) {
            SecretpadException secretpadException = (SecretpadException) exception;
            int errorCode = secretpadException.getErrorCode().getCode();
            
            // Classify based on error code
            if (isTransientError(errorCode)) {
                return ErrorClassification.TRANSIENT;
            } else if (isConfigurationError(errorCode)) {
                return ErrorClassification.CONFIGURATION;
            } else if (isResourceError(errorCode)) {
                return ErrorClassification.RESOURCE;
            }
        }
        
        // Check exception type
        if (exception instanceof InterruptedException || 
            Thread.currentThread().isInterrupted()) {
            return ErrorClassification.INTERRUPTED;
        }
        
        if (exception.getCause() instanceof java.net.SocketTimeoutException ||
            exception.getCause() instanceof java.net.ConnectException) {
            return ErrorClassification.NETWORK;
        }
        
        return ErrorClassification.UNKNOWN;
    }
    
    /**
     * Check if error is retriable
     *
     * @param classification error classification
     * @return true if retriable, false otherwise
     */
    public boolean isRetriable(ErrorClassification classification) {
        return classification == ErrorClassification.TRANSIENT ||
               classification == ErrorClassification.NETWORK;
    }
    
    // Private helper methods
    
    private void updateJobStatusToFailed(FiProjectJobDO job, String errorMessage) {
        job.setStatus(CommonJobStatusEnum.FAILED.name());
        job.setErrMsg(errorMessage);
        job.setFinishedTime(LocalDateTime.now());
        job.setGmtModified(LocalDateTime.now());
        fiProjectJobRepository.save(job);
        
        log.info("Job status updated to FAILED: jobId={}, error={}", job.getJobId(), errorMessage);
    }
    
    private void publishFailureEvent(FiProjectJobDO job, String oldStatus, String errorMessage) {
        try {
            FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
                    job, oldStatus, CommonJobStatusEnum.FAILED.name(), errorMessage);
            eventPublisher.publishEvent(event);
            
            log.debug("Published job failure event: jobId={}, from={}, to=FAILED",
                    job.getJobId(), oldStatus);
        } catch (Exception e) {
            log.warn("Failed to publish failure event: jobId={}, error={}",
                    job.getJobId(), e.getMessage());
            // Don't throw, event publishing is not critical
        }
    }
    
    private boolean isTransientError(int errorCode) {
        // Define transient error codes that might be resolved by retry
        return errorCode >= 5000 && errorCode < 6000; // Network/timeout errors
    }
    
    private boolean isConfigurationError(int errorCode) {
        // Define configuration error codes
        return errorCode >= 4000 && errorCode < 5000; // Configuration errors
    }
    
    private boolean isResourceError(int errorCode) {
        // Define resource error codes
        return errorCode >= 6000 && errorCode < 7000; // Resource errors
    }
    
    /**
     * Error classification enumeration
     */
    public enum ErrorClassification {
        TRANSIENT,       // Temporary error, might be resolved by retry
        NETWORK,         // Network-related error
        CONFIGURATION,   // Configuration error
        RESOURCE,        // Resource unavailable
        INTERRUPTED,     // Thread interrupted
        UNKNOWN          // Unknown error type
    }
}



