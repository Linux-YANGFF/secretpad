package org.secretflow.secretpad.service.job;

import org.secretflow.secretpad.service.job.chain.AbstractJobHandler;

import java.util.List;

/**
 * 任务责任链 - 按顺序执行任务处理器
 *
 * @author yangfangfan
 * @date 2025/03/17
 */
public class JobChain {
    private final AbstractJobHandler handler;

    /**
     * 构建任务责任链
     *
     * @param jobHandlers 所有任务处理器列表
     */
    public JobChain(List<AbstractJobHandler> jobHandlers) {
        AbstractJobHandler.Builder builder = new AbstractJobHandler.Builder();
        jobHandlers.forEach(builder::addHandler);
        handler = builder.build();
    }

    /**
     * 执行任务处理 - 兼容老方法
     *
     * @param jobId 任务ID
     */
    public void proceed(String jobId) {
        handler.doHandler(jobId);
    }
    
    /**
     * 执行任务处理 - 支持区分任务类型
     *
     * @param jobId 任务ID
     * @param projectId 项目ID，用于区分不同类型的任务
     */
    public void proceed(String jobId, String projectId) {
        handler.doHandler(jobId, projectId);
    }
}