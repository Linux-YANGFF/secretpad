package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import lombok.*;
import java.util.List;
import java.util.ArrayList;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 管理日志写入请求，对应proto文件中的WriteAdminLogRequest
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WriteAdminLogRequest {
    
    /**
     * 批量日志条目，对应proto中的 repeated AdminLogEntry log_entries
     */
    @JsonProperty("log_entries")
    @Builder.Default
    private List<AdminLogEntry> logEntries = new ArrayList<>();

    /**
     * 管理日志条目，对应proto中的AdminLogEntry消息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminLogEntry {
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
         * 操作类型
         */
        @JsonProperty("operation_type")
        private String operationType;
        
        /**
         * 结果状态
         */
        @JsonProperty("result_status")
        private String resultStatus;
        
        /**
         * 客户端IP
         */
        @JsonProperty("client_ip")
        private String clientIp;
        
        /**
         * 模块
         */
        @JsonProperty("module")
        private String module;
        
        /**
         * 请求路径
         */
        @JsonProperty("request_path")
        private String requestPath;
        
        /**
         * 请求参数
         */
        @JsonProperty("request_params")
        private String requestParams;
        
        /**
         * 响应数据
         */
        @JsonProperty("response_data")
        private String responseData;
        
        /**
         * 会话ID
         */
        @JsonProperty("session_id")
        private String sessionId;
    }
}
