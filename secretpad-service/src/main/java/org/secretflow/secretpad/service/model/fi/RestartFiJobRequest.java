package org.secretflow.secretpad.service.model.fi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import jakarta.validation.constraints.NotBlank;

/**
 * 重新运行联合预测任务请求
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RestartFiJobRequest {
    
    /**
     * 联合预测任务ID
     */
    @NotBlank(message = "jobId不能为空")
    private String jobId;
    
    /**
     * 操作节点ID
     */
    @NotBlank(message = "nodeId不能为空")
    private String nodeId;

    private String name;
}