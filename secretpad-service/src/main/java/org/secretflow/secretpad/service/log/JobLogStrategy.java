package org.secretflow.secretpad.service.log;

import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;

/**
 * 任务日志处理策略接口
 */
public interface JobLogStrategy {
    /**
     * 获取支持的任务类型
     */
    String getSupportedJobType();
    
    /**
     * 处理任务状态变更事件
     */
    void processStatusChange(JobStatusChangeEvent event);
    
    /**
     * 是否支持处理该事件
     */
    default boolean supports(JobStatusChangeEvent event) {
        return getSupportedJobType().equals(event.getJobType());
    }
}
