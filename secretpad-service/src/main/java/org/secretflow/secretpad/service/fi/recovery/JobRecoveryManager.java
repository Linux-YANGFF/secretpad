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

package org.secretflow.secretpad.service.fi.recovery;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.fi.kuscia.KusciaJobManager;
import org.secretflow.secretpad.service.fi.orchestrator.FiJobOrchestrator;
import org.secretflow.secretpad.service.fi.serving.ServingLifecycleService;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Job Recovery Manager
 * Handles automatic recovery of stuck or interrupted FI jobs
 * 
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobRecoveryManager {
    
    private final FiProjectJobRepository fiProjectJobRepository;
    private final FiJobOrchestrator orchestrator;
    private final FiJobStateMachine stateMachine;
    private final ServingLifecycleService servingLifecycleService;
    private final KusciaJobManager kusciaJobManager;
    
    @Value("${secretpad.recovery.enabled:true}")
    private boolean recoveryEnabled;
    
    @Value("${secretpad.recovery.running-timeout-minutes:30}")
    private int runningTimeoutMinutes;
    
    @Value("${secretpad.recovery.serving-creating-timeout-minutes:30}")
    private int servingCreatingTimeoutMinutes;
    
    @Value("${secretpad.recovery.predicting-timeout-minutes:120}")
    private int predictingTimeoutMinutes;
    
    @Value("${secretpad.recovery.general-timeout-minutes:60}")
    private int generalTimeoutMinutes;
    
    @Value("${secretpad.data.dir-path:/app/data/}")
    private String dataDir;
    
    /**
     * Scan and recover all stuck jobs
     * This is the main entry point for the recovery process
     */
    public void scanAndRecoverStuckJobs() {
        if (!recoveryEnabled) {
            log.debug("Job recovery is disabled");
            return;
        }
        
        log.info("Starting job recovery scan");
        
        List<FiProjectJobDO> stuckJobs = findStuckJobs();
        
        if (stuckJobs.isEmpty()) {
            log.debug("No stuck jobs found");
            return;
        }
        
        log.info("Found {} stuck jobs to recover", stuckJobs.size());
        
        int successCount = 0;
        int failCount = 0;
        
        for (FiProjectJobDO job : stuckJobs) {
            try {
                boolean recovered = recoverJob(job.getJobId());
                if (recovered) {
                    successCount++;
                    log.info("Successfully recovered job: {}", job.getJobId());
                } else {
                    failCount++;
                    log.warn("Failed to recover job: {}", job.getJobId());
                }
            } catch (Exception e) {
                failCount++;
                log.error("Error recovering job: {}, error: {}", job.getJobId(), e.getMessage(), e);
            }
        }
        
        log.info("Job recovery scan completed: {} success, {} failed", successCount, failCount);
    }
    
    /**
     * Recover a single job
     * 
     * @param jobId job ID to recover
     * @return true if recovery was successful, false otherwise
     */
    public boolean recoverJob(String jobId) {
        log.info("Attempting to recover job: {}", jobId);
        
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (jobOpt.isEmpty()) {
            log.warn("Job not found for recovery: {}", jobId);
            return false;
        }
        
        FiProjectJobDO job = jobOpt.get();
        
        // Check if job is actually stuck
        if (!isJobStuck(job)) {
            log.info("Job is not stuck, skipping recovery: {}", jobId);
            return false;
        }
        
        // Determine current stage from job status
        FiJobStateMachine.ExecutionStage currentStage = determineRecoveryStage(job);
        if (currentStage == null) {
            log.warn("Cannot determine recovery stage for job: {}, status: {}", 
                jobId, job.getStatus());
            return false;
        }
        
        // Recover from the determined stage
        return recoverFromStage(jobId, currentStage);
    }
    
    /**
     * Check if a job is stuck
     * 
     * @param job the job to check
     * @return true if job is stuck, false otherwise
     */
    public boolean isJobStuck(FiProjectJobDO job) {
        // Job is not stuck if it's in a terminal state
        if (isTerminalState(job.getStatus())) {
            return false;
        }
        
        LocalDateTime lastModified = job.getGmtModified();
        if (lastModified == null) {
            lastModified = job.getGmtCreate();
        }
        
        Duration timeSinceLastUpdate = Duration.between(lastModified, LocalDateTime.now());
        
        // Check timeout based on status
        return switch (job.getStatus()) {
            case "RUNNING" -> timeSinceLastUpdate.toMinutes() > runningTimeoutMinutes;
            case "SERVING_CREATING" -> timeSinceLastUpdate.toMinutes() > servingCreatingTimeoutMinutes;
            case "PREDICTING" -> timeSinceLastUpdate.toMinutes() > predictingTimeoutMinutes;
            case "PSI_COMPLETED", "SERVING_READY" -> 
                timeSinceLastUpdate.toMinutes() > generalTimeoutMinutes;
            default -> false;
        };
    }
    
    /**
     * Recover a job from a specific stage
     * Implements intelligent recovery strategies for each stage
     * 
     * @param jobId job ID
     * @param stage the stage to recover from
     * @return true if recovery was successful, false otherwise
     */
    public boolean recoverFromStage(String jobId, FiJobStateMachine.ExecutionStage stage) {
        log.info("Recovering job from stage: jobId={}, stage={}", jobId, stage);
        
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (jobOpt.isEmpty()) {
            log.warn("Job not found during recovery: {}", jobId);
            return false;
        }
        
        FiProjectJobDO job = jobOpt.get();
        
        try {
            // Apply stage-specific recovery strategy
            boolean canRecover = switch (stage) {
                case PSI -> recoverPsiStage(job);
                case SERVING_CREATION -> recoverServingCreationStage(job);
                case PREDICTION -> recoverPredictionStage(job);
            };
            
            if (!canRecover) {
                log.warn("Pre-recovery check failed for job: {}, stage: {}", jobId, stage);
                return false;
            }
            
            // Use orchestrator to resume execution from the given stage
            orchestrator.orchestrate(jobId, stage);
            
            log.info("Job recovery initiated successfully: jobId={}, stage={}", jobId, stage);
            return true;
            
        } catch (Exception e) {
            log.error("Failed to recover job from stage: jobId={}, stage={}, error={}", 
                jobId, stage, e.getMessage(), e);
            return false;
        }
    }
    
    /**
     * Recover PSI stage
     * Strategy: Check if Kuscia job exists and its status
     * 
     * @param job the job to recover
     * @return true if can proceed with recovery, false otherwise
     */
    private boolean recoverPsiStage(FiProjectJobDO job) {
        String jobId = job.getJobId();
        
        try {
            // Check if Kuscia job exists
            String kusciaStatus = kusciaJobManager.queryJobStatus(jobId);
            
            if (kusciaStatus == null) {
                log.info("Kuscia job not found, will create new job: {}", jobId);
                return true;
            }
            
            log.info("Kuscia job exists with status: {}, jobId: {}", kusciaStatus, jobId);
            
            // If job succeeded, update local status and move to next stage
            if ("Succeeded".equals(kusciaStatus)) {
                log.info("Kuscia job already succeeded, updating local status: {}", jobId);
                job.setStatus("PSI_COMPLETED");
                job.setGmtModified(LocalDateTime.now());
                fiProjectJobRepository.save(job);
                return true;
            }
            
            // If job is running, let it continue
            if ("Running".equals(kusciaStatus)) {
                log.info("Kuscia job is still running, monitoring: {}", jobId);
                return false; // Don't restart running job
            }
            
            // If job failed, will restart
            log.info("Kuscia job failed or stuck, will restart: {}", jobId);
            return true;
            
        } catch (Exception e) {
            log.error("Error checking Kuscia job status: {}, error: {}", jobId, e.getMessage());
            return true; // Proceed with recovery attempt
        }
    }
    
    /**
     * Recover serving creation stage
     * Strategy: Check if serving exists and is ready
     * 
     * @param job the job to recover
     * @return true if can proceed with recovery, false otherwise
     */
    private boolean recoverServingCreationStage(FiProjectJobDO job) {
        String servingId = job.getJobId();
        
        try {
            // Check if serving exists and its status
            ServingStatusVO status = servingLifecycleService.queryServingStatus(servingId);
            
            if (status == null) {
                log.info("Serving not found, will create new serving: {}", servingId);
                return true;
            }
            
            log.info("Serving exists with available status: {}, servingId: {}", 
                status.isAvailable(), servingId);
            
            // If serving is ready, update local status and move to next stage
            if (status.isAvailable()) {
                log.info("Serving already ready, updating local status: {}", servingId);
                job.setStatus("SERVING_READY");
                job.setGmtModified(LocalDateTime.now());
                fiProjectJobRepository.save(job);
                return true;
            }
            
            // If serving is starting, wait for it
            if ("Starting".equals(status.getState())) {
                log.info("Serving is starting, will wait: {}", servingId);
                return true;
            }
            
            // If serving failed, recreate
            log.info("Serving failed or stuck, will recreate: {}", servingId);
            return true;
            
        } catch (Exception e) {
            log.error("Error checking serving status: {}, error: {}", servingId, e.getMessage());
            return true; // Proceed with recovery attempt
        }
    }
    
    /**
     * Recover prediction stage
     * Strategy: Check if output file exists and is valid
     * 
     * @param job the job to recover
     * @return true if can proceed with recovery, false otherwise
     */
    private boolean recoverPredictionStage(FiProjectJobDO job) {
        String jobId = job.getJobId();
        String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        
        try {
            // Check if output file already exists
            String outputFileName = "fi_result_" + jobId + ".csv";
            String outputFilePath = dataDir + "/" + initiatorNodeId + "/" + outputFileName;
            
            File outputFile = new File(outputFilePath);
            
            if (outputFile.exists() && outputFile.length() > 0) {
                log.info("Prediction output file already exists, marking job as completed: {}", jobId);
                job.setStatus("SUCCEED");
                job.setGmtModified(LocalDateTime.now());
                job.setFinishedTime(LocalDateTime.now());
                fiProjectJobRepository.save(job);
                return false; // Job already completed
            }
            
            log.info("Prediction output file not found, will retry prediction: {}", jobId);
            return true;
            
        } catch (Exception e) {
            log.error("Error checking prediction output: {}, error: {}", jobId, e.getMessage());
            return true; // Proceed with recovery attempt
        }
    }
    
    /**
     * Find all stuck jobs in the database
     * 
     * @return list of stuck jobs
     */
    private List<FiProjectJobDO> findStuckJobs() {
        // Find all non-terminal jobs
        List<FiProjectJobDO> allJobs = fiProjectJobRepository.findAll();
        
        return allJobs.stream()
            .filter(job -> !isTerminalState(job.getStatus()))
            .filter(this::isJobStuck)
            .toList();
    }
    
    /**
     * Determine the recovery stage from job status
     * 
     * @param job the job to analyze
     * @return the stage to recover from, or null if cannot determine
     */
    private FiJobStateMachine.ExecutionStage determineRecoveryStage(FiProjectJobDO job) {
        String status = job.getStatus();
        
        return switch (status) {
            case "RUNNING", "PSI_COMPLETED" -> FiJobStateMachine.ExecutionStage.PSI;
            case "SERVING_CREATING", "SERVING_READY" -> FiJobStateMachine.ExecutionStage.SERVING_CREATION;
            case "PREDICTING" -> FiJobStateMachine.ExecutionStage.PREDICTION;
            default -> null;
        };
    }
    
    /**
     * Check if a status is terminal (job is finished)
     * 
     * @param status job status
     * @return true if terminal, false otherwise
     */
    private boolean isTerminalState(String status) {
        return "SUCCEED".equals(status) || 
               "FAILED".equals(status) || 
               "STOPPED".equals(status) ||
               "CANCELED".equals(status);
    }
    
    /**
     * Get recovery statistics (for monitoring)
     * 
     * @return recovery statistics
     */
    public RecoveryStats getRecoveryStats() {
        List<FiProjectJobDO> allJobs = fiProjectJobRepository.findAll();
        
        long totalJobs = allJobs.size();
        long stuckJobs = allJobs.stream()
            .filter(job -> !isTerminalState(job.getStatus()))
            .filter(this::isJobStuck)
            .count();
        
        long runningJobs = allJobs.stream()
            .filter(job -> !isTerminalState(job.getStatus()))
            .count();
        
        return new RecoveryStats(totalJobs, runningJobs, stuckJobs);
    }
    
    /**
     * Recovery statistics data class
     */
    public record RecoveryStats(
        long totalJobs,
        long runningJobs,
        long stuckJobs
    ) {}
}

