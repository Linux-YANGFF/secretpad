package org.secretflow.secretpad.service.model.psi;

import org.secretflow.secretpad.common.constant.PsiJobConstants;
import lombok.*;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Create psi job request
 *
 * @author yangfangfan
 * @date 2025/03/09
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CreatePsiJobRequest {
    /**
     * 任务名称
     */
    @Schema(description = "job name")
    @NotBlank(message = "任务名称不能为空")
    private String name;
    
    /**
     * 任务描述
     */
    @Schema(description = "description")
    private String description;
    
    /**
     * 发起方节点ID
     */
    @Schema(description = "initiator node id")
    @NotBlank(message = "发起方节点ID不能为空")
    private String initiatorNodeId;
    
    /**
     * 参与方节点ID
     */
    @Schema(description = "partner node id")
    @NotBlank(message = "参与方节点ID不能为空")
    private String partnerNodeId;
    
    /**
     * 发起方数据表ID
     */
    @Schema(description = "initiator datatable id")
    @NotBlank(message = "发起方数据表ID不能为空")
    private String initiatorDatatableId;
    
    /**
     * 参与方数据表ID
     */
    @Schema(description = "partner datatable id")
    @NotBlank(message = "参与方数据表ID不能为空")
    private String partnerDatatableId;
    
    /**
     * 节点信息
     */
    @Schema(description = "node info")
    @NotNull(message = "节点信息不能为空")
    private PsiNodeInfo nodeInfo;
    
    /**
     * 接收方列表
     */
    @Schema(description = "receiver parties")
    @NotNull(message = "接收方列表不能为空")
    private List<String> receiverParties;
}
