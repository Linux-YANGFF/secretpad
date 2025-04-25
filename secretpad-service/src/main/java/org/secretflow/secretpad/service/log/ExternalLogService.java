package org.secretflow.secretpad.service.log;

import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.service.configuration.TaskLogConfig;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.service.LogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;

/**
 * 外部日志服务 - 提供类似标准Logger的接口来写入外部日志系统
 */
@Slf4j
@Service
public class ExternalLogService {
    
    @Resource
    private LogService logService;
    
    @Autowired
    private TaskLogConfig taskLogConfig;
    
    /**
     * 写入INFO级别日志
     * 
     * @param thread 线程标识
     * @param logger 日志来源
     * @param message 日志消息
     */
    public void info(String thread, String logger, String message) {
        writeLog(thread, "info", logger, message, WriteLogsRequest.SYSLOG_ID);
    }
    
    /**
     * 写入INFO级别日志 - 系统管理日志
     */
    public void adminLog(String thread, String logger, String message) {
        writeLog(thread, "info", logger, message, WriteLogsRequest.ADMINLOG_ID);
    }
    
    /**
     * 写入WARN级别日志
     */
    public void warn(String thread, String logger, String message) {
        writeLog(thread, "warn", logger, message, WriteLogsRequest.SYSLOG_ID);
    }
    
    /**
     * 写入ERROR级别日志
     */
    public void error(String thread, String logger, String message) {
        writeLog(thread, "error", logger, message, WriteLogsRequest.SYSLOG_ID);
    }
    
    /**
     * 写入ERROR级别日志 - 包含异常信息
     */
    public void error(String thread, String logger, String message, Throwable throwable) {
        JsonObject content = new JsonObject();
        content.addProperty("message", message);
        content.addProperty("exception", throwable.getMessage());
        content.addProperty("stackTrace", getStackTraceAsString(throwable));
        
        writeLog(thread, "error", logger, content.toString(), WriteLogsRequest.SYSLOG_ID);
    }
    
    /**
     * 写入任务状态变更日志 - 只在成功或失败时写入
     */
    public void logJobStatus(JsonObject logContent, String status) {
        // 只在任务成功或失败时写入外部日志
        if (!"SUCCEEDED".equals(status) && !"SUCCEED".equals(status) && !"FAILED".equals(status)) {
            return;
        }
        
        String logLevel = "FAILED".equals(status) ? "error" : "info";
        String thread = "Job-" + logContent.get("jobType").getAsString() + "-" + logContent.get("jobId").getAsString();
        
        writeLog(thread, logLevel, "JobStatusTracker", logContent.toString(), WriteLogsRequest.SYSLOG_ID);
    }
    
    /**
     * 写入日志的统一方法
     */
    private void writeLog(String thread, String level, String logger, String message, int tableId) {
        // 创建日志条目
        WriteLogsRequest.LogEntry logEntry = new WriteLogsRequest.LogEntry(
                thread,
                level,
                logger,
                message,
                tableId
        );
        
        WriteLogsRequest request = new WriteLogsRequest();
        request.setLogEntries(Collections.singletonList(logEntry));
        
        // 异步写入
        CompletableFuture.runAsync(() -> {
            try {
                logService.writeLogs(request);
            } catch (Exception e) {
                log.error("异步写入外部日志失败: thread={}, logger={}, error={}", 
                        thread, logger, e.getMessage(), e);
                
                // 重试
                retryWriteLogs(request, 0);
            }
        });
    }
    
    /**
     * 重试写入日志
     */
    private void retryWriteLogs(WriteLogsRequest request, int retryCount) {
        if (retryCount >= taskLogConfig.getRetryMaxAttempts()) {
            log.error("达到最大重试次数，放弃写入日志");
            return;
        }
        
        CompletableFuture.runAsync(() -> {
            try {
                // 指数退避
                Thread.sleep(taskLogConfig.getRetryInitialInterval() * (1L << retryCount));
                logService.writeLogs(request);
            } catch (Exception e) {
                log.warn("写入外部日志重试 #{} 失败: {}", retryCount + 1, e.getMessage());
                retryWriteLogs(request, retryCount + 1);
            }
        });
    }
    
    /**
     * 获取异常堆栈信息
     */
    private String getStackTraceAsString(Throwable throwable) {
        StringBuilder sb = new StringBuilder();
        for (StackTraceElement element : throwable.getStackTrace()) {
            sb.append(element.toString()).append("\n");
        }
        return sb.toString();
    }
} 