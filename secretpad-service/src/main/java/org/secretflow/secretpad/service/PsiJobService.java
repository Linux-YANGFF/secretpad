package org.secretflow.secretpad.service;

import org.secretflow.secretpad.service.model.psi.CreatePsiJobRequest;
import org.secretflow.secretpad.service.model.psi.CreatePsiJobVO;
import org.secretflow.secretpad.service.model.graph.StartCommonJobVO;
import org.secretflow.secretpad.service.model.psi.StartPsiJobRequest;
import org.secretflow.secretpad.service.model.psi.PsiJobListVO;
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

    /**
     * 开始PSI任务
     * @param request 开始请求
     * @return 是否成功
     */
    StartCommonJobVO startPsiJob(StartPsiJobRequest request);

    /**
     * 获取PSI任务列表
     */
    PsiJobListVO listPsiJobs();
} 