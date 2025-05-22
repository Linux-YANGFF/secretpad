package org.secretflow.secretpad.service.model.common;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class GetJobDetailLogRequest {
    @NotBlank(message = "jobId不能为空")
    private String jobId;
    
    private String nodeId;
}