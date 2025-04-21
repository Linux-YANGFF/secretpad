package org.secretflow.secretpad.service;

import org.secretflow.secretpad.service.model.fi.CreateFiProjectJobRequest;
import org.secretflow.secretpad.service.model.fi.CreateFiProjectJobVO;

/**
 * 联合预测任务服务接口
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
public interface FiProjectJobService {

    /**
     * 创建联合预测任务(带列配置)
     *
     * @param projectId 项目ID
     * @param name 任务名称
     * @param desc 任务描述
     * @param initiatorTableId 发起方数据表ID
     * @param initiatorModel 发起方模型
     * @param partnerNodeId 合作方节点ID
     * @param partnerTableId 合作方数据表ID
     * @param initiatorKeyColumns 发起方键列
     * @param partnerKeyColumns 参与方键列
     * @param templateId 模板ID（可选）
     * @return 创建的任务信息
     */
    CreateFiProjectJobVO createJob(CreateFiProjectJobRequest request);

} 