package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import lombok.*;
import java.util.List;
import java.util.ArrayList;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuerySysLogsResponse {

    private Status status;
    private SysLogData data;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SysLogData {
        @Builder.Default
        private List<SysLogEntry> logs = new ArrayList<>();
        @Builder.Default
        private int totalCount = 0;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SysLogEntry {
        private long id;
        private String timestamp;
        private String thread;
        private String level;
        private String logger;
        private String message;
        private String userId;
    }
     @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
     public static class Status {
         private int code;
         private String msg;
     }

     public static QuerySysLogsResponse success(SysLogData data) {
         return QuerySysLogsResponse.builder()
                 .status(new Status(0, "success"))
                 .data(data)
                 .build();
     }

    public static QuerySysLogsResponse error(int code, String msg) {
        return QuerySysLogsResponse.builder()
                .status(new Status(code, msg))
                .data(null) 
                .build();
    }
}
