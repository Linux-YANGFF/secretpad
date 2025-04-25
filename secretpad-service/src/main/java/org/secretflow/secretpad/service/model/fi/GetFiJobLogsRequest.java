package org.secretflow.secretpad.service.model.fi;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import jakarta.validation.constraints.NotBlank;

/**
 * 获取联合预测任务日志请求
 *
 * @author yangfangfan
 * @date 2025/04/27
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class GetFiJobLogsRequest {
    
    /**
     * 联合预测任务ID
     */
    @NotBlank(message = "jobId不能为空")
    @Schema(description = "任务ID")
    private String jobId;
    
    /**
     * 操作节点ID
     */
    @NotBlank(message = "nodeId不能为空")
    @Schema(description = "节点ID")
    private String nodeId;
}
