package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotBlank;

/**
 * 获取PSI任务日志请求
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class GetPsiJobLogsRequest {
    
    /**
     * PSI任务ID
     */
    @NotBlank(message = "jobId不能为空")
    private String jobId;
    
    /**
     * 操作节点ID
     */
    @NotBlank(message = "nodeId不能为空")
    private String nodeId;
} 