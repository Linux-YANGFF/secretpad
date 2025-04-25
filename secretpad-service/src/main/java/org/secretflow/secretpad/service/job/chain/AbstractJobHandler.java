package org.secretflow.secretpad.service.job.chain;

import org.springframework.core.Ordered;
import org.secretflow.secretpad.service.constant.DatatableConstants;

/**
 * 任务处理器抽象基类，构建责任链处理任务
 *
 * @author yangfangfan
 * @date 2025/03/17
 */
public abstract class AbstractJobHandler implements Ordered {
    protected AbstractJobHandler next = null;

    /**
     * 执行处理逻辑
     *
     * @param jobId 任务ID
     * @param projectId 项目ID, 用于区分不同类型的任务
     */
    public abstract void doHandler(String jobId, String projectId);
    
    /**
     * 兼容旧版本，默认调用新方法
     * 
     * @param jobId 任务ID
     */
    public void doHandler(String jobId) {
        // 默认使用PSI项目ID
        doHandler(jobId, DatatableConstants.PSI_PROJECT_ID);
    }

    /**
     * 设置下一个处理器
     *
     * @param handler 下一个处理器
     */
    public void next(AbstractJobHandler handler) {
        this.next = handler;
    }

    /**
     * 责任链构建器
     */
    public static class Builder {
        private AbstractJobHandler head;
        private AbstractJobHandler tail;

        /**
         * 添加处理器到责任链
         *
         * @param handler 处理器
         * @return 构建器实例
         */
        public Builder addHandler(AbstractJobHandler handler) {
            if (this.head == null) {
                this.head = handler;
            } else {
                this.tail.next(handler);
            }
            this.tail = handler;
            return this;
        }

        /**
         * 构建完整责任链
         *
         * @return 责任链头部处理器
         */
        public AbstractJobHandler build() {
            return this.head;
        }
    }
}