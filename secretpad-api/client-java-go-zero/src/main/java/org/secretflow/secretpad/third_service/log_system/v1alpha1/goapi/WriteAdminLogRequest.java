package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import lombok.*;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonProperty;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WriteAdminLogRequest {
    private List<AdminLogEntry> logEntries;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminLogEntry {
        /**
         * 时间戳
         */
        @JsonProperty("timestamp")
        private String timestamp;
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
         * 操作类型
         */
        @JsonProperty("operationType")
        private String operationType;
        /**
         * 结果状态
         */
        @JsonProperty("resultStatus")
        private String resultStatus;
        /**
         * 客户端IP
         */
        @JsonProperty("clientIp")
        private String clientIp;
        /**
         * 模块
         */
        @JsonProperty("module")
        private String module;
        /**
         * 请求路径
         */
        @JsonProperty("requestPath")
        private String requestPath;
        /**
         * 请求参数
         */
        @JsonProperty("requestParams")
        private String requestParams;
        /**
         * 响应数据
         */
        @JsonProperty("responseData")
        private String responseData;
        /**
         * 会话ID
         */
        @JsonProperty("sessionId")
        private String sessionId;
    }
}
