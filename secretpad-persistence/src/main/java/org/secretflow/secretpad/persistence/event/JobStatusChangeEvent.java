package org.secretflow.secretpad.persistence.event;

/**
 * 通用任务状态变更事件接口
 */
public interface JobStatusChangeEvent {
    /**
     * 获取任务ID
     */
    String getJobId();
    
    /**
     * 获取项目ID
     */
    String getProjectId();
    
    /**
     * 获取任务名称
     */
    String getJobName();
    
    /**
     * 获取任务类型
     */
    String getJobType();
    
    /**
     * 获取原状态
     */
    String getFromStatus();
    
    /**
     * 获取新状态
     */
    String getToStatus();
    
    /**
     * 获取错误信息
     */
    String getErrMsg();
    
    /**
     * 获取其他任务相关信息
     */
    Object getSource();
}
