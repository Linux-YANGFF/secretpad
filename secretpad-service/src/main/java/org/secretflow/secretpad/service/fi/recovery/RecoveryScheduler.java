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

package org.secretflow.secretpad.service.fi.recovery;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Recovery Scheduler
 * Manages scheduled recovery scans for stuck FI jobs
 * 
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = "secretpad.recovery.scheduler.enabled", 
    havingValue = "true", 
    matchIfMissing = true
)
public class RecoveryScheduler {
    
    private final JobRecoveryManager jobRecoveryManager;
    
    @Value("${secretpad.recovery.scheduler.enabled:true}")
    private boolean schedulerEnabled;
    
    @Value("${secretpad.recovery.scheduler.initial-delay-ms:60000}")
    private long initialDelay;
    
    private final AtomicBoolean isRunning = new AtomicBoolean(false);
    private final AtomicInteger scanCount = new AtomicInteger(0);
    private LocalDateTime lastScanTime;
    private LocalDateTime lastSuccessfulScanTime;
    
    /**
     * Scheduled recovery scan
     * Runs every 5 minutes by default
     */
    @Scheduled(fixedDelayString = "${secretpad.recovery.scheduler.scan-interval-ms:300000}")
    public void scheduledRecoveryScan() {
        if (!schedulerEnabled) {
            log.debug("Recovery scheduler is disabled");
            return;
        }
        
        // Prevent concurrent scans
        if (!isRunning.compareAndSet(false, true)) {
            log.warn("Recovery scan already in progress, skipping this run");
            return;
        }
        
        try {
            int currentScanCount = scanCount.incrementAndGet();
            lastScanTime = LocalDateTime.now();
            
            log.debug("Starting scheduled recovery scan #{} at {}", 
                currentScanCount, formatDateTime(lastScanTime));
            
            long startTime = System.currentTimeMillis();
            
            // Execute recovery scan
            jobRecoveryManager.scanAndRecoverStuckJobs();
            
            long duration = System.currentTimeMillis() - startTime;
            lastSuccessfulScanTime = LocalDateTime.now();
            
            log.debug("Completed recovery scan #{} in {}ms at {}", 
                currentScanCount, duration, formatDateTime(lastSuccessfulScanTime));
            
        } catch (Exception e) {
            log.error("Error during scheduled recovery scan: {}", e.getMessage(), e);
        } finally {
            isRunning.set(false);
        }
    }
    
    /**
     * On-demand recovery scan
     * Can be called manually to trigger immediate recovery
     */
    public void triggerImmediateRecoveryScan() {
        log.info("Triggering immediate recovery scan");
        
        if (isRunning.get()) {
            log.warn("Recovery scan already in progress");
            return;
        }
        
        try {
            isRunning.set(true);
            jobRecoveryManager.scanAndRecoverStuckJobs();
            log.info("Immediate recovery scan completed");
        } catch (Exception e) {
            log.error("Error during immediate recovery scan: {}", e.getMessage(), e);
        } finally {
            isRunning.set(false);
        }
    }
    
    /**
     * Get scheduler statistics
     * 
     * @return scheduler stats
     */
    public SchedulerStats getSchedulerStats() {
        return new SchedulerStats(
            schedulerEnabled,
            scanCount.get(),
            isRunning.get(),
            lastScanTime,
            lastSuccessfulScanTime
        );
    }
    
    /**
     * Check if scheduler is healthy
     * A scheduler is considered unhealthy if last successful scan was more than 30 minutes ago
     * 
     * @return true if healthy, false otherwise
     */
    public boolean isHealthy() {
        if (!schedulerEnabled) {
            return true; // Disabled scheduler is considered healthy
        }
        
        if (lastSuccessfulScanTime == null) {
            // If no successful scan yet, check if we've waited long enough
            return lastScanTime == null || 
                   LocalDateTime.now().minusMinutes(30).isBefore(lastScanTime);
        }
        
        // Check if last successful scan was recent
        return LocalDateTime.now().minusMinutes(30).isBefore(lastSuccessfulScanTime);
    }
    
    /**
     * Reset scheduler statistics
     */
    public void resetStats() {
        scanCount.set(0);
        lastScanTime = null;
        lastSuccessfulScanTime = null;
        log.info("Recovery scheduler statistics reset");
    }
    
    /**
     * Format date time for logging
     */
    private String formatDateTime(LocalDateTime dateTime) {
        if (dateTime == null) {
            return "N/A";
        }
        return dateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
    
    /**
     * Scheduler statistics data class
     */
    public record SchedulerStats(
        boolean enabled,
        int totalScans,
        boolean currentlyRunning,
        LocalDateTime lastScanTime,
        LocalDateTime lastSuccessfulScanTime
    ) {}
}



