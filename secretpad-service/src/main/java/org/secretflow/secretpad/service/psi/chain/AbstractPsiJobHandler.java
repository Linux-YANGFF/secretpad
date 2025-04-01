/*
 * Copyright 2023 Ant Group Co., Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.secretflow.secretpad.service.psi.chain;

import org.springframework.core.Ordered;

/**
 * PSI任务处理器抽象基类，构建责任链处理PSI任务
 */
public abstract class AbstractPsiJobHandler implements Ordered {
    protected AbstractPsiJobHandler next = null;

    /**
     * 执行处理逻辑
     *
     * @param jobId PSI任务ID
     */
    public abstract void doHandler(String jobId);

    /**
     * 设置下一个处理器
     *
     * @param handler 下一个处理器
     */
    public void next(AbstractPsiJobHandler handler) {
        this.next = handler;
    }

    /**
     * 责任链构建器
     */
    public static class Builder {
        private AbstractPsiJobHandler head;
        private AbstractPsiJobHandler tail;

        /**
         * 添加处理器到责任链
         *
         * @param handler 处理器
         * @return 构建器实例
         */
        public Builder addHandler(AbstractPsiJobHandler handler) {
            if (this.head == null) {
                this.head = handler;
            } else {
                this.tail.next = handler;
            }
            this.tail = handler;
            return this;
        }

        /**
         * 构建完整责任链
         *
         * @return 责任链头部处理器
         */
        public AbstractPsiJobHandler build() {
            return this.head;
        }
    }
}