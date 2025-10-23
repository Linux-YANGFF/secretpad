package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotBlank;

/**
 * 继续PSI任务请求
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RestartPsiJobRequest {
    
    /**
     * PSI任务ID
     */
    @NotBlank(message = "jobId不能为空")
    private String jobId;

    /**
     * 项目ID
     */
    @NotBlank(message = "projectId不能为空")
    private String projectId;

    /**
     * 操作节点ID
     */
    @NotBlank(message = "nodeId不能为空")
    private String nodeId;

    /**
     * 任务名称
     */
    private String name;
} 