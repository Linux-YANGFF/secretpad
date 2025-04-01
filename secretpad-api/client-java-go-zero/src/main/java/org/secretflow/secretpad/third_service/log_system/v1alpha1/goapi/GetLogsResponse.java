package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
@ToString
public class GetLogsResponse {

    @Setter
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @ToString
    public static class Status {
        private int code;    // 状态码
        private String msg;  // 状态消息

        public int getCode() {
            return code;
        }

        public String getMsg() {
            return msg;
        }
    }
    @Setter
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @ToString
    public static class Data {
        private List<LogEntry> logs = new ArrayList<>();  // 日志条目列表
        private int totalCount;       // 日志总数

        public List<LogEntry> getLogs() {
            if (logs == null) {
                logs = new ArrayList<>();  // 确保不会返回 null
            }
            return logs;
        }

        public void setLogs(final List<LogEntry> logs) {
            this.logs = logs;
        }

        public int getTotalCount() {
            return totalCount;
        }
    }

    @Setter
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @ToString
    public static class LogEntry {
        private String timestamp;
        private String thread;
        private String level;
        private String logger;
        private String message;
        private int tableId;
        private String userId;
    }

    /**
     * 构建成功的响应
     * 
     * @param data 响应数据
     * @return 成功的响应对象
     */
    public static GetLogsResponse success(final Data data) {
        return new GetLogsResponse(new Status(0, "success"), data);
    }

    /**
     * 构建失败的响应
     * 
     * @param code 错误码
     * @param msg  错误消息
     * @return 失败的响应对象
     */
    public static GetLogsResponse error(final int code, final String msg) {
        return new GetLogsResponse(new Status(code, msg), null);
    }

    private Status status;  // 状态信息

    private Data data;         // 数据内容
}
