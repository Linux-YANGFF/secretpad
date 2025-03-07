package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import org.hibernate.validator.constraints.NotBlank;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePsiJobRequest {
    @NotBlank(message = "项目ID不能为空")
    private String projectId;
    
    @NotBlank(message = "任务名称不能为空")
    private String name;
    
    @NotBlank(message = "发起方节点ID不能为空")
    private String initiatorNodeId;
    
    @NotBlank(message = "参与方节点ID不能为空")
    private String partnerNodeId;
    
    private String description;
    
    // 发起方配置
    private PsiConfig initiatorConfig;
    
    // 参与方配置
    private PsiConfig partnerConfig;

    /**
     * 是否需要审批
     */
    @Builder.Default
    private Boolean needApproval = true;
}

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
class PsiConfig {
    // 数据表ID
    private String datatableId;
    
    // 选择的列
    private List<String> selectedColumns;
    
    // PSI类型 (inner, left, etc.)
    private String psiType;
    
    // 其他PSI参数
    private Map<String, String> advancedParams;
} 