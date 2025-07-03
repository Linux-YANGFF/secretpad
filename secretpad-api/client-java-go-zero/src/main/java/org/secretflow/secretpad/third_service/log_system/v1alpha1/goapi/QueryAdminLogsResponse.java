package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import lombok.*;
import java.util.List;
import java.util.ArrayList;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QueryAdminLogsResponse {

    private Status status; // Re-use Status from old GetLogsResponse or define new
    private AdminLogData data;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminLogData {
        @Builder.Default
        private List<AdminLogEntry> logs = new ArrayList<>();
        @Builder.Default
        private int totalCount = 0;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminLogEntry { // Mirrors gRPC AdminLogEntry
        private long id;
        private String timestamp;
        private String thread;
        private String level;
        private String logger;
        private String message;
        private String userId;
        private String operationType;
        private String resultStatus;
        private String clientIp;
        private String module;
        private String requestPath;
        private String requestParams;
        private String responseData;
        private String sessionId;
        // Removed userAgent, tenantId, dataDiff based on user request
    }
     @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
     public static class Status { // Example Status class
         private int code;
         private String msg;
     }
    // Helper methods for success/error
    public static QueryAdminLogsResponse success(AdminLogData data) {
         return QueryAdminLogsResponse.builder()
                 .status(new Status(0, "success"))
                 .data(data)
                 .build();
     }

    public static QueryAdminLogsResponse error(int code, String msg) {
        return QueryAdminLogsResponse.builder()
                .status(new Status(code, msg))
                .data(null) // Or an empty data object
                .build();
    }
}
