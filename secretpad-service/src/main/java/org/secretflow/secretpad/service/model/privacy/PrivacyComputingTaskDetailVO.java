package org.secretflow.secretpad.service.model.privacy;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PrivacyComputingTaskDetailVO {
    private String jobId;
    private String taskType;
    private Object taskDetail; // PSI详情或FI详情
}