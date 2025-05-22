package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import lombok.*;
import com.fasterxml.jackson.annotation.JsonProperty;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuerySysLogsRequest {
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
     * 用户ID/节点ID - 用于过滤特定节点的日志
     */
    @JsonProperty("userId")
    private String userId;
}
