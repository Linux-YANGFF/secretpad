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

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.fi.sync.SyncMechanism;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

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
    private final FiProjectJobRepository fiProjectJobRepository;
    
    @Value("${secretpad.serving.poll-interval-seconds:3}")
    private int pollIntervalSeconds;
    
    @Override
    public boolean waitForReady(String resourceId, Duration timeout) {
        return waitForReady(resourceId, timeout, null);
    }
    
    @Override
    public boolean waitForReady(String resourceId, Duration timeout, Supplier<Boolean> stopSignal) {
        log.info("Starting polling sync for resource: {}, timeout: {}", resourceId, timeout);
        
        long startTime = System.currentTimeMillis();
        long timeoutMillis = timeout.toMillis();
        
        while (System.currentTimeMillis() - startTime < timeoutMillis) {
            try {
                // 检查点1: 检查停止信号（context 中的标志）
                if (stopSignal != null && stopSignal.get()) {
                    long elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
                    log.info("Polling stopped by context stop signal: resourceId={}, elapsed: {}s", 
                            resourceId, elapsedSeconds);
                    return false;
                }
                
                // 检查点2: CRITICAL - 检查数据库中的任务状态（防止旧 context 问题）
                // resourceId 通常就是 jobId（serving ID 与 job ID 相同）
                if (isJobInTerminalState(resourceId)) {
                    long elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
                    log.info("Polling stopped - job in terminal state: resourceId={}, elapsed: {}s", 
                            resourceId, elapsedSeconds);
                    return false;
                }
                
                // 检查点3: 检查资源是否就绪
                if (isResourceReady(resourceId)) {
                    long elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
                    log.info("Resource ready: {}, elapsed: {}s", resourceId, elapsedSeconds);
                    return true;
                }
                
                // 等待下一次轮询
                Thread.sleep(pollIntervalSeconds * 1000L);
                
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.info("Polling interrupted for resource: {}", resourceId);
                return false;
            } catch (Exception e) {
                // 区分是停止导致的异常还是正常错误
                if (stopSignal != null && stopSignal.get()) {
                    log.info("Resource check failed due to stop request: resourceId={}", resourceId);
                    return false;
                }
                // 再次检查任务是否已终止
                if (isJobInTerminalState(resourceId)) {
                    log.info("Resource check failed and job in terminal state: resourceId={}", resourceId);
                    return false;
                }
                log.debug("Error checking resource readiness: {}, error: {}", 
                    resourceId, e.getMessage());
                // Continue polling despite errors
            }
        }
        
        log.warn("Polling timeout for resource: {}, timeout: {}", resourceId, timeout);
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
    
    /**
     * 检查任务是否处于终态
     * CRITICAL: 这是防止旧 context 继续执行的关键检查
     * 
     * 即使 context 中的 stopRequested 标志未被设置，
     * 通过检查数据库中的实际状态，也能及时停止轮询
     *
     * @param jobId job ID (resourceId 通常就是 jobId)
     * @return true if job is in terminal state, false otherwise
     */
    private boolean isJobInTerminalState(String jobId) {
        try {
            Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
            if (jobOpt.isEmpty()) {
                return false;
            }
            
            FiProjectJobDO job = jobOpt.get();
            String status = job.getStatus();
            
            // 检查是否为终态
            boolean isTerminal = "STOPPED".equals(status) || 
                                 "FAILED".equals(status) || 
                                 "SUCCEED".equals(status) || 
                                 "CANCELED".equals(status);
            
            if (isTerminal) {
                log.debug("Job in terminal state detected: jobId={}, status={}", jobId, status);
            }
            
            return isTerminal;
        } catch (Exception e) {
            log.debug("Failed to check job terminal state: jobId={}, error={}", 
                    jobId, e.getMessage());
            return false;
        }
    }
}



