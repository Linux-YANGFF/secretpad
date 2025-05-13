package org.secretflow.secretpad.service.listener;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.job.JobChain;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;


import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Qualifier;

import lombok.extern.slf4j.Slf4j;

/**
 * 联合预测任务事件监听器 - 监听FI_PSI_COMPLETED状态并启动预测任务
 * 
 * @author yangfangfan
 * @date 2025/04/21
 */
@Slf4j
@Component
public class FiPredictionJobListener {
    
    @Autowired
    @Qualifier("fiJobChain") 
    private JobChain jobChain;
    
    @Autowired
    private EnvService envService;
    
    @Autowired
    private FiJobConfigRepository fiJobConfigRepository;
    
    /**
     * 监听联合预测任务状态变更事件
     * 当状态变为FI_PSI_COMPLETED时，自动执行预测任务
     */
    @EventListener
    public void onJobStatusChange(FiProjectJobDO.StatusChangeEvent event) {
        String jobId = event.getJobId();
        String fromStatus = event.getFromStatus();
        String toStatus = event.getToStatus();
        String errMsg = event.getErrMsg();
        
        log.debug("接收到联合预测任务状态变更事件: jobId={}, fromStatus={}, toStatus={}", 
                jobId, fromStatus, toStatus);
        FiJobConfigDO jobConfig = fiJobConfigRepository.findByJobId(jobId)
                .orElseThrow(() -> new RuntimeException("联合预测任务配置不存在: " + jobId));
        // 只处理进入FI_PSI_COMPLETED状态的任务, 并且当前节点是发起方节点
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(toStatus) 
            && envService.isCurrentNodeEnvironment(jobConfig.getInitiatorNodeId())) {
            log.info("联合预测任务PSI阶段已完成，开始执行预测模型推理阶段: jobId={}", jobId);
            
            try {
                // 使用责任链执行预测任务
                jobChain.proceed(jobId, DatatableConstants.FI_PROJECT_ID);
            } catch (Exception e) {
                log.error("自动执行联合预测模型推理阶段失败: jobId={}", jobId, e);
            }
        }
    }
} 