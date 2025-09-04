package org.secretflow.secretpad.service.job.chain;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.job.JobContext;
import org.secretflow.secretpad.service.job.convert.PsiKusciaJobConverter;
import org.secretflow.secretpad.manager.integration.job.AbstractJobManager;
import org.secretflow.secretpad.service.fi.manager.FiPsiTemplateManager;
import org.secretflow.secretpad.service.job.convert.FiKusciaJobConverter;
import org.secretflow.secretpad.persistence.util.JobTypeResolver;
import org.secretflow.secretpad.service.EnvService;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.ApplicationEventPublisher;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Job submission handler - submits jobs to Kuscia for execution
 * 
 * @author yangfangfan
 * @date 2025/03/18
 */
@Slf4j
@Component
public class JobSubmitHandler extends AbstractJobHandler {

    @Resource
    private PsiKusciaJobConverter psiKusciaJobConverter;
    
    @Resource
    private FiKusciaJobConverter fiKusciaJobConverter;

    @Resource
    private AbstractJobManager jobManager;

    @Resource
    private PsiProjectJobRepository psiProjectJobRepository;
    
    @Resource
    private FiProjectJobRepository fiProjectJobRepository;
    

    


    @Resource
    private ProjectJobLogService projectJobLogService;

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private EnvService envService;

    @Resource
    private FiPsiTemplateManager fiPsiTemplateManager;

    @Resource
    private ApplicationEventPublisher eventPublisher;

    @Resource
    private JobTypeResolver jobTypeResolver;

    @Override
    public void doHandler(String jobId) {
        log.info("Start to submit job: {}", jobId);

        // If job is already completed, skip processing
        if (JobContext.isAlreadyCompleted()) {
            log.info("Job already completed, skip submission: {}", jobId);
            
            // Continue processing chain
            if (next != null) {
                next.doHandler(jobId);
            }
            return;
        }

        try {
            JobTypeResolver.JobInfo jobInfo = jobTypeResolver.getJobInfo(jobId);
            
            switch (jobInfo.getJobType()) {
                case PSI:
                    handlePsiJob(jobId);
                    break;
                case FI:
                    handleFiJob(jobId);
                    break;
                case UNKNOWN:
                    log.error("Job not found: jobId={}", jobId);
                    throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, "Job not found: " + jobId);
            }
            
            // Continue processing chain
            if (next != null) {
                next.doHandler(jobId);
            }
        } catch (Exception e) {
            log.error("Job submission failed: {}", e.getMessage(), e);
            updateJobStatusAndPublishEvent(jobId, e);
            throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, e.getMessage());
        }
    }
    
    /**
     * Handle PSI job submission
     * 
     * @param jobId job ID
     */
    private void handlePsiJob(String jobId) {
        // Get data from context
        PsiProjectJobDO jobDO = JobContext.getJobDO();
        String initiatorNodeId = jobDO.getInitiatorNodeId();
        String currentNodeId = envService.getPlatformNodeId();

        log.info("Processing PSI job submission: jobId={}, initiator={}, currentNode={}, platformType={}", 
                jobId, initiatorNodeId, currentNodeId, envService.getPlatformType());

        // 根据部署模式判断是否需要提交任务
        if (!shouldSubmitJob(initiatorNodeId, currentNodeId)) {
            log.info("Skip job submission based on deployment mode: jobId={}, initiator={}, currentNode={}, platformType={}", 
                    jobId, initiatorNodeId, currentNodeId, envService.getPlatformType());
            return;
        }

        // Build Kuscia request
        var request = psiKusciaJobConverter.convert(jobId, jobDO);
        JobContext.setKusciaRequest(request);

        // Submit job to Kuscia
        jobManager.createJob(request);

        // Publish job status change event
        final PsiProjectJobDO.StatusChangeEvent event = 
        new PsiProjectJobDO.StatusChangeEvent(jobDO, jobDO.getStatus(), CommonJobStatusEnum.RUNNING.name(), "");
        eventPublisher.publishEvent(event);

        // Update job status
        jobDO.setStatus(CommonJobStatusEnum.RUNNING.name());
        jobDO.setStartTime(LocalDateTime.now());
        jobDO.setGmtModified(LocalDateTime.now());
        psiProjectJobRepository.save(jobDO);

        log.info("PSI job submitted successfully: {}", jobId);
    }
    
    /**
     * Handle FI job submission
     * 
     * @param jobId job ID
     */
    private void handleFiJob(String jobId) {
        // Find job and configuration
        Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (jobOptional.isEmpty()) {
            log.error("FI job not found: {}", jobId);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "FI job not found: " + jobId);
        }
        FiProjectJobDO job = jobOptional.get();



        // If job is already in prediction phase, skip job submission
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(job.getStatus())) {
            log.info("FI job already in prediction phase, skip submission: {}", jobId);
            // Continue to next handler in chain
            if (next != null) {
                next.doHandler(jobId);
            }
            return;
        }
        
        // Check if current node should submit job based on deployment mode
        String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        String currentNodeId = envService.getPlatformNodeId();
        
        log.info("Processing FI job submission: jobId={}, initiator={}, currentNode={}, platformType={}", 
                jobId, initiatorNodeId, currentNodeId, envService.getPlatformType());
        
        // 根据部署模式判断是否需要提交任务
        if (!shouldSubmitJob(initiatorNodeId, currentNodeId)) {
            log.info("Skip job submission based on deployment mode: jobId={}, initiator={}, currentNode={}, platformType={}", 
                    jobId, initiatorNodeId, currentNodeId, envService.getPlatformType());
            return;
        }

        // Build Kuscia request for FI job
        var request = fiKusciaJobConverter.convert(job);
        JobContext.setKusciaRequest(request);

        // Submit job to Kuscia
        jobManager.createJob(request);

        // Publish job status change event
        final FiProjectJobDO.StatusChangeEvent event = 
        new FiProjectJobDO.StatusChangeEvent(job, job.getStatus(), CommonJobStatusEnum.RUNNING.name(), "");
        eventPublisher.publishEvent(event);

        // Update job status
        job.setStatus(CommonJobStatusEnum.RUNNING.name());
        job.setStartTime(LocalDateTime.now());
        job.setGmtModified(LocalDateTime.now());
        fiProjectJobRepository.save(job);

        log.info("FI job submitted successfully: {}", jobId);
    }

    /**
     * 根据部署模式判断是否应该提交任务
     * 
     * @param initiatorNodeId 任务发起方节点ID
     * @param currentNodeId 当前节点ID
     * @return true表示应该提交任务，false表示跳过提交
     */
    private boolean shouldSubmitJob(String initiatorNodeId, String currentNodeId) {
        // P2P部署模式：只有发起方节点才提交任务
        if (envService.isAutonomy()) {
            return java.util.Objects.equals(initiatorNodeId, currentNodeId);
        }
        
        // 中心化部署模式：中心节点负责提交所有任务
        if (envService.isCenter()) {
            return true; // 中心节点提交所有任务
        }
        
        // 边缘部署模式：边缘节点不提交任务，由中心节点统一管理
        if (envService.isEdge()) {
            return false; // 边缘节点不提交任务
        }
        
        // 默认情况：按P2P模式处理
        log.warn("Unknown platform type, fallback to P2P mode: platformType={}", envService.getPlatformType());
        return java.util.Objects.equals(initiatorNodeId, currentNodeId);
    }

    /**
     * Update job status to failed and publish event
     * 
     * @param jobId job ID
     * @param e exception
     */
    private void updateJobStatusAndPublishEvent(String jobId, Exception e) {
        try {
            JobTypeResolver.JobInfo jobInfo = jobTypeResolver.getJobInfo(jobId);
            String errorMsg = e.getMessage();
            
            switch (jobInfo.getJobType()) {
                case PSI:
                    PsiProjectJobDO psiJob = jobInfo.getPsiJob();
                    String psiFromStatus = psiJob.getStatus();
                    
                    // Update status to failed
                    psiJob.setStatus(CommonJobStatusEnum.FAILED.name());
                    psiJob.setErrMsg(errorMsg);
                    psiJob.setGmtModified(LocalDateTime.now());
                    
                    // Publish status change event
                    final PsiProjectJobDO.StatusChangeEvent psiEvent = 
                        new PsiProjectJobDO.StatusChangeEvent(psiJob, psiFromStatus, CommonJobStatusEnum.FAILED.name(), errorMsg);
                    eventPublisher.publishEvent(psiEvent);
                    
                    // Save updated job
                    psiProjectJobRepository.save(psiJob);
                    
                    log.info("PSI job submission failed, status updated: jobId={}", jobId);
                    break;
                    
                case FI:
                    FiProjectJobDO fiJob = jobInfo.getFiJob();
                    String fiFromStatus = fiJob.getStatus();
                    
                    // Update status to failed
                    fiJob.setStatus(CommonJobStatusEnum.FAILED.name());
                    fiJob.setErrMsg(errorMsg);
                    fiJob.setGmtModified(LocalDateTime.now());
                    
                    // Publish status change event
                    final FiProjectJobDO.StatusChangeEvent fiEvent = 
                        new FiProjectJobDO.StatusChangeEvent(fiJob, fiFromStatus, CommonJobStatusEnum.FAILED.name(), errorMsg);
                    eventPublisher.publishEvent(fiEvent);
                    
                    // Save updated job
                    fiProjectJobRepository.save(fiJob);

                    log.info("FI job submission failed, status updated: jobId={}", jobId);
                    break;
                    
                case UNKNOWN:
                    log.warn("Cannot update job status - job not found: {}", jobId);
                    break;
            }
        } catch (Exception ex) {
            log.error("Failed to update job status and publish event: jobId={}", jobId, ex);
        }
    }

    @Override
    public int getOrder() {
        return 2;
    }
}
