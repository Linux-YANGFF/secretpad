/*
 * Copyright 2025 Ant Group Co., Ltd.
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

package org.secretflow.secretpad.service.fi.sync;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Synchronization mechanism interface
 * Defines how to wait for resource readiness in different deployment modes
 *
 * @author refactoring team
 * @date 2025/01/08
 */
public interface SyncMechanism {
    
    /**
     * Wait for a resource to be ready
     *
     * @param resourceId resource identifier (e.g., servingId, jobId)
     * @param timeout    maximum wait time
     * @return true if resource is ready within timeout, false otherwise
     */
    boolean waitForReady(String resourceId, Duration timeout);
    
    /**
     * Wait for a resource to be ready with stop signal support
     * 支持协作式停止的等待方法
     *
     * @param resourceId resource identifier (e.g., servingId, jobId)
     * @param timeout    maximum wait time
     * @param stopSignal supplier that returns true if stop is requested
     * @return true if resource is ready, false if timeout or stopped
     */
    default boolean waitForReady(String resourceId, Duration timeout, Supplier<Boolean> stopSignal) {
        // 默认实现：委托给不带停止信号的方法
        return waitForReady(resourceId, timeout);
    }
    
    /**
     * Get the synchronization mechanism type
     *
     * @return mechanism type
     */
    SyncType getType();
    
    /**
     * Synchronization mechanism types
     */
    enum SyncType {
        POLLING,         // Active polling
        EVENT_DRIVEN,    // Event-driven notification
        REMOTE_NOTIFY    // Remote notification (center-edge communication)
    }
}



