package org.secretflow.secretpad.service.model.psi;

import org.secretflow.secretpad.common.constant.PsiJobConstants;
import lombok.*;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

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
     * 项目ID
     */
    @Schema(description = "project id")
    @NotBlank(message = "项目ID不能为空")
    private String projectId;

    /**
     * 任务创建者ID
     */
    @Schema(description = "owner id")
    @NotBlank(message = "任务创建者ID不能为空")
    private String ownerId;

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
     * 参与方配置信息
     * Map格式：key为节点ID，value为数据表ID
     */
    @Schema(description = "parties configuration: nodeId -> tableId")
    @NotNull(message = "参与方配置不能为空")
    private Map<String, String> parties;
    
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

    /**
     * Domain data id
     */
    @Schema(description = "domain data id")
    private String domainDataId;/**

     * Domain data id
     */
    @Schema(description = "rerun flag")
    private Integer rerunFlag = 0;
}