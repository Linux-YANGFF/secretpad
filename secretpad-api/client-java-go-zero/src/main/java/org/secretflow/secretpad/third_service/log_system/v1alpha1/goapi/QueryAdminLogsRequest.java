package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.*;

/**
 * 查询管理员日志请求
 * 
 * @author yangfangfan
 * @date 2025/04/27
 */



@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QueryAdminLogsRequest {
    /**
     * 页码
     */
    @JsonProperty("page")
    @Builder.Default
    private int page = 1;
    /**
     * 每页条数
     */
    @JsonProperty("pageSize")
    @Builder.Default
    private int pageSize = 10;
    /**
     * 日志级别
     */
    @JsonProperty("level")
    private String level;
    /**
     * 线程
     */
    @JsonProperty("thread")
    private String thread;

    /**
     * 用户ID
     */
    @JsonProperty("userId")
    private String userId;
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
     * 日期范围
     */
    @JsonProperty("dateRange")
    private String dateRange;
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
     * 会话ID
     */
    @JsonProperty("sessionId")
    private String sessionId;
}
