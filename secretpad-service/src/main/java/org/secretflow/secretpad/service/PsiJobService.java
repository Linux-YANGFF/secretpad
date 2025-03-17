package org.secretflow.secretpad.service;

import org.secretflow.secretpad.service.model.psi.CreatePsiJobRequest;
import org.secretflow.secretpad.service.model.psi.CreatePsiJobVO;

/**
 * PSI任务服务接口
 */
public interface PsiJobService {
    
    /**
     * 创建PSI任务  
     * @param request 创建请求
     * @return 任务ID
     */
    CreatePsiJobVO createPsiJob(CreatePsiJobRequest request);
} 