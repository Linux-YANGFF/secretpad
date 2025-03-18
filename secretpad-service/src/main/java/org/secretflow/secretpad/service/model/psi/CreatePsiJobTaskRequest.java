package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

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
     * 发起方节点ID
     */
    private String initiatorNodeId;
    
    /**
     * 参与方节点ID
     */
    private String partnerNodeId;
    
    /**
     * 发起方数据表ID
     */
    private String initiatorDatatableId;
    
    /**
     * 参与方数据表ID
     */
    private String partnerDatatableId;
    
    /**
     * 接收方列表（JSON数组）
     */
    private String receiverParties;
    
    /**
     * PSI节点定义信息
     */
    private PsiNodeInfo nodeInfo;
}