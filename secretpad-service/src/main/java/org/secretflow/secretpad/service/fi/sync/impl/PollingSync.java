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

package org.secretflow.secretpad.service.fi.sync.impl;

import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.fi.sync.SyncMechanism;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Polling-based synchronization mechanism
 * Actively polls for resource readiness at regular intervals
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PollingSync implements SyncMechanism {
    
    private final FiServingService fiServingService;
    
    @Value("${secretpad.serving.poll-interval-seconds:3}")
    private int pollIntervalSeconds;
    
    @Override
    public boolean waitForReady(String resourceId, Duration timeout) {
        log.info("Starting polling sync for resource: {}, timeout: {}", resourceId, timeout);
        
        long startTime = System.currentTimeMillis();
        long timeoutMillis = timeout.toMillis();
        
        while (System.currentTimeMillis() - startTime < timeoutMillis) {
            try {
                // Check if resource (serving) is ready
                if (isResourceReady(resourceId)) {
                    long elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
                    log.info("Resource ready: {}, elapsed: {}s", resourceId, elapsedSeconds);
                    return true;
                }
                
                // Wait before next poll
                Thread.sleep(pollIntervalSeconds * 1000L);
                
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.debug("Polling interrupted for resource: {}", resourceId);
                return false;
            } catch (Exception e) {
                log.debug("Error checking resource readiness: {}, error: {}", 
                    resourceId, e.getMessage());
                // Continue polling despite errors
            }
        }
        
        log.debug("Polling timeout for resource: {}, timeout: {}", resourceId, timeout);
        return false;
    }
    
    @Override
    public SyncType getType() {
        return SyncType.POLLING;
    }
    
    /**
     * Check if resource is ready
     *
     * @param resourceId resource identifier
     * @return true if ready, false otherwise
     */
    private boolean isResourceReady(String resourceId) {
        try {
            var status = fiServingService.queryServingStatus(resourceId);
            return status != null && status.isAvailable();
        } catch (Exception e) {
            log.debug("Failed to query resource status: {}", resourceId, e);
            return false;
        }
    }
}



