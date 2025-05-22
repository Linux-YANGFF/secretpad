package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import lombok.*;
import java.util.List;
import java.util.ArrayList;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 系统日志写入请求，对应proto文件中的WriteSysLogRequest
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WriteSysLogRequest {
    
    /**
     * 批量日志条目，对应proto中的repeated SysLogEntry log_entries
     */
    @JsonProperty("log_entries")
    @Builder.Default
    private List<SysLogEntry> logEntries = new ArrayList<>();

    /**
     * 系统日志条目，对应proto中的SysLogEntry消息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SysLogEntry {
        /**
         * 线程
         */
        @JsonProperty("thread")
        private String thread;
        
        /**
         * 日志级别
         */
        @JsonProperty("level")
        private String level;
        
        /**
         * 日志记录器
         */
        @JsonProperty("logger")
        private String logger;
        
        /**
         * 日志消息
         */
        @JsonProperty("message")
        private String message;
        
        /**
         * 用户ID
         */
        @JsonProperty("userId")
        private String userId;
        
        /**
         * 事件类型
         */
        @JsonProperty("event_type")
        private String eventType;
        
        /**
         * 错误代码
         */
        @JsonProperty("error_code")
        private String errorCode;
        
        /**
         * 客户端IP
         */
        @JsonProperty("client_ip")
        private String clientIp;
        
        /**
         * 请求路径
         */
        @JsonProperty("request_path")
        private String requestPath;
        
        /**
         * 堆栈跟踪
         */
        @JsonProperty("stack_trace")
        private String stackTrace;
        
        /**
         * 服务名称
         */
        @JsonProperty("service_name")
        private String serviceName;
        
        /**
         * 主机信息
         */
        @JsonProperty("host_info")
        private String hostInfo;
        
        /**
         * 链路追踪ID
         */
        @JsonProperty("trace_id")
        private String traceId;
        
        /**
         * 资源使用情况
         */
        @JsonProperty("resource_usage")
        private String resourceUsage;
    }
}
