package org.secretflow.secretpad.service;

import org.secretflow.secretpad.service.model.privacy.*;

public interface PrivacyComputingService {
    
    /**
     * 查询隐私计算任务列表
     *
     * @param request
     * @return
     */
    PrivacyComputingTaskListVO listTasks(PrivacyComputingTaskListRequest request);
    
    /**
     * 查询隐私计算任务详情
     *
     * @param request
     * @return
     */
    PrivacyComputingTaskDetailVO getTaskDetail(PrivacyComputingTaskDetailRequest request);
}
