package org.secretflow.secretpad.service.event;

import org.secretflow.secretpad.persistence.entity.AbstractProjectJobDO;
import org.springframework.context.ApplicationEvent;

/**
 * 通用任务状态变更事件
 */
public class JobStatusChangeEvent<T extends AbstractProjectJobDO> extends ApplicationEvent {
    
    /**
     * 构造函数
     * @param job 状态发生变化的任务
     */
    public JobStatusChangeEvent(T job) {
        super(job);
    }
    
    /**
     * 获取任务对象
     */
    @SuppressWarnings("unchecked")
    public T getJob() {
        return (T) getSource();
    }
}