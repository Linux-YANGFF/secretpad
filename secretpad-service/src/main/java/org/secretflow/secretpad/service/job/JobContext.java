package org.secretflow.secretpad.service.job;

import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;

import lombok.Data;
import org.secretflow.v1alpha1.kusciaapi.Job;

/**
 * 任务上下文 - 存储任务执行过程中的信息
 *
 * @author yangfangfan
 * @date 2025/03/17
 */
public class JobContext {
    private static final ThreadLocal<Context> CONTEXT = new ThreadLocal<>();

    /**
     * 获取上下文
     */
    private static Context getContext() {
        Context context = CONTEXT.get();
        if (context == null) {
            context = new Context();
            CONTEXT.set(context);
        }
        return context;
    }

    /**
     * 清除上下文
     */
    public static void remove() {
        CONTEXT.remove();
    }

    /**
     * 获取任务DO
     */
    public static PsiProjectJobDO getJobDO() {
        return getContext().getJobDO();
    }

    /**
     * 设置任务DO
     */
    public static void setJobDO(PsiProjectJobDO jobDO) {
        getContext().setJobDO(jobDO);
    }

    /**
     * 获取任务配置
     */
    public static PsiJobConfigDO getJobConfig() {
        return getContext().getJobConfig();
    }

    /**
     * 设置任务配置
     */
    public static void setJobConfig(PsiJobConfigDO config) {
        getContext().setJobConfig(config);
    }

    /**
     * 获取Kuscia请求
     */
    public static Job.CreateJobRequest getKusciaRequest() {
        return getContext().getKusciaRequest();
    }

    /**
     * 设置Kuscia请求
     */
    public static void setKusciaRequest(Job.CreateJobRequest request) {
        getContext().setKusciaRequest(request);
    }
    
    /**
     * 设置任务已完成标志
     */
    public static void setAlreadyCompleted(boolean completed) {
        getContext().setAlreadyCompleted(completed);
    }
    
    /**
     * 获取任务是否已完成
     */
    public static boolean isAlreadyCompleted() {
        return getContext().isAlreadyCompleted();
    }
    
    /**
     * 设置完成信息
     */
    public static void setCompletionMessage(String message) {
        getContext().setCompletionMessage(message);
    }
    
    /**
     * 获取完成信息
     */
    public static String getCompletionMessage() {
        return getContext().getCompletionMessage();
    }

    /**
     * 上下文数据
     */
    @Data
    private static class Context {
        private PsiProjectJobDO jobDO;
        private PsiJobConfigDO jobConfig;
        private Job.CreateJobRequest kusciaRequest;
        private boolean alreadyCompleted = false;
        private String completionMessage;
    }
}