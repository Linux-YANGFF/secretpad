package org.secretflow.secretpad.service.serving.chain;

import org.secretflow.secretpad.service.serving.context.ServingContextDTO;
import org.springframework.core.Ordered;

/**
 * 服务处理器抽象基类，构建责任链处理联合预测服务
 *
 * @author yangfangfan
 * @date 2025/04/18
 */
public abstract class AbstractServingHandler implements Ordered {
    protected AbstractServingHandler next = null;

    /**
     * 执行处理逻辑
     * 
     * @param context 服务上下文（如果为null则从ThreadLocal中获取）
     */
    public abstract void doHandler(ServingContextDTO context);
    
    /**
     * 设置下一个处理器
     *
     * @param handler 下一个处理器
     */
    public void next(AbstractServingHandler handler) {
        this.next = handler;
    }

    /**
     * 责任链构建器
     */
    public static class Builder {
        private AbstractServingHandler head;
        private AbstractServingHandler tail;

        /**
         * 添加处理器到责任链
         *
         * @param handler 处理器
         * @return 构建器实例
         */
        public Builder addHandler(AbstractServingHandler handler) {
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
        public AbstractServingHandler build() {
            return this.head;
        }
    }
} 