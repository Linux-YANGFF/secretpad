package org.secretflow.secretpad.service;

import org.secretflow.secretpad.service.model.serving.ServingStatusVO;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;

import java.util.List;
import java.util.Map;

/**
 * 联合预测服务接口
 * 负责处理联合预测模型在线推理相关的服务
 * 
 * @author yangfangfan
 * @date 2025/04/09
 */
public interface FiServingService {
    
    /**
     * 创建在线推理服务
     * 
     * @param projectId 项目ID
     * @param modelId 模型ID
     * @param jobId 任务ID
     * @param partyConfigs 参与方配置
     * @return 服务ID
     */
    String createServing(String projectId, String modelId, String jobId,
                      List<PredictModelServingRequest.PartyConfig> partyConfigs);
    
    /**
     * 查询在线推理服务状态
     * 
     * @param servingId 服务ID
     * @return 服务状态
     */
    ServingStatusVO queryServingStatus(String servingId);
    
    /**
     * 执行在线推理
     * 
     * @param servingId 服务ID
     * @param initiatorNodeId 发起方节点ID
     * @param queryData 查询数据
     * @param joinId 连接ID字段
     * @param resultName 结果名称
     * @return 预测结果
     */
    Map<String, List<String>> executePrediction(String servingId, String initiatorNodeId, 
                                               List<String> queryData, String joinId, String resultName);
    
    /**
     * 删除在线推理服务
     * 
     * @param servingId 服务ID
     */
    void deleteServing(String servingId);

    /**
     * 流式执行预测
     */
    void executeStreamPrediction(String servingId, String initiatorNodeId,
                                       String inputFilePath, String inputColumnName,
                                       String outputFilePath,
                                       String outputJoinIdColumn,
                                       String outputResultColumn);
} 