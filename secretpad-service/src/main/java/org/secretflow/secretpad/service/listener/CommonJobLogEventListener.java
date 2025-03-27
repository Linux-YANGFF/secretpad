package org.secretflow.secretpad.service.listener;

import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.service.CommonJobLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 通用任务状态变更事件监听器
 */
@Slf4j
@Component
public class CommonJobLogEventListener {
    
    @Autowired
    private CommonJobLogService commonJobLogService;
    
    @EventListener
    public void onJobStatusChange(JobStatusChangeEvent event) {
        log.debug("收到任务状态变更事件: type={}, jobId={}, fromStatus={}, toStatus={}", 
                event.getJobType(), event.getJobId(), event.getFromStatus(), event.getToStatus());
        
        commonJobLogService.processStatusChangeEvent(event);
    }
}
