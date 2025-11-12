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

package org.secretflow.secretpad.service.fi.serving;

import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Serving status monitoring service
 * Handles serving status queries and readiness checks
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServingStatusService {
    
    private final FiServingService fiServingService;
    private final FiProjectJobRepository fiProjectJobRepository;
    
    @Value("${secretpad.serving.ready-timeout-seconds:1800}")
    private int servingReadyTimeoutSeconds;
    
    /**
     * Wait for serving to be ready
     *
     * @param servingId serving ID
     * @return true if ready within timeout, false otherwise
     */
    public boolean waitForServingReady(String servingId) {
        return waitForServingReady(servingId, Duration.ofSeconds(servingReadyTimeoutSeconds));
    }
    
    /**
     * Wait for serving to be ready with custom timeout
     *
     * @param servingId serving ID
     * @param timeout timeout duration
     * @return true if ready within timeout, false otherwise
     */
    public boolean waitForServingReady(String servingId, Duration timeout) {
        long startTime = System.currentTimeMillis();
        long timeoutMillis = timeout.toMillis();
        String lastState = null;

        while (System.currentTimeMillis() - startTime < timeoutMillis) {
            long elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
            
            // CRITICAL: Check if job has been stopped/terminated during waiting
            if (isJobTerminated(servingId)) {
                log.info("Job terminated during serving wait, abort waiting: servingId={}, elapsed: {}s", 
                        servingId, elapsedSeconds);
                return false;
            }
            
            try {
                ServingStatusVO status = fiServingService.queryServingStatus(servingId);
                String currentState = status != null ? status.getState() : null;
                
                if (!java.util.Objects.equals(lastState, currentState)) {
                    log.info("Serving status changed: servingId={}, state: {} -> {}, elapsed: {}s", 
                            servingId, lastState, currentState, elapsedSeconds);
                    lastState = currentState;
                }
                
                if (status != null && status.isAvailable()) {
                    log.info("Serving ready: servingId={}, elapsed: {}s", servingId, elapsedSeconds);
                    return true;
                }
                
                if ("Failed".equals(currentState)) {
                    log.warn("Serving startup failed: servingId={}, elapsed: {}s", 
                            servingId, elapsedSeconds);
                    return false;
                }
                
                Thread.sleep(3000);
                
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Serving status check interrupted: servingId={}, elapsed: {}s, error: {}", 
                        servingId, elapsedSeconds, e.getMessage());
                return false;
            } catch (Exception e) {
                // CRITICAL: Check if serving not found AND job is terminated (user stopped)
                boolean isServingNotFound = e.getMessage() != null && 
                        (e.getMessage().contains("not found") || e.getMessage().contains("11601"));
                
                if (isServingNotFound && isJobTerminated(servingId)) {
                    log.info("Serving deleted and job terminated, abort waiting: servingId={}, elapsed: {}s", 
                            servingId, elapsedSeconds);
                    return false;
                }
                
                log.warn("Serving status query failed: servingId={}, elapsed: {}s, error: {}", 
                        servingId, elapsedSeconds, e.getMessage());
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    log.warn("Serving status check interrupted: servingId={}, elapsed: {}s, error: {}", 
                            servingId, elapsedSeconds, ie.getMessage());
                    return false;
                }
            }
        }
        
        long totalElapsedSeconds = (System.currentTimeMillis() - startTime) / 1000;
        String errorMsg = String.format("Serving startup timeout: servingId=%s, timeout=%ds, elapsed=%ds", 
                servingId, servingReadyTimeoutSeconds, totalElapsedSeconds);
        log.error(errorMsg);
        return false;
    }
    
    /**
     * Check if job has been terminated (stopped, failed, canceled)
     * CRITICAL: Used to abort serving wait when user stops the job
     * 
     * @param jobId job ID (same as serving ID)
     * @return true if job is in terminal state, false otherwise
     */
    private boolean isJobTerminated(String jobId) {
        try {
            return fiProjectJobRepository.findByJobId(jobId)
                    .map(org.secretflow.secretpad.persistence.entity.FiProjectJobDO::isTerminalState)
                    .orElse(false);
        } catch (Exception e) {
            log.debug("Failed to check job terminal state: jobId={}, error={}", jobId, e.getMessage());
            return false;
        }
    }
    
    /**
     * Check if serving is ready
     *
     * @param servingId serving ID
     * @return true if ready, false otherwise
     */
    public boolean isServingReady(String servingId) {
        try {
            ServingStatusVO status = fiServingService.queryServingStatus(servingId);
            return status != null && status.isAvailable();
        } catch (Exception e) {
            log.debug("Failed to check serving status: servingId={}, error={}", servingId, e.getMessage());
            return false;
        }
    }
}



