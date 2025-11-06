package org.secretflow.secretpad.service.listener;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.fi.FiJobExecutor;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.DisposableBean;

import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.Optional;

/**
 * FI job event listener with enhanced timer management
 *
 * @author yangfangfan
 * @date 2025/01/03
 */
@Slf4j
@Component
public class FiPredictionJobListener implements DisposableBean {
    
    @Autowired
    private FiJobExecutor fiJobExecutor;
    
    @Autowired
    private EnvService envService;
    
    @Autowired
    private FiProjectJobRepository fiProjectJobRepository;
    
    // Enhanced timer management with shared thread pool
    private final ScheduledExecutorService sharedScheduler;
    private final ConcurrentHashMap<String, ServingMonitorTask> activeTasks;
    private final AtomicInteger activeTaskCount;
    private final AtomicLong totalTasksCreated;
    
    // Configuration constants
    private static final int CORE_POOL_SIZE = 2;
    private static final int MONITOR_INTERVAL_SECONDS = 3;
    private static final int MAX_MONITOR_DURATION_MINUTES = 2;
    private static final int SHUTDOWN_TIMEOUT_SECONDS = 10;
    
    public FiPredictionJobListener() {
        this.sharedScheduler = Executors.newScheduledThreadPool(CORE_POOL_SIZE, 
            new ServingMonitorThreadFactory());
        this.activeTasks = new ConcurrentHashMap<>();
        this.activeTaskCount = new AtomicInteger(0);
        this.totalTasksCreated = new AtomicLong(0);
        
        log.info("FiPredictionJobListener initialized with shared thread pool, corePoolSize={}", CORE_POOL_SIZE);
    }
    
    /**
     * Enhanced serving status monitor task with better resource management
     */
    private static class ServingMonitorTask {
        private final String jobId;
        private final ScheduledFuture<?> future;
        private final long startTime;
        private volatile boolean cancelled;
        
        public ServingMonitorTask(String jobId, ScheduledFuture<?> future) {
            this.jobId = jobId;
            this.future = future;
            this.startTime = System.currentTimeMillis();
            this.cancelled = false;
        }
        
        public boolean cancel() {
            if (!cancelled && future != null) {
                cancelled = true;
                return future.cancel(false);
            }
            return false;
        }
        
        public boolean isExpired(long maxDurationMs) {
            return System.currentTimeMillis() - startTime > maxDurationMs;
        }
        
        public boolean isCancelled() {
            return cancelled || (future != null && future.isCancelled());
        }
        
        public String getJobId() {
            return jobId;
        }
        
        public long getRunningTimeMs() {
            return System.currentTimeMillis() - startTime;
        }
    }
    
    /**
     * Custom thread factory for serving monitor tasks
     */
    private static class ServingMonitorThreadFactory implements ThreadFactory {
        private final AtomicInteger threadNumber = new AtomicInteger(1);
        private final String namePrefix = "FiServingMonitor-";
        
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, namePrefix + threadNumber.getAndIncrement());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY);
            return t;
        }
    }
     
    /**
      * Listen to FI job status change events
      * Automatically trigger prediction phase after PSI phase completion
    */
    @EventListener
    public void onJobStatusChange(FiProjectJobDO.StatusChangeEvent event) {
        String jobId = event.getJobId();
        String toStatus = event.getToStatus();
        
        log.info("FI job status changed: jobId={}, toStatus={}", jobId, toStatus);
        
        FiProjectJobDO fiJob = fiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> new RuntimeException("FI job not found: " + jobId));
        
        // 检查任务是否已被停止，如果是则不继续处理
        if (CommonJobStatusEnum.STOPPED.name().equals(fiJob.getStatus())) {
            log.info("Job has been stopped, skipping status change processing: jobId={}", jobId);
            return;
        }
        
        // 当PSI阶段完成时，触发预测阶段
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(toStatus)) {
            log.info("PSI completed, starting prediction phase: jobId={}", jobId);
            executeLocalPrediction(fiJob);
        }
    }
    
    private void executeLocalPrediction(FiProjectJobDO job) {
        try {
            if (fiJobExecutor.isJobStopped(job.getJobId())) {
                log.info("Job is stopped, skip prediction execution: jobId={}", job.getJobId());
                return;
            }
            
            if (envService.isAutonomy()) {
                log.info("P2P mode: creating serving first: jobId={}, nodeId={}", 
                        job.getJobId(), envService.getPlatformNodeId());
                fiJobExecutor.execute(job.getJobId(), FiJobExecutor.ExecuteStage.PREDICTION_CREATE_SERVING);
            } else {
                String currentNodeId = envService.getPlatformNodeId();
                
                // Get initiator node ID from parties (first party is initiator)
                String initiatorNodeId = job.getInitiatorNodeIdFromParties();
                
                // 特殊处理：中心节点(kuscia-system)始终被认为是发起方
                boolean isCenter = envService.isCenter();
                if (isCenter) {
                    log.info("Center mode: initiator creating serving: jobId={}, nodeId={}, initiatorFromParties={}", 
                            job.getJobId(), currentNodeId, initiatorNodeId);
                    fiJobExecutor.execute(job.getJobId(), FiJobExecutor.ExecuteStage.PREDICTION_CREATE_SERVING);
                } else {
                    log.info("Center mode: edge node starting scheduled task to monitor serving status: jobId={}, nodeId={}, initiatorFromParties={}", 
                            job.getJobId(), currentNodeId, initiatorNodeId);
                    // 边缘节点启动定时任务，监控serving状态
                    if (initiatorNodeId != null && initiatorNodeId.equals(currentNodeId)) {
                        startServingStatusMonitorTask(job);
                        log.info("Center mode: edge node scheduled task started: jobId={}, nodeId={}, initiatorFromParties={}", 
                                job.getJobId(), currentNodeId, initiatorNodeId);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to execute prediction: jobId={}, nodeId={}", 
                    job.getJobId(), envService.getPlatformNodeId(), e);
        }
    }
    
    /**
     * Start enhanced serving status monitor task with improved resource management
     */
    private void startServingStatusMonitorTask(FiProjectJobDO job) {
        String jobId = job.getJobId();
        
        // Stop existing task if any
        stopTaskScheduler(jobId);
        
        final long maxDurationMs = MAX_MONITOR_DURATION_MINUTES * 60 * 1000L;
        
        log.info("Starting enhanced serving status monitor task: jobId={}, nodeId={}, maxDuration={}min", 
                jobId, envService.getPlatformNodeId(), MAX_MONITOR_DURATION_MINUTES);
        
        // Create monitor task using shared thread pool
        ScheduledFuture<?> future = sharedScheduler.scheduleAtFixedRate(() -> {
            executeMonitoringLogic(jobId, maxDurationMs);
        }, 0, MONITOR_INTERVAL_SECONDS, TimeUnit.SECONDS);
        
        // Track the task
        ServingMonitorTask task = new ServingMonitorTask(jobId, future);
        activeTasks.put(jobId, task);
        activeTaskCount.incrementAndGet();
        totalTasksCreated.incrementAndGet();
        
        log.debug("Monitor task created: jobId={}, activeCount={}, totalCreated={}", 
                jobId, activeTaskCount.get(), totalTasksCreated.get());
    }
    
    /**
     * Execute monitoring logic for serving status
     */
    private void executeMonitoringLogic(String jobId, long maxDurationMs) {
        try {
            ServingMonitorTask task = activeTasks.get(jobId);
            if (task == null || task.isCancelled()) {
                log.debug("Task not found or cancelled: jobId={}", jobId);
                return;
            }
            
            // Check if job is stopped
            if (fiJobExecutor.isJobStopped(jobId)) {
                log.info("Job is stopped, stopping monitor task: jobId={}", jobId);
                stopTaskScheduler(jobId);
                return;
            }
            
            // Check timeout
            if (task.isExpired(maxDurationMs)) {
                log.warn("Serving status monitor task timeout: jobId={}, runningTime={}ms", 
                        jobId, task.getRunningTimeMs());
                stopTaskScheduler(jobId);
                return;
            }
            
            // Query database for current status
            Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
            if (!jobOpt.isPresent()) {
                log.warn("Job not found in database: jobId={}, stopping task", jobId);
                stopTaskScheduler(jobId);
                return;
            }
            
            FiProjectJobDO currentJob = jobOpt.get();
            String currentStatus = currentJob.getStatus();
            
            log.debug("Checking serving status: jobId={}, currentStatus={}, runningTime={}ms", 
                    jobId, currentStatus, task.getRunningTimeMs());
            
            // Handle status changes
            if (CommonJobStatusEnum.FI_SERVING_READY.name().equals(currentStatus)) {
                log.info("Serving is ready, executing prediction: jobId={}, nodeId={}", 
                        jobId, envService.getPlatformNodeId());
                
                try {
                    fiJobExecutor.execute(jobId, FiJobExecutor.ExecuteStage.PREDICTION_EXECUTE);
                    log.info("Successfully executed prediction task: jobId={}", jobId);
                } catch (Exception e) {
                    log.error("Failed to execute prediction task: jobId={}", jobId, e);
                } finally {
                    stopTaskScheduler(jobId);
                }
            } else if (CommonJobStatusEnum.FAILED.name().equals(currentStatus) || 
                      CommonJobStatusEnum.STOPPED.name().equals(currentStatus)) {
                log.warn("Job failed or stopped, stopping monitor task: jobId={}, status={}", jobId, currentStatus);
                stopTaskScheduler(jobId);
            }
            
        } catch (Exception e) {
            log.error("Error in serving status monitor task: jobId={}", jobId, e);
            stopTaskScheduler(jobId);
        }
    }
    
    /**
     * Stop task scheduler for specified job with enhanced cleanup
     * @param jobId job identifier
     */
    public void stopTaskScheduler(String jobId) {
        ServingMonitorTask task = activeTasks.remove(jobId);
        if (task != null) {
            boolean cancelled = task.cancel();
            if (cancelled) {
                activeTaskCount.decrementAndGet();
                log.info("Stopped task scheduler for job: {}, runningTime={}ms", 
                        jobId, task.getRunningTimeMs());
            } else {
                log.warn("Failed to cancel task scheduler for job: {}", jobId);
            }
        } else {
            log.debug("No active task found for job: {}", jobId);
        }
    }
    
    /**
     * Stop all task schedulers with graceful shutdown
     */
    public void stopAllTaskSchedulers() {
        int taskCount = activeTasks.size();
        log.info("Stopping all task schedulers, activeCount: {}, totalCreated: {}", 
                taskCount, totalTasksCreated.get());
        
        // Cancel all active tasks
        activeTasks.keySet().forEach(this::stopTaskScheduler);
        
        log.info("All task schedulers stopped successfully");
    }
    
    /**
     * Get monitoring statistics for health check
     */
    public MonitoringStats getMonitoringStats() {
        return new MonitoringStats(
            activeTaskCount.get(),
            totalTasksCreated.get(),
            activeTasks.size(),
            !sharedScheduler.isShutdown()
        );
    }
    
    /**
     * Monitoring statistics for health check
     */
    public static class MonitoringStats {
        private final int activeTaskCount;
        private final long totalTasksCreated;
        private final int activeTasksSize;
        private final boolean schedulerActive;
        
        public MonitoringStats(int activeTaskCount, long totalTasksCreated, 
                             int activeTasksSize, boolean schedulerActive) {
            this.activeTaskCount = activeTaskCount;
            this.totalTasksCreated = totalTasksCreated;
            this.activeTasksSize = activeTasksSize;
            this.schedulerActive = schedulerActive;
        }
        
        public int getActiveTaskCount() { return activeTaskCount; }
        public long getTotalTasksCreated() { return totalTasksCreated; }
        public int getActiveTasksSize() { return activeTasksSize; }
        public boolean isSchedulerActive() { return schedulerActive; }
        
        @Override
        public String toString() {
            return String.format("MonitoringStats{activeCount=%d, totalCreated=%d, mapSize=%d, schedulerActive=%s}",
                    activeTaskCount, totalTasksCreated, activeTasksSize, schedulerActive);
        }
    }
    
    /**
     * Graceful shutdown implementation for DisposableBean
     */
    @Override
    public void destroy() throws Exception {
        log.info("Shutting down FiPredictionJobListener, stats: {}", getMonitoringStats());
        
        // Stop all active tasks
        stopAllTaskSchedulers();
        
        // Shutdown shared scheduler
        sharedScheduler.shutdown();
        try {
            if (!sharedScheduler.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                log.warn("Scheduler did not terminate gracefully, forcing shutdown");
                sharedScheduler.shutdownNow();
                
                if (!sharedScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                    log.error("Scheduler did not terminate after forced shutdown");
                }
            }
        } catch (InterruptedException e) {
            log.warn("Interrupted while waiting for scheduler termination");
            sharedScheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
        
        log.info("FiPredictionJobListener shutdown completed");
     }
}