package org.secretflow.secretpad.service.model.psi;

import org.secretflow.secretpad.service.model.common.JobConfig;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * PSI任务配置
 */
@Data
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class PsiJobConfig extends JobConfig {
    
    /**
     * PSI类型 (inner, left, etc.)
     */
    private String psiType;
    
    /**
     * 结果是否广播给所有参与方
     */
    private Boolean broadcastResult;
    
    /**
     * 角色 (sender/receiver)
     */
    private String role;
    
    /**
     * 从普通JobConfig转换为PSI特定配置
     */
    public static PsiJobConfig fromJobConfig(JobConfig config) {
        if (config == null) {
            return new PsiJobConfig();
        }
        
        PsiJobConfig psiConfig = new PsiJobConfig();
        psiConfig.setDatatableId(config.getDatatableId());
        psiConfig.setSelectedColumns(config.getSelectedColumns());
        psiConfig.setAdvancedParams(config.getAdvancedParams());
        
        // 设置PSI特定参数
        psiConfig.setPsiType(config.getStringParam("psiType", "inner"));
        psiConfig.setBroadcastResult(config.getBooleanParam("broadcastResult", false));
        psiConfig.setRole(config.getStringParam("role", ""));
        
        return psiConfig;
    }
}