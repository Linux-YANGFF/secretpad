package org.secretflow.secretpad.service.log;

import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.common.i18n.MessageResolver;
import org.secretflow.secretpad.service.configuration.TaskLogConfig;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteAdminLogRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteSysLogRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.service.LogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.annotation.Resource;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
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
    
    @Resource
    private MessageResolver messageResolver;
    
    /**
     * 写入INFO级别日志
     * 
     * @param thread 线程标识
     * @param logger 日志来源
     * @param message 日志消息
     */
    public void info(String thread, String logger, String message) {
        writeSysLog(thread, "info", logger, message);
    }
    
    /**
     * 写入INFO级别日志 - 系统管理日志 (带管理日志参数的版本)
     * 
     * @param loggerName 日志记录器名称
     * @param messageKey 消息键
     * @param params 管理日志参数
     * @param args 消息参数
     */
    public void adminLog(String loggerName, String messageKey, AdminLogParams params, Object... args) {
        String[] stringArgs = Arrays.stream(args).map(String::valueOf).toArray(String[]::new);
        String message = messageResolver.getMessage(LocaleContextHolder.getLocale(), messageKey, stringArgs);
        
        // 自动填充请求路径和客户端IP
        enrichRequestInfo(params);
        
        // 写入管理日志，添加完整字段
        writeEnhancedAdminLog(Thread.currentThread().getName(), "info", loggerName, message, params);
    }
    
    /**
     * 自动填充请求路径和客户端IP
     * 使用Spring的RequestContextHolder获取请求信息，但不直接依赖Servlet API
     * 
     * @param params 管理日志参数对象
     */
    private void enrichRequestInfo(AdminLogParams params) {
        try {
            // 尝试获取当前请求属性
            Object requestAttributes = RequestContextHolder.getRequestAttributes();
            
            if (requestAttributes != null) {
                // 请求路径为空时，尝试获取
                if (params.getRequestPath() == null || params.getRequestPath().isEmpty()) {
                    // 通过反射安全地获取请求URI
                    String requestURI = getRequestUriSafely(requestAttributes);
                    if (requestURI != null && !requestURI.isEmpty()) {
                        params.setRequestPath(requestURI);
                    }
                }
                
                // 客户端IP为空时，尝试获取
                if (params.getClientIp() == null || params.getClientIp().isEmpty()) {
                    // 通过反射安全地获取客户端IP
                    String clientIp = getClientIpSafely(requestAttributes);
                    if (clientIp != null && !clientIp.isEmpty()) {
                        params.setClientIp(clientIp);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("从请求上下文中获取信息时出现异常: {}", e.getMessage());
            // 继续处理，不影响正常日志记录
        }
    }
    
    /**
     * 通过反射安全地获取请求URI
     */
    private String getRequestUriSafely(Object requestAttributes) {
        try {
            // 通过反射调用getRequest()方法
            java.lang.reflect.Method getRequestMethod = requestAttributes.getClass().getMethod("getRequest");
            Object request = getRequestMethod.invoke(requestAttributes);
            
            // 通过反射调用getRequestURI()方法
            java.lang.reflect.Method getRequestURIMethod = request.getClass().getMethod("getRequestURI");
            return (String) getRequestURIMethod.invoke(request);
        } catch (Exception e) {
            log.debug("获取请求URI时出现异常: {}", e.getMessage());
            return "";
        }
    }
    
    /**
     * 通过反射安全地获取客户端IP
     */
    private String getClientIpSafely(Object requestAttributes) {
        try {
            // 获取请求对象
            java.lang.reflect.Method getRequestMethod = requestAttributes.getClass().getMethod("getRequest");
            Object request = getRequestMethod.invoke(requestAttributes);
            
            // 尝试从各种HTTP头中获取IP
            String ip = getHeaderSafely(request, "X-Forwarded-For");
            
            if (isInvalidIp(ip)) {
                ip = getHeaderSafely(request, "Proxy-Client-IP");
            }
            
            if (isInvalidIp(ip)) {
                ip = getHeaderSafely(request, "WL-Proxy-Client-IP");
            }
            
            if (isInvalidIp(ip)) {
                ip = getHeaderSafely(request, "HTTP_CLIENT_IP");
            }
            
            if (isInvalidIp(ip)) {
                ip = getHeaderSafely(request, "HTTP_X_FORWARDED_FOR");
            }
            
            if (isInvalidIp(ip)) {
                ip = getHeaderSafely(request, "X-Real-IP");
            }
            
            // 如果上述都没有，则使用RemoteAddr
            if (isInvalidIp(ip)) {
                java.lang.reflect.Method getRemoteAddrMethod = request.getClass().getMethod("getRemoteAddr");
                ip = (String) getRemoteAddrMethod.invoke(request);
            }
            
            // 处理X-Forwarded-For中可能有多个IP的情况
            if (ip != null && ip.contains(",")) {
                String[] ips = ip.split(",");
                for (String candidateIp : ips) {
                    if (!isInvalidIp(candidateIp)) {
                        ip = candidateIp.trim();
                        break;
                    }
                }
            }
            
            return ip;
        } catch (Exception e) {
            log.debug("获取客户端IP时出现异常: {}", e.getMessage());
            return "unknown";
        }
    }
    
    /**
     * 通过反射安全地获取HTTP头
     */
    private String getHeaderSafely(Object request, String headerName) {
        try {
            java.lang.reflect.Method getHeaderMethod = request.getClass().getMethod("getHeader", String.class);
            return (String) getHeaderMethod.invoke(request, headerName);
        } catch (Exception e) {
            log.trace("获取HTTP头{}时出现异常: {}", headerName, e.getMessage());
            return null;
        }
    }
    
    /**
     * 判断IP是否无效
     */
    private boolean isInvalidIp(String ip) {
        return ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip);
    }
    
    /**
     * 写入WARN级别日志
     */
    public void warn(String thread, String logger, String message) {
        writeSysLog(thread, "warn", logger, message);
    }
    
    /**
     * 写入ERROR级别日志
     */
    public void error(String thread, String logger, String message) {
        writeSysLog(thread, "error", logger, message);
    }
    
    /**
     * 写入ERROR级别日志 - 包含异常信息
     */
    public void error(String thread, String logger, String message, Throwable throwable) {
        JsonObject content = new JsonObject();
        content.addProperty("message", message);
        content.addProperty("exception", throwable.getMessage());
        content.addProperty("stackTrace", getStackTraceAsString(throwable));
        
        writeSysLog(thread, "error", logger, content.toString());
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
        
        writeSysLog(thread, logLevel, "JobStatusTracker", logContent.toString());
    }
    
    /**
     * 写入系统日志
     */
    private void writeSysLog(String thread, String level, String logger, String message) {
        // 创建系统日志条目
        WriteSysLogRequest.SysLogEntry logEntry = WriteSysLogRequest.SysLogEntry.builder()
                .thread(thread)
                .level(level)
                .logger(logger)
                .message(message)
                .build();
        
        WriteSysLogRequest request = new WriteSysLogRequest();
        request.setLogEntries(Collections.singletonList(logEntry));
        
        // 异步写入
        CompletableFuture.runAsync(() -> {
            try {
                logService.writeSysLogs(request);
            } catch (Exception e) {
                log.error("异步写入系统日志失败: thread={}, logger={}, error={}", 
                        thread, logger, e.getMessage(), e);
                
                // 重试
                retryWriteSysLogs(request, 0);
            }
        });
    }
    
    /**
     * 写入管理日志
     */
    private void writeAdminLog(String thread, String level, String logger, String message) {
        // 创建管理日志条目
        WriteAdminLogRequest.AdminLogEntry logEntry = WriteAdminLogRequest.AdminLogEntry.builder()
                .thread(thread)
                .level(level)
                .logger(logger)
                .message(message)
                .build();
        
        WriteAdminLogRequest request = new WriteAdminLogRequest();
        request.setLogEntries(Collections.singletonList(logEntry));
        
        // 异步写入
        CompletableFuture.runAsync(() -> {
            try {
                logService.writeAdminLogs(request);
            } catch (Exception e) {
                log.error("异步写入管理日志失败: thread={}, logger={}, error={}", 
                        thread, logger, e.getMessage(), e);
                
                // 重试
                retryWriteAdminLogs(request, 0);
            }
        });
    }
    
    /**
     * 写入增强的管理日志 - 带有完整字段
     */
    private void writeEnhancedAdminLog(String thread, String level, String logger, String message, AdminLogParams params) {
        // 创建管理日志条目，附带所有字段
        WriteAdminLogRequest.AdminLogEntry logEntry = WriteAdminLogRequest.AdminLogEntry.builder()
                .thread(thread)
                .level(level)
                .logger(logger)
                .message(message)
                .operationType(params.getOperationType())
                .resultStatus(params.getResultStatus())
                .clientIp(params.getClientIp())
                .module(params.getModule())
                .requestPath(params.getRequestPath())
                .requestParams(params.getRequestParams())
                .sessionId(params.getSessionId())
                .build();
        
        WriteAdminLogRequest request = new WriteAdminLogRequest();
        request.setLogEntries(Collections.singletonList(logEntry));
        
        // 异步写入
        CompletableFuture.runAsync(() -> {
            try {
                logService.writeAdminLogs(request);
            } catch (Exception e) {
                log.error("异步写入增强管理日志失败: thread={}, logger={}, error={}", 
                        thread, logger, e.getMessage(), e);
                
                // 重试
                retryWriteAdminLogs(request, 0);
            }
        });
    }
    
    /**
     * 重试写入系统日志
     */
    private void retryWriteSysLogs(WriteSysLogRequest request, int retryCount) {
        if (retryCount >= taskLogConfig.getRetryMaxAttempts()) {
            log.error("达到最大重试次数，放弃写入系统日志");
            return;
        }
        
        CompletableFuture.runAsync(() -> {
            try {
                // 指数退避
                Thread.sleep(taskLogConfig.getRetryInitialInterval() * (1L << retryCount));
                logService.writeSysLogs(request);
            } catch (Exception e) {
                log.warn("写入系统日志重试 #{} 失败: {}", retryCount + 1, e.getMessage());
                retryWriteSysLogs(request, retryCount + 1);
            }
        });
    }
    
    /**
     * 重试写入管理日志
     */
    private void retryWriteAdminLogs(WriteAdminLogRequest request, int retryCount) {
        if (retryCount >= taskLogConfig.getRetryMaxAttempts()) {
            log.error("达到最大重试次数，放弃写入管理日志");
            return;
        }
        
        CompletableFuture.runAsync(() -> {
            try {
                // 指数退避
                Thread.sleep(taskLogConfig.getRetryInitialInterval() * (1L << retryCount));
                logService.writeAdminLogs(request);
            } catch (Exception e) {
                log.warn("写入管理日志重试 #{} 失败: {}", retryCount + 1, e.getMessage());
                retryWriteAdminLogs(request, retryCount + 1);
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