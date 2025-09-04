package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePsiJobTaskRequest {
    /**
     * 任务名称
     */
    private String name;
    
    /**
     * 任务描述
     */
    private String description;
    
    /**
     * 参与方信息（JSON格式：{"nodeId1":"tableId1","nodeId2":"tableId2"}）
     */
    private String parties;
    
    /**
     * 接收方列表（JSON数组）
     */
    private String receiverParties;
    
    /**
     * PSI节点定义信息
     */
    private PsiNodeInfo nodeInfo;
}