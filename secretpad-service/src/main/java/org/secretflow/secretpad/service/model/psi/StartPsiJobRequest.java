package org.secretflow.secretpad.service.model.psi;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Getter
@Setter
@ToString
public class StartPsiJobRequest {
    /**
     * 任务ID
     */
    @Schema(description = "job id")
    @NotBlank(message = "任务ID不能为空")
    private String jobId;

    /**
     * 任务名称
     */
    @Schema(description = "job name")
    private String jobName;

    /**
     * 节点ID
     */
    @Schema(description = "node id")
    @NotBlank(message = "节点ID不能为空")
    private String nodeId;
        
}
