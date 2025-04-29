package org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi;

import lombok.*;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WriteSysLogRequest {
    private List<SysLogEntry> logEntries;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SysLogEntry {
        private String thread;
        private String level;
        private String logger;
        private String message;
    }
}
