package org.secretflow.secretpad.service.model.privacy;

import lombok.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Min;

@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class PrivacyComputingTaskListRequest {
    @NotBlank
    private String projectId;

    @NotNull
    @Min(1)
    private Integer page = 1;

    @NotNull
    @Min(10)
    private Integer pageSize = 10;
    
    private String taskName;
    private String taskType; // PSI, FI
    private String status;
}