package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.AbstractProjectJobDO;
import org.secretflow.secretpad.service.model.common.JobLogsVO;
import org.secretflow.secretpad.service.model.common.JobStatusVO;

/**
 * 抽象任务服务接口
 * 定义通用任务管理的基本方法
 */
public interface AbstractJobService {
    
    /**
     * 执行任务操作
     * 
     * @param jobId 任务ID
     * @param operation 操作类型（如approve，reject等）
     * @return 执行结果
     */
    boolean executeOperation(String jobId, String operation);
    
    /**
     * 获取任务状态
     * 
     * @param jobId 任务ID
     * @return 任务状态信息
     */
    JobStatusVO getJobStatus(String jobId);
    
    /**
     * 获取任务日志
     * 
     * @param jobId 任务ID
     * @return 任务日志信息
     */
    JobLogsVO getJobLogs(String jobId);
    
    /**
     * 同步任务日志
     * 
     * @param jobId 任务ID
     * @param projectId 项目ID
     */
    void syncJobLogs(String jobId, String projectId);
    
    /**
     * 同步任务状态
     * 
     * @param job 任务对象
     */
    void syncJobStatus(AbstractProjectJobDO job);
    
    /**
     * 同步所有运行中任务的状态
     */
    void syncRunningJobStatus();
} 