package org.secretflow.secretpad.service.model.privacy;

import lombok.*;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PrivacyComputingTaskListVO {
    private List<TaskItemVO> tasks;
    private long total;
    
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TaskItemVO {
        private String jobId;
        private String taskName;
        private String taskType; // PSI, FI
        private String ownerId;
        private String ownerName;
        private String status;
        private String createTime;
        private String description;
    }
}