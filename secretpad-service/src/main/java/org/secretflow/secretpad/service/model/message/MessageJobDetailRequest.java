package org.secretflow.secretpad.service.model.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotBlank;

/**
 * 消息任务详情请求
 * 
 * @author yangfangfan
 * @date 2025/06/16
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MessageJobDetailRequest {
    
    /**
     * 项目ID
     */
    @NotBlank(message = "项目ID不能为空")
    private String projectId;
    
    /**
     * 任务ID
     */
    @NotBlank(message = "任务ID不能为空")
    private String jobId;
    
    /**
     * 项目类型 PSI或FI
     */
    @NotBlank(message = "项目类型不能为空")
    private String projectType;
    
    /**
     * 所有者ID (节点ID)
     */
    @NotBlank(message = "所有者ID不能为空")
    private String ownerId;
} 