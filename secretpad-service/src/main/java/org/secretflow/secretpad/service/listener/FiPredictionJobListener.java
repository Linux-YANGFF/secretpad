package org.secretflow.secretpad.service.listener;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.fi.FiJobExecutor;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * FI job event listener
 *
 * @author yangfangfan
 * @date 2025/01/03
 */
@Slf4j
@Component
public class FiPredictionJobListener {
    
    @Autowired
    private FiJobExecutor fiJobExecutor;
    
    @Autowired
    private EnvService envService;
    
    @Autowired
    private FiJobConfigRepository fiJobConfigRepository;
    
    /**
     * Handle FI job status change event
     */
    @EventListener
    public void onJobStatusChange(FiProjectJobDO.StatusChangeEvent event) {
        String jobId = event.getJobId();
        String toStatus = event.getToStatus();
        
        log.debug("FI job status changed: jobId={}, toStatus={}", jobId, toStatus);
        
        FiJobConfigDO jobConfig = fiJobConfigRepository.findByJobId(jobId)
                .orElseThrow(() -> new RuntimeException("FI job config not found: " + jobId));
        
        // Only process FI_PSI_COMPLETED status and current node is initiator
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(toStatus) 
            && envService.isCurrentNodeEnvironment(jobConfig.getInitiatorNodeId())) {
            log.info("PSI completed, starting prediction stage: jobId={}", jobId);
            
            try {
                fiJobExecutor.execute(jobId, FiJobExecutor.ExecuteStage.PREDICTION);
            } catch (Exception e) {
                log.error("Failed to execute prediction stage: jobId={}", jobId, e);
            }
        }
    }
} 