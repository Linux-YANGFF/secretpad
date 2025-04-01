package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * PSI任务状态批量查询请求
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PsiJobStatusRequest {
    
    /**
     * PSI任务ID列表
     */
    @NotEmpty(message = "jobIds不能为空")
    private List<String> jobIds;
} 