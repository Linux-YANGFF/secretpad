package org.secretflow.secretpad.service.model.privacy;

import lombok.*;
import jakarta.validation.constraints.NotBlank;

@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class PrivacyComputingTaskDetailRequest {

    @NotBlank
    private String jobId;

    @NotBlank
    private String taskType; // PSI, FI
}