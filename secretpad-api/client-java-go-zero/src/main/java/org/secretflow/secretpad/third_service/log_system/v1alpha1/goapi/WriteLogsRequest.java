package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public class WriteLogsRequest {
    // 定义一个内部类 LogEntry 来表示每一条日志的结构
    public static class LogEntry {

        @JsonProperty("thread")
        private String thread;

        @JsonProperty("level")
        private String level;

        @JsonProperty("logger")
        private String logger;

        @JsonProperty("message")
        private String message;

        @JsonProperty("tableId")  // 表名，指定将日志写入哪个表
        private int tableId;

        // 构造函数，便于快速创建日志条目对象
        public LogEntry(String thread, String level, String logger, String message, int tableId) {
            this.thread = thread;
            this.level = level;
            this.logger = logger;
            this.message = message;
            this.tableId = tableId;
        }

        // Getters and Setters
        public String getThread() {
            return thread;
        }

        public void setThread(String thread) {
            this.thread = thread;
        }

        public String getLevel() {
            return level;
        }

        public void setLevel(String level) {
            this.level = level;
        }

        public String getLogger() {
            return logger;
        }

        public void setLogger(String logger) {
            this.logger = logger;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }

        public int getTableId() {
            return tableId;
        }

        public void setTableId(int tableId) {
            this.tableId = tableId;
        }
    }
    public static final int SYSLOG_ID = 1;
    public static final int ADMINLOG_ID = 2;

    @JsonProperty("logEntries")
    private List<LogEntry> logEntries;  // 批量日志条目

    public List<LogEntry> getLogEntries() {
        return logEntries;
    }

    public void setLogEntries(List<LogEntry> logEntries) {
        this.logEntries = logEntries;
    }
}
