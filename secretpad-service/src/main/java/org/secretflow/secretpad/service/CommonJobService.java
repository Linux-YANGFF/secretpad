package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.AbstractProjectJobDO;
import org.secretflow.secretpad.service.model.common.JobConfig;
import org.secretflow.secretpad.service.model.common.JobLogsVO;
import org.secretflow.secretpad.service.model.common.JobStatusVO;

import java.util.List;

/**
 * 通用任务管理服务接口
 */
public interface CommonJobService<T extends AbstractProjectJobDO, C extends JobConfig> {
    
    /**
     * 创建任务
     * @param request 创建请求
     * @return 任务ID
     */
    String createJob(C request);
    
    /**
     * 获取任务状态
     * @param jobId 任务ID
     * @return 任务状态视图对象
     */
    JobStatusVO getJobStatus(String jobId);
    
    /**
     * 获取任务日志
     * @param jobId 任务ID
     * @return 任务日志视图对象
     */
    JobLogsVO getJobLogs(String jobId);
    
    /**
     * 列出项目下的所有任务
     * @param projectId 项目ID
     * @return 任务状态视图对象列表
     */
    List<JobStatusVO> listJobs(String projectId);
    
    /**
     * 执行任务操作（批准、拒绝、暂停等）
     * @param jobId 任务ID
     * @param operation 操作类型
     * @return 操作结果
     */
    boolean executeOperation(String jobId, String operation);
}