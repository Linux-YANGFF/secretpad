package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import com.fasterxml.jackson.annotation.JsonProperty;

public class GetLogsRequest {

    @JsonProperty("page")
    private int page = 1;

    @JsonProperty("pageSize")
    private int pageSize = 10;

    @JsonProperty("level")
    private String level;

    @JsonProperty("thread")
    private String thread;

    @JsonProperty("logger")
    private String logger;

    @JsonProperty("message")
    private String message;

    @JsonProperty("tableId")
    private int tableId;

    @JsonProperty("dateRange") // 新增日期参数
    private String dateRange;

    @JsonProperty("userId")
    private String userId;

    // Getters and Setters
    public int getPage() {
        return page;
    }

    public void setPage(final int page) {
        this.page = page;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(final int pageSize) {
        this.pageSize = pageSize;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(final String level) {
        this.level = level;
    }

    public String getThread() {
        return thread;
    }

    public void setThread(final String thread) {
        this.thread = thread;
    }

    public String getLogger() {
        return logger;
    }

    public void setLogger(final String logger) {
        this.logger = logger;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(final String message) {
        this.message = message;
    }

    public int getTableId() {
        return tableId;
    }

    public void setTableId(final int tableId) {
        this.tableId = tableId;
    }

    public String getDateRange() {
        return dateRange;
    }

    public void setDateRange(final String dateRange) {
        this.dateRange = dateRange;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(final String userId) {
        this.userId = userId;
    }
}
