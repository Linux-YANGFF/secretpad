package org.secretflow.secretpad.service;

import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.secretflow.secretpad.persistence.entity.ProjectJobTaskLogWithStatusDO;
import org.secretflow.secretpad.persistence.entity.ProjectJobTaskLogDO;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class LogAggregationService {
    private static final String TASK_ID = "taskId";
    private static final String TASK_LOG = "log";
    private static final String TASK_STATUS = "status";
    private static final String TASK_LABEL = "label";
    private static final String PROJECT_ID = "projectId";
    private static final String JOB_ID = "jobId";
    
    public JsonObject aggregateLogs(List<ProjectJobTaskLogWithStatusDO> logs) {
        JsonObject aggregatedLogs = new JsonObject();
        
        logs.stream()
            .collect(Collectors.groupingBy(log -> log.getLog().getTaskId()))
            .forEach((taskId, taskLogs) -> {
                JsonArray taskLogArray = new JsonArray();
                taskLogs.forEach(logWithStatus -> {
                    JsonObject logEntry = createLogEntry(logWithStatus);
                    taskLogArray.add(logEntry);
                });
                aggregatedLogs.add("log-" + taskId, taskLogArray);
            });
            
        return aggregatedLogs;
    }
    
    private JsonObject createLogEntry(ProjectJobTaskLogWithStatusDO logWithStatus) {
        ProjectJobTaskLogDO taskLog = logWithStatus.getLog();
        JsonObject logEntry = new JsonObject();
        logEntry.addProperty(PROJECT_ID, taskLog.getProjectId());
        logEntry.addProperty(JOB_ID, taskLog.getJobId());
        logEntry.addProperty(TASK_ID, taskLog.getTaskId());
        logEntry.addProperty(TASK_LOG, taskLog.getLog());
        logEntry.addProperty(TASK_STATUS, logWithStatus.getStatus());
        logEntry.addProperty(TASK_LABEL, logWithStatus.getLable());
        return logEntry;
    }
}