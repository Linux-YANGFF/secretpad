package org.secretflow.secretpad.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.ProjectGraphNodeDO;
import org.secretflow.secretpad.persistence.entity.ProjectJobDO;
import org.secretflow.secretpad.persistence.entity.ProjectJobTaskLogDO;
import org.secretflow.secretpad.persistence.entity.ProjectJobTaskLogWithStatusDO;
import org.secretflow.secretpad.persistence.entity.ProjectTaskDO;
import org.secretflow.secretpad.persistence.model.GraphJobStatus;
import org.secretflow.secretpad.persistence.model.GraphNodeTaskStatus;
import org.secretflow.secretpad.persistence.repository.ProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.ProjectJobTaskLogRepository;
import org.secretflow.secretpad.persistence.repository.ProjectRepository;
import org.secretflow.secretpad.service.configuration.TaskLogConfig;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteSysLogRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.service.LogService;
import org.secretflow.v1alpha1.log.WriteLogResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.google.gson.JsonObject;
import jakarta.annotation.Resource;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class JobTaskLogService {
    private static final String PROJECT_ID = "projectId";
    private static final String JOB_ID = "jobId";
    private static final String PROJECT_NAME = "projectName";
    private static final String JOB_NAME = "jobName";
    private static final String JOB_STATUS = "jobStatus";
    private static final String AGGREHATED_LOGS = "aggregatedLogs";

    @Autowired
    private ProjectJobTaskLogRepository logRepository;
    @Resource
    private LogService logService;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ProjectJobRepository projectJobRepository;
    @Autowired
    private LogAggregationService logAggregationService;
    @Autowired
    private TaskLogConfig taskLogConfig;

    // 将原 JobTaskState 内部类移动到这里
    @Getter
    static class JobTaskState {
        private final AtomicInteger totalTaskCount = new AtomicInteger(0);
        private final AtomicInteger completedTaskCount = new AtomicInteger(0);
        private final List<ProjectJobTaskLogWithStatusDO> logs = Collections.synchronizedList(new ArrayList<>());
        // 添加一个Set来记录已经完成的taskId
        private final Set<String> completedTaskIds = Collections.synchronizedSet(new HashSet<>());
        
        public JobTaskState() {} // 添加默认构造函数
        
        public void addLogs(Collection<ProjectJobTaskLogWithStatusDO> newLogs) {
            logs.addAll(newLogs);
        }
        
        public void incrementCompleted(String taskId) {
            if (completedTaskIds.add(taskId)) {  // 如果是新的taskId才增加计数
                completedTaskCount.incrementAndGet();
            }
        }
        
        public void setTotalCount(int count) {
            totalTaskCount.set(count);
        }
        
        public boolean isCompleted() {
            return completedTaskCount.get() == totalTaskCount.get() && totalTaskCount.get() > 0;
        }

        public int getTotalCount() {
            return totalTaskCount.get();
        }
        
        public int getCompletedTaskCount() {
            return completedTaskCount.get();
        }
    }

    // 缓存移动到服务类
    private final ConcurrentHashMap<String, JobTaskState> jobStateCache = new ConcurrentHashMap<>();

    public void handleInitialTasks(ProjectJobDO jobDO) {
        String jobId = jobDO.getUpk().getJobId();
        JobTaskState jobTaskState = jobStateCache.computeIfAbsent(jobId, k -> {
            JobTaskState newState = new JobTaskState();
            newState.setTotalCount(jobDO.getTasks().size());
            return newState;
        });

        jobDO.getTasks().forEach((taskId, task) -> {
            if (task.getStatus() == GraphNodeTaskStatus.SUCCEED) {
                jobTaskState.incrementCompleted(taskId);
                // 这里只需要添加到内存中用于后续聚合
                ProjectJobTaskLogDO succeedLog = ProjectJobTaskLogDO.taskSucceedLog(task);
                ProjectJobTaskLogWithStatusDO logWithStatus = createLogWithStatus(
                    succeedLog, 
                    GraphNodeTaskStatus.SUCCEED.name(), 
                    task.getGraphNode().getLabel()
                );
                jobTaskState.addLogs(Collections.singletonList(logWithStatus));
            }
        });
    }

    // 将原有的业务方法移动到这里
    public void processTaskStatusEvent(ProjectJobDO.TaskStatusTransformEvent event) {
        String jobId = event.getSource().getUpk().getJobId();
        try {
            List<ProjectJobTaskLogWithStatusDO> logsWithStatus = collectTaskLog(event);
            updateJobState(jobId, event, logsWithStatus);
        } catch (Exception e) {
            log.error("Error processing event for jobId={}: {}", jobId, e.getMessage(), e);
        }
    }

    private ProjectJobTaskLogWithStatusDO createLogWithStatus(final ProjectJobTaskLogDO log, final String status, final String lable) {
        return new ProjectJobTaskLogWithStatusDO(log, status, lable);
    }

    private List<ProjectJobTaskLogWithStatusDO> collectTaskLog(final ProjectJobDO.TaskStatusTransformEvent event) {
        log.info("Processing task log event: taskId={}, fromStatus={}, toStatus={}", 
            event.getTaskId(), event.getFromStatus(), event.getToStatus());
        
        List<ProjectJobTaskLogDO> logs = new ArrayList<>();
        List<ProjectJobTaskLogWithStatusDO> logsWithStatus = new ArrayList<>();
        
        ProjectTaskDO task = event.getSource().getTasks().get(event.getTaskId());
        ProjectGraphNodeDO nodeInfo = task.getGraphNode();

        // 处理不同状态转换的日志
        processStatusTransition(event, task, nodeInfo, logs, logsWithStatus);

        // 保存本地日志
        if (!logs.isEmpty()) {
            Set<ProjectJobTaskLogDO> uniqueLogs = new HashSet<>(logs);
            logRepository.saveAll(uniqueLogs);
        }

        // 返回去重后的状态日志
        return new ArrayList<>(new HashSet<>(logsWithStatus));
    }

    private void processStatusTransition(ProjectJobDO.TaskStatusTransformEvent event, 
            ProjectTaskDO task, ProjectGraphNodeDO nodeInfo,
            List<ProjectJobTaskLogDO> logs, List<ProjectJobTaskLogWithStatusDO> logsWithStatus) {
        
        switch (event.getFromStatus()) {
            case STAGING:
            case INITIALIZED:
                switch (event.getToStatus()) {
                    case RUNNING:
                        logs.add(ProjectJobTaskLogDO.taskStartLog(task));
                        break;
                    case SUCCEED:
                        handleSucceedTransition(task, event, nodeInfo, logs, logsWithStatus);
                        break;
                    case STOPPED:
                        handleStoppedTransition(task, event, nodeInfo, logs, logsWithStatus);
                        break;
                    case FAILED:
                        handleFailedTransition(task, event, nodeInfo, logs, logsWithStatus);
                        break;
                    default:
                        break;
                }
                break;
            case RUNNING:
                switch (event.getToStatus()) {
                    case STOPPED:
                        handleStoppedTransition(task, event, nodeInfo, logs, logsWithStatus);
                        break;
                    case SUCCEED:
                        handleSucceedTransition(task, event, nodeInfo, logs, logsWithStatus);
                        break;
                    case FAILED:
                        handleFailedTransition(task, event, nodeInfo, logs, logsWithStatus);
                        break;
                    default:
                        break;
                }
                break;
            default:
                break;
        }
    }

    private void handleSucceedTransition(ProjectTaskDO task, ProjectJobDO.TaskStatusTransformEvent event,
            ProjectGraphNodeDO nodeInfo, List<ProjectJobTaskLogDO> logs, 
            List<ProjectJobTaskLogWithStatusDO> logsWithStatus) {
        ProjectJobTaskLogDO succeedLog = ProjectJobTaskLogDO.taskSucceedLog(task);
        if (event.getFromStatus() != GraphNodeTaskStatus.RUNNING) {
            logs.add(ProjectJobTaskLogDO.taskStartLog(task));
        }
        logs.add(succeedLog);
        logsWithStatus.add(createLogWithStatus(succeedLog, event.getToStatus().name(), nodeInfo.getLabel()));
    }

    private void handleStoppedTransition(ProjectTaskDO task, ProjectJobDO.TaskStatusTransformEvent event,
            ProjectGraphNodeDO nodeInfo, List<ProjectJobTaskLogDO> logs, 
            List<ProjectJobTaskLogWithStatusDO> logsWithStatus) {
        ProjectJobTaskLogDO stopLog = ProjectJobTaskLogDO.taskStoppedLog(task);
        logs.add(stopLog);
        logsWithStatus.add(createLogWithStatus(stopLog, event.getToStatus().name(), nodeInfo.getLabel()));
    }

    private void handleFailedTransition(ProjectTaskDO task, ProjectJobDO.TaskStatusTransformEvent event,
            ProjectGraphNodeDO nodeInfo, List<ProjectJobTaskLogDO> logs, 
            List<ProjectJobTaskLogWithStatusDO> logsWithStatus) {
        if (event.getFromStatus() != GraphNodeTaskStatus.RUNNING) {
            logs.add(ProjectJobTaskLogDO.taskStartLog(task));
        }
        logs.addAll(event.getReasons().stream()
            .map(r -> ProjectJobTaskLogDO.taskFailedLog(task, r))
            .collect(Collectors.toList()));
        logsWithStatus.add(createLogWithStatus(
            ProjectJobTaskLogDO.taskFailedLogWithStatus(task), 
            event.getToStatus().name(), 
            nodeInfo.getLabel()));
    }

    public void checkAndProcessCompletedJobs() {
        jobStateCache.forEach((jobId, state) -> {
            try {
                Optional<ProjectJobDO> projectJobOpt = projectJobRepository.findByJobId(jobId);
                if (projectJobOpt.isPresent()) {
                    ProjectJobDO projectJob = projectJobOpt.get();
                    log.debug("Checking job status: jobId={}, status={}", jobId, projectJob.getStatus());

                    if (isJobCompleted(projectJob.getStatus()) || state.isCompleted()) {
                        JobTaskState removedState = jobStateCache.remove(jobId);
                        if (removedState != null) {
                            aggregateAndWriteLogs(
                                removedState.getLogs(), 
                                projectJob.getProjectId(), 
                                jobId, 
                                projectJob.getStatus()
                            );
                        }
                    }
                } else {
                    log.warn("Job not found, removing from cache: jobId={}", jobId);
                    jobStateCache.remove(jobId);
                }
            } catch (Exception e) {
                log.error("Error checking job status: jobId={}", e.getMessage(), e);
            }
        });
    }

    /**
     * Aggregate logs and write them to storage using the new writeSysLogs method.
     *
     * @param logs List of logs to be processed
     * @param projectId Project ID
     * @param jobId Job ID
     * @param status Job Status
     */
    private void aggregateAndWriteLogs(List<ProjectJobTaskLogWithStatusDO> logs,
        String projectId, String jobId, GraphJobStatus status) {
        if (logs.isEmpty()) {
            log.warn("No logs to aggregate for jobId={}", jobId);
            return;
        }

        try {
            JsonObject aggregatedLogs = logAggregationService.aggregateLogs(logs);
            // Fetch project and job details needed for the log message content
             ProjectJobDO projectJob = projectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS));

            String projectName = projectRepository.findProjectName(projectId)
                .stream()
                .findFirst()
                .orElse("UNKNOWN_PROJECT"); // Provide default if not found

            JsonObject logContent = createLogContent(
                projectId, jobId, projectName, projectJob.getName(),
                status, aggregatedLogs
            );

            // Create the specific request for SysLog
            WriteSysLogRequest request = createWriteSysLogRequest(logContent); // Use updated helper method

            // Call the specific writeSysLogs method
            WriteLogResponse response = logService.writeSysLogs(request);
             if (response == null || !"success".equalsIgnoreCase(response.getStatus())) {
                log.error("Failed to write aggregated logs to log-system for jobId={}, status: {}, message: {}",
                        jobId, response != null ? response.getStatus() : "N/A", response != null ? response.getMessage() : "Response was null");
                // Trigger retry logic based on the failure
                 throw new RuntimeException("Failed to write logs via gRPC: " + (response != null ? response.getMessage() : "Null response"));
             } else {
                 log.info("Successfully wrote aggregated logs for jobId={} via gRPC.", jobId);
             }

        } catch (Exception e) {
            log.error("Failed to aggregate and write logs: jobId={}, error={}",
                jobId, e.getMessage(), e);
            // Keep retry logic
            retryWriteLogs(projectId, jobId, logs, status, taskLogConfig.getRetryMaxAttempts());
        }
    }

     /**
     * Retries writing aggregated logs.
     *
     * @param projectId Project ID
     * @param jobId Job ID
     * @param logs Logs to write
     * @param status Job status
     * @param maxRetries Max number of retries
     */
    private void retryWriteLogs(String projectId, String jobId,
        List<ProjectJobTaskLogWithStatusDO> logs, GraphJobStatus status, int maxRetries) {
        int retryCount = 0;
        while (retryCount < maxRetries) {
            try {
                // Exponential backoff
                long waitTime = taskLogConfig.getRetryInitialInterval() * (1L << retryCount);
                log.warn("Retrying log write for jobId={} in {}ms (Attempt {}/{})", jobId, waitTime, retryCount + 1, maxRetries);
                Thread.sleep(waitTime);

                // Re-aggregate and create request inside the loop? Or reuse?
                // Reusing is fine if aggregation is deterministic and cheap.
                JsonObject aggregatedLogs = logAggregationService.aggregateLogs(logs);
                JsonObject logContent = createLogContent(projectId, jobId, "RETRY_PROJECT_NAME", "RETRY_JOB_NAME", status, aggregatedLogs); // Get names again?
                WriteSysLogRequest request = createWriteSysLogRequest(logContent);

                // Retry the specific call
                WriteLogResponse response = logService.writeSysLogs(request);

                if (response != null && "success".equalsIgnoreCase(response.getStatus())) {
                    log.info("Successfully wrote aggregated logs on retry #{} for jobId={}", retryCount + 1, jobId);
                    return; // Success
                } else {
                     log.warn("Retry #{} failed for jobId={}. Response: {}", retryCount + 1, jobId, response);
                }

            } catch (InterruptedException ie) {
                 log.warn("Log write retry interrupted for jobId={}", jobId);
                 Thread.currentThread().interrupt(); // Restore interrupt status
                 break; // Stop retrying if interrupted
            } catch (Exception e) {
                log.warn("Retry #{} encountered exception for jobId={}: {}", retryCount + 1, jobId, e.getMessage());
                // Log exception details if needed: log.debug("Retry exception details:", e);
            }
            retryCount++;
        }
        log.error("All retries failed for writing aggregated logs for jobId={}", jobId);
         // Consider further action: notify, store locally, etc.
    }

    // CreateLogContent remains mostly the same, as it prepares the JSON for the message field
    private JsonObject createLogContent(String projectId, String jobId,
            String projectName, String jobName, GraphJobStatus status, JsonObject aggregatedLogs) {
        JsonObject logContent = new JsonObject();
        logContent.addProperty(PROJECT_ID, projectId);
        logContent.addProperty(JOB_ID, jobId);
        logContent.addProperty(PROJECT_NAME, projectName);
        logContent.addProperty(JOB_NAME, jobName);
        logContent.addProperty(JOB_STATUS, status != null ? status.name() : "UNKNOWN"); // Use name() for ENUM
        logContent.add(AGGREHATED_LOGS, aggregatedLogs); // Keep aggregated logs as JSON object
        return logContent;
    }

    // Helper method to create the specific WriteSysLogRequest DTO
    private WriteSysLogRequest createWriteSysLogRequest(JsonObject logContent) {
         // Map the relevant info into the limited SysLogEntry DTO fields
        WriteSysLogRequest.SysLogEntry logEntry = WriteSysLogRequest.SysLogEntry.builder()
                .thread("JobAggregation") // Or extract from context if available
                .level("INFO") // Aggregation result is usually INFO level
                .logger("JobTaskLogService") // Component name
                .message(logContent.toString()) // Put the whole JSON content into the message field
                .build();

        WriteSysLogRequest request = new WriteSysLogRequest();
        request.setLogEntries(Collections.singletonList(logEntry));
        return request;
    }

    public void setLogRepository(ProjectJobTaskLogRepository logRepository) {
        this.logRepository = logRepository;
    }

    public void removeJob(String jobId) {
        jobStateCache.remove(jobId);
    }

    private void updateJobState(String jobId, ProjectJobDO.TaskStatusTransformEvent event,
            List<ProjectJobTaskLogWithStatusDO> logsWithStatus) {
        JobTaskState jobTaskState = jobStateCache.computeIfAbsent(jobId, k -> {
            JobTaskState newState = new JobTaskState();
            ProjectJobDO job = event.getSource();
            newState.setTotalCount(job.getTasks().size());

            // 初始化时，检查并计入已经完成的secretpad组件任务
            job.getTasks().forEach((taskId, task) -> {
                 // Use the correct terminal status check
                if (isTerminalStatus(task.getStatus())) {
                    newState.incrementCompleted(taskId);
                }
            });

            log.info("Initialize job state: jobId={}, totalCount={}, initialCompletedCount={}",
                jobId, newState.getTotalCount(), newState.getCompletedTaskCount());
            return newState;
        });

        if (isTerminalStatus(event.getToStatus())) {
            jobTaskState.incrementCompleted(event.getTaskId());
             log.debug("Task {} completed for job {}. Total completed: {}/{}",
                     event.getTaskId(), jobId, jobTaskState.getCompletedTaskCount(), jobTaskState.getTotalCount());
        }

        jobTaskState.addLogs(logsWithStatus);

         // Check completion immediately after update
         checkAndProcessCompletedJob(jobId, jobTaskState, event.getSource());
    }

     // New method to check completion for a specific job after an update
     private void checkAndProcessCompletedJob(String jobId, JobTaskState state, ProjectJobDO projectJob) {
         if (isJobCompleted(projectJob.getStatus()) || state.isCompleted()) {
             JobTaskState removedState = jobStateCache.remove(jobId);
             if (removedState != null) {
                 log.info("Job {} reached completed state (JobStatus: {}, Tasks: {}/{}), aggregating logs.",
                         jobId, projectJob.getStatus(), state.getCompletedTaskCount(), state.getTotalCount());
                 aggregateAndWriteLogs(
                     removedState.getLogs(),
                     projectJob.getProjectId(),
                     jobId,
                     projectJob.getStatus()
                 );
             } else {
                  log.warn("Attempted to process completed job {}, but state was already removed from cache.", jobId);
             }
         } else {
              log.debug("Job {} not yet completed (JobStatus: {}, Tasks: {}/{})",
                      jobId, projectJob.getStatus(), state.getCompletedTaskCount(), state.getTotalCount());
         }
     }

     private boolean isJobCompleted(final GraphJobStatus status) {
         // 判断 job 是否完成
         return status == GraphJobStatus.SUCCEED ||
                status == GraphJobStatus.FAILED ||
                status == GraphJobStatus.STOPPED;
     }

     private boolean isTerminalStatus(GraphNodeTaskStatus status) {
         return status == GraphNodeTaskStatus.SUCCEED
             || status == GraphNodeTaskStatus.FAILED
             || status == GraphNodeTaskStatus.STOPPED;
     }

} 