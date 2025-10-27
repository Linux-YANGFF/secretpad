package org.secretflow.secretpad.service.log;

import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.common.i18n.MessageResolver;
import org.secretflow.secretpad.service.configuration.TaskLogConfig;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteAdminLogRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteSysLogRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.service.LogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * External log service - provides logger-like interface for external log system
 */
@Slf4j
@Service
public class ExternalLogService {
    
    @Resource
    private LogService logService;
    
    @Autowired
    private TaskLogConfig taskLogConfig;
    
    @Resource
    private MessageResolver messageResolver;

    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    // ==================== Public API for System Logs ====================
    
    public void info(String thread, String logger, String message) {
        writeSysLog(thread, "INFO", logger, message, localNodeId);
    }
    
    public void warn(String thread, String logger, String message) {
        writeSysLog(thread, "WARN", logger, message, localNodeId);
    }
    
    public void error(String thread, String logger, String message) {
        writeSysLog(thread, "ERROR", logger, message, localNodeId);
    }
    
    public void error(String thread, String logger, String message, Throwable throwable) {
        JsonObject content = new JsonObject();
        content.addProperty("message", message);
        content.addProperty("exception", throwable.getMessage());
        content.addProperty("stackTrace", Arrays.toString(throwable.getStackTrace()));
        writeSysLog(thread, "ERROR", logger, content.toString(), localNodeId);
    }
    
    // ==================== Public API for Job Logs ====================
    
    public void logJobStatus(JsonObject logContent, String status) {
        if (!isTerminalStatus(status)) return;
        
        String logLevel = "FAILED".equals(status) ? "ERROR" : "INFO";
        String thread = String.format("Job-%s-%s", 
                logContent.get("jobType").getAsString(), 
                logContent.get("jobId").getAsString());
        writeSysLog(thread, logLevel, "JobStatusTracker", logContent.toString(), localNodeId);
    }
    
    public void logJobStatusForNodes(JsonObject logContent, String status, List<String> nodeIds) {
        if (!isTerminalStatus(status)) return;
        
        String logLevel = "FAILED".equals(status) ? "ERROR" : "INFO";
        String thread = String.format("Job-%s-%s", 
                logContent.get("jobType").getAsString(), 
                logContent.get("jobId").getAsString());
        String message = logContent.toString();
        
        nodeIds.stream()
               .filter(nodeId -> nodeId != null && !nodeId.isEmpty())
               .forEach(nodeId -> writeSysLog(thread, logLevel, "JobStatusTracker", message, nodeId));
    }
    
    // ==================== Public API for Admin Logs ====================
    
    /**
     * Write admin log - main method for AdminLogAspect
     */
    public void writeAdminLog(String userId, String messageKey, Object request, String status, 
            Locale locale, String requestPath, String clientIp, Object... messageParams) {
        try {
            String message = resolveMessage(messageKey, locale, messageParams);
            String loggerName = resolveLoggerName(messageKey, locale);
            String module = determineModule(messageKey, locale);
            AdminLogParams params = buildAdminLogParams(messageKey, request, status, userId, requestPath, clientIp, module);
            writeEnhancedAdminLog(Thread.currentThread().getName(), "INFO", loggerName, message, params);
        } catch (Exception e) {
            log.error("Failed to write admin log: messageKey={}, status={}", messageKey, status, e);
        }
    }
    
    // ==================== Core Writing Logic ====================
    
    private void writeSysLog(String thread, String level, String logger, String message, String userId) {
        WriteSysLogRequest.SysLogEntry logEntry = WriteSysLogRequest.SysLogEntry.builder()
                .thread(orEmpty(thread))
                .level(normalizeLogLevel(level))
                .logger(orEmpty(logger))
                .message(orEmpty(message))
                .userId(orEmpty(userId, localNodeId))
                .eventType("SYSTEM")
                .serviceName("secretpad")
                .build();
        
        WriteSysLogRequest request = WriteSysLogRequest.builder()
                .logEntries(Collections.singletonList(logEntry))
                .build();
        
        asyncWriteWithRetry(
            () -> logService.writeSysLogs(request),
            () -> retryWrite(() -> logService.writeSysLogs(request), "system log"),
            "system log"
        );
    }
    
    private void writeEnhancedAdminLog(String thread, String level, String logger, String message, AdminLogParams params) {
        String requestParams = params.getRequestParams();
        if (requestParams != null && requestParams.length() > 1000) {
            log.debug("RequestParams truncated from {} to 1000 chars", requestParams.length());
            params.setRequestParams(requestParams.substring(0, 1000));
        }
        
        WriteAdminLogRequest.AdminLogEntry logEntry = WriteAdminLogRequest.AdminLogEntry.builder()
                .thread(orEmpty(thread))
                .level(normalizeLogLevel(level))
                .logger(orEmpty(logger))
                .message(orEmpty(message))
                .userId(orEmpty(params.getUserId(), localNodeId))
                .operationType(orDefault(params.getOperationType(), "UNKNOWN"))
                .resultStatus(orDefault(params.getResultStatus(), "UNKNOWN"))
                .clientIp(orEmpty(params.getClientIp()))
                .module(orEmpty(params.getModule()))
                .requestPath(orEmpty(params.getRequestPath()))
                .requestParams(params.getRequestParams())
                .build();
        
        WriteAdminLogRequest request = WriteAdminLogRequest.builder()
                .logEntries(Collections.singletonList(logEntry))
                .build();
        
        asyncWriteWithRetry(
            () -> logService.writeAdminLogs(request),
            () -> retryWrite(() -> logService.writeAdminLogs(request), "admin log"),
            "admin log"
        );
    }
    
    // ==================== Helper Methods ====================
    
    private AdminLogParams buildAdminLogParams(String messageKey, Object request, String status, 
            String userId, String requestPath, String clientIp, String module) {
        AdminLogParams.AdminLogParamsBuilder builder = AdminLogParams.builder()
                .operationType(determineOperationType(messageKey))
                .module(module)
                .resultStatus(status)
                .userId(userId)
                .requestPath(requestPath)
                .clientIp(clientIp);
        
        if (request != null) {
            try {
                String requestParams = AdminLogParams.buildParamsFromRequest(request, "password", "token", "secret");
                builder.requestParams(requestParams);
            } catch (Exception e) {
                log.debug("Failed to extract request parameters: {}", e.getMessage());
                builder.requestParams("{}");
            }
        } else {
            builder.requestParams("{}");
        }
        
        return builder.build();
    }
    
    private String resolveMessage(String messageKey, Locale locale, Object[] messageParams) {
        try {
            String[] stringParams = Arrays.stream(messageParams)
                    .map(obj -> obj != null ? obj.toString() : "")
                    .toArray(String[]::new);
            return messageResolver.getMessage(locale, messageKey, stringParams);
        } catch (Exception e) {
            log.debug("Failed to resolve message for key: {}, using key as message", messageKey);
            return messageKey;
        }
    }
    
    /**
     * Resolve logger name from message key with explicit .LOGGER configuration support
     * 
     * Strategy:
     * 1. First, try to find explicit logger configuration with ".LOGGER" suffix
     * 2. If not found, fallback to extract from message template (simple colon split)
     * 3. If all fails, return message key as-is
     * 
     * @param messageKey message key (e.g., "PSI_JOB.CREATE")
     * @param locale target locale
     * @return localized logger name (e.g., "创建PSI任务" or "Create PSI Job")
     */
    private String resolveLoggerName(String messageKey, Locale locale) {
        try {
            // Strategy 1: Try explicit .LOGGER configuration (recommended approach)
            String loggerKey = messageKey + ".LOGGER";
            try {
                String loggerName = messageResolver.getMessage(locale, loggerKey);
                if (loggerName != null && !loggerName.isEmpty()) {
                    return loggerName;
                }
            } catch (Exception e) {
                // .LOGGER configuration not found, continue to fallback
                log.trace("No explicit logger configuration found for key: {}", loggerKey);
            }
            
            // Strategy 2: Fallback - extract from message template (simple approach)
            // For most cases like "操作描述: {0}", just take the part before colon
            String messageTemplate = messageResolver.getMessage(locale, messageKey);
            if (messageTemplate != null && !messageTemplate.isEmpty()) {
                // Simple extraction: take content before colon (covers 90% of cases)
                int colonIndex = Math.max(messageTemplate.indexOf(':'), messageTemplate.indexOf('：'));
                if (colonIndex > 0) {
                    return messageTemplate.substring(0, colonIndex).trim();
                }
                // If no colon, return the message as-is (rare case)
                return messageTemplate;
            }
            
        } catch (Exception e) {
            log.debug("Failed to resolve logger name for key: {}, using key as fallback", messageKey, e);
        }
        
        // Strategy 3: Final fallback - return message key
        return messageKey;
    }
    
    
    private boolean isTerminalStatus(String status) {
        return "SUCCEEDED".equals(status) || "SUCCEED".equals(status) || "FAILED".equals(status);
    }
    
    private String normalizeLogLevel(String level) {
        if (level == null || level.isEmpty()) return "INFO";
        
        String upper = level.toUpperCase();
        if (upper.equals("DEBUG") || upper.equals("INFO") || upper.equals("WARN") || upper.equals("ERROR")) {
            return upper;
        }
        if (upper.contains("WARN")) return "WARN";
        if (upper.contains("ERR")) return "ERROR";
        if (upper.contains("DEBUG")) return "DEBUG";
        return "INFO";
    }
    
    private String determineOperationType(String logCode) {
        String upper = logCode.toUpperCase();
        if (upper.contains("CREATE") || upper.contains("ADD")) return "CREATE";
        if (upper.contains("UPDATE") || upper.contains("MODIFY") || upper.contains("REPLY") || upper.contains("APPROVE") || upper.contains("REJECT")) return "UPDATE";
        if (upper.contains("DELETE") || upper.contains("REMOVE")) return "DELETE";
        if (upper.contains("LOGIN")) return "LOGIN";
        if (upper.contains("LOGOUT")) return "LOGOUT";
        return "QUERY";
    }
    
    /**
     * Determine module name with i18n support
     * Returns localized module name based on log code and locale
     */
    private String determineModule(String logCode, Locale locale) {
        String upper = logCode.toUpperCase();
        String moduleKey;
        
        // Determine module type
        if (upper.startsWith("USER")) {
            moduleKey = "USER_MANAGEMENT";
        } else if (upper.startsWith("PROJECT")) {
            moduleKey = "PROJECT_MANAGEMENT";
        } else if (upper.startsWith("PSI") || upper.startsWith("FI")) {
            moduleKey = "JOB_MANAGEMENT";
        } else if (upper.startsWith("NODE")) {
            moduleKey = "NODE_MANAGEMENT";
        } else if (upper.startsWith("VOTE") || upper.startsWith("APPROVAL")) {
            moduleKey = "APPROVAL_MANAGEMENT";
        } else if (upper.startsWith("MODEL")) {
            moduleKey = "MODEL_MANAGEMENT";
        } else if (upper.startsWith("DATA") || upper.startsWith("DATATABLE")) {
            moduleKey = "DATA_MANAGEMENT";
        } else {
            moduleKey = "SYSTEM";
        }
        
        // Return localized module name
        return getLocalizedModuleName(moduleKey, locale);
    }
    
    /**
     * Get localized module name based on locale
     */
    private String getLocalizedModuleName(String moduleKey, Locale locale) {
        // Check if it's Chinese locale
        boolean isChinese = locale != null && 
                           (Locale.SIMPLIFIED_CHINESE.equals(locale) || 
                            Locale.CHINESE.equals(locale) ||
                            "zh".equals(locale.getLanguage()));
        
        if (isChinese) {
            // Return Chinese module names
            switch (moduleKey) {
                case "USER_MANAGEMENT": return "用户管理";
                case "PROJECT_MANAGEMENT": return "项目管理";
                case "JOB_MANAGEMENT": return "任务管理";
                case "NODE_MANAGEMENT": return "节点管理";
                case "APPROVAL_MANAGEMENT": return "审批管理";
                case "MODEL_MANAGEMENT": return "模型管理";
                case "DATA_MANAGEMENT": return "数据管理";
                case "SYSTEM": return "系统";
                default: return moduleKey;
            }
        } else {
            // Return English module names
            switch (moduleKey) {
                case "USER_MANAGEMENT": return "User Management";
                case "PROJECT_MANAGEMENT": return "Project Management";
                case "JOB_MANAGEMENT": return "Job Management";
                case "NODE_MANAGEMENT": return "Node Management";
                case "APPROVAL_MANAGEMENT": return "Approval Management";
                case "MODEL_MANAGEMENT": return "Model Management";
                case "DATA_MANAGEMENT": return "Data Management";
                case "SYSTEM": return "System";
                default: return moduleKey;
            }
        }
    }
    
    // ==================== Utility Methods ====================
    
    private void asyncWriteWithRetry(LogWriter writer, Runnable retryAction, String logType) {
        CompletableFuture.runAsync(() -> {
            try {
                writer.write();
            } catch (Exception e) {
                log.error("Failed to write {}: {}", logType, e.getMessage(), e);
                retryAction.run();
            }
        });
    }
    
    private void retryWrite(LogWriter writer, String logType) {
        retryWrite(writer, logType, 0);
    }
    
    private void retryWrite(LogWriter writer, String logType, int retryCount) {
        if (retryCount >= taskLogConfig.getRetryMaxAttempts()) {
            log.error("Max retry attempts reached, giving up writing {}", logType);
            return;
        }
        
        CompletableFuture.runAsync(() -> {
            try {
                Thread.sleep(taskLogConfig.getRetryInitialInterval() * (1L << retryCount));
                writer.write();
            } catch (Exception e) {
                log.warn("Retry #{} failed for {}: {}", retryCount + 1, logType, e.getMessage());
                retryWrite(writer, logType, retryCount + 1);
            }
        });
    }
    
    @SuppressWarnings("unchecked")
    private <T> T invokeMethod(Object obj, String methodName) {
        try {
            return (T) obj.getClass().getMethod(methodName).invoke(obj);
            } catch (Exception e) {
            throw new RuntimeException("Failed to invoke method: " + methodName, e);
        }
    }
    
    @SuppressWarnings("unchecked")
    private <T> T invokeMethod(Object obj, String methodName, Class<?> paramType, Object param) {
        try {
            return (T) obj.getClass().getMethod(methodName, paramType).invoke(obj, param);
        } catch (Exception e) {
            log.trace("Failed to invoke method: {}", methodName);
            return null;
        }
    }
    
    private String orEmpty(String value) {
        return value != null ? value : "";
    }
    
    private String orEmpty(String value, String defaultValue) {
        return (value != null && !value.isEmpty()) ? value : defaultValue;
    }
    
    private String orDefault(String value, String defaultValue) {
        return value != null ? value : defaultValue;
    }
    
    @FunctionalInterface
    private interface LogWriter {
        void write() throws Exception;
    }
}
