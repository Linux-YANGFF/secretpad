package org.secretflow.secretpad.service.job.chain;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.util.JobTypeResolver;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;

import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;

import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.job.JobContext;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Job validation handler - validates job status and configuration
 * 
 * @author yangfangfan
 * @date 2025/03/18
 */
@Slf4j
@Component
public class JobValidateHandler extends AbstractJobHandler {

    @Resource
    private PsiProjectJobRepository psiProjectJobRepository;


    
    @Resource
    private FiProjectJobRepository fiProjectJobRepository;



    @Resource
    private ProjectJobLogService projectJobLogService;

    @Resource
    private ApplicationEventPublisher eventPublisher;

    @Resource
    private JobTypeResolver jobTypeResolver;

    /**
     * Job validation strategy interface
     */
    private interface JobValidationStrategy {
        String getOriginalStatus(JobTypeResolver.JobInfo jobInfo);
        void validateJob(String jobId);
        void handleValidationFailure(JobTypeResolver.JobInfo jobInfo, String fromStatus, String errorMsg);
    }
    
    /**
     * PSI job validation strategy
     */
    private final JobValidationStrategy psiValidationStrategy = new JobValidationStrategy() {
        @Override
        public String getOriginalStatus(JobTypeResolver.JobInfo jobInfo) {
            return jobInfo.getPsiJob().getStatus();
        }
        
        @Override
        public void validateJob(String jobId) {
            validatePsiJob(jobId);
        }
        
        @Override
        public void handleValidationFailure(JobTypeResolver.JobInfo jobInfo, String fromStatus, String errorMsg) {
            PsiProjectJobDO psiJob = jobInfo.getPsiJob();
            
            // Update status to failed
            psiJob.setStatus(CommonJobStatusEnum.FAILED.name());
            psiJob.setErrMsg(errorMsg);
            psiJob.setGmtModified(LocalDateTime.now());
            
            // Publish status change event
            final PsiProjectJobDO.StatusChangeEvent psiEvent = 
                new PsiProjectJobDO.StatusChangeEvent(psiJob, fromStatus, CommonJobStatusEnum.FAILED.name(), errorMsg);
            eventPublisher.publishEvent(psiEvent);
            
            // Save updated job
            psiProjectJobRepository.save(psiJob);
            
            log.info("PSI job validation failed, status updated: jobId={}", psiJob.getUpk().getJobId());
        }
    };
    
    /**
     * FI job validation strategy
     */
    private final JobValidationStrategy fiValidationStrategy = new JobValidationStrategy() {
        @Override
        public String getOriginalStatus(JobTypeResolver.JobInfo jobInfo) {
            return jobInfo.getFiJob().getStatus();
        }
        
        @Override
        public void validateJob(String jobId) {
            validateFiJob(jobId);
        }
        
        @Override
        public void handleValidationFailure(JobTypeResolver.JobInfo jobInfo, String fromStatus, String errorMsg) {
            FiProjectJobDO fiJob = jobInfo.getFiJob();
            
            // Update status to failed
            fiJob.setStatus(CommonJobStatusEnum.FAILED.name());
            fiJob.setErrMsg(errorMsg);
            fiJob.setGmtModified(LocalDateTime.now());
            
            // Publish status change event
            final FiProjectJobDO.StatusChangeEvent fiEvent = 
                new FiProjectJobDO.StatusChangeEvent(fiJob, fromStatus, CommonJobStatusEnum.FAILED.name(), errorMsg);
            eventPublisher.publishEvent(fiEvent);
            
            // Save updated job
            fiProjectJobRepository.save(fiJob);
            
            log.info("FI job validation failed, status updated: jobId={}", fiJob.getUpk().getJobId());
        }
    };
    
    @Override
    public void doHandler(String jobId) {
        log.info("Start to validate job, jobId: {}", jobId);
        
        JobTypeResolver.JobInfo jobInfo = jobTypeResolver.getJobInfo(jobId);
        JobValidationStrategy strategy = getValidationStrategy(jobInfo.getJobType());
        
        if (strategy == null) {
            log.error("Job not found: jobId={}", jobId);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "Job not found: " + jobId);
        }
        
        String fromStatus = strategy.getOriginalStatus(jobInfo);
        
        try {
            // Execute validation strategy
            strategy.validateJob(jobId);
            
            // Continue processing chain
            if (next != null) {
                next.doHandler(jobId);
            }
        } catch (Exception e) {
            log.error("Job validation failed: {}", e.getMessage(), e);
            
            // Handle validation failure using strategy
            strategy.handleValidationFailure(jobInfo, fromStatus, e.getMessage());
            
            // Re-throw exception to terminate processing chain
            throw e;
        }
    }
    
    /**
     * Get validation strategy based on job type
     * 
     * @param jobType job type
     * @return validation strategy or null if unsupported
     */
    private JobValidationStrategy getValidationStrategy(JobTypeResolver.JobType jobType) {
        switch (jobType) {
            case PSI:
                return psiValidationStrategy;
            case FI:
                return fiValidationStrategy;
            default:
                return null;
        }
    }
    
    /**
     * Validate PSI job status
     * 
     * @param jobId job ID
     */
    private void validatePsiJob(String jobId) {
        // Find job
        Optional<PsiProjectJobDO> jobOptional = psiProjectJobRepository.findByJobId(jobId);
        if (jobOptional.isEmpty()) {
            log.error("PSI job not found: {}", jobId);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "PSI job not found: " + jobId);
        }

        PsiProjectJobDO jobDO = jobOptional.get();
        
        // Check if job is already successfully completed - not treated as error
        if (CommonJobStatusEnum.SUCCEED.name().equals(jobDO.getStatus())) {
            log.info("Job already completed successfully, no need to re-execute: {}", jobId);
            // Set completion flag and message
            JobContext.setJobDO(jobDO);
            JobContext.setAlreadyCompleted(true);
            JobContext.setCompletionMessage("Job already completed successfully, no need to re-execute");
            return;
        }

        // Check job status - allow CREATED and APPROVE status
        // String currentStatus = jobDO.getStatus();
        // if (!CommonJobStatusEnum.CREATED.name().equals(currentStatus) && 
        //     !CommonJobStatusEnum.APPROVE.name().equals(currentStatus)) {
        //     log.error("Invalid job status, cannot start. jobId={}, current status={}", jobId, currentStatus);
        //     throw SecretpadException.of(JobErrorCode.JOB_STATUS_ERROR, 
        //         "Job must be in CREATED or APPROVE status to start, current status: " + currentStatus);
        // }

        // Set job context
        JobContext.setJobDO(jobDO);
        
        log.debug("PSI job validation completed: {}", jobId);
    }
    
    /**
     * Validate FI job status
     * 
     * @param jobId job ID
     */
    private void validateFiJob(String jobId) {
        // Find job
        Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (jobOptional.isEmpty()) {
            log.error("FI job not found: {}", jobId);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "FI job not found: " + jobId);
        }

        FiProjectJobDO jobDO = jobOptional.get();
        
        // Check if job is already successfully completed - not treated as error
        if (CommonJobStatusEnum.SUCCEED.name().equals(jobDO.getStatus())) {
            log.info("Job already completed successfully, no need to re-execute: {}", jobId);
            return;
        }

        // Check job status
        String currentStatus = jobDO.getStatus();
        
        // FI job can be started from CREATED, APPROVE or FI_PSI_COMPLETED status
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(currentStatus)) {
            log.info("FI job PSI phase completed, ready for prediction phase: {}", jobId);
        } else if (CommonJobStatusEnum.APPROVE.name().equals(currentStatus)) {
            log.info("FI job approved, ready to start: {}", jobId);
        } else if (CommonJobStatusEnum.CREATED.name().equals(currentStatus)) {
            log.info("FI job created, ready to start: {}", jobId);
        } else {
            log.error("Invalid job status, cannot start. jobId={}, current status={}", jobId, currentStatus);
            throw SecretpadException.of(JobErrorCode.JOB_STATUS_ERROR, 
                "Invalid job status, current status: " + currentStatus + ", must be in CREATED, APPROVE or PSI completed status");
        }
        
        log.debug("FI job validation completed: {}", jobId);
    }

    @Override
    public int getOrder() {
        return 1;
    }
}