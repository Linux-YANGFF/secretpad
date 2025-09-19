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
     * 等待在线推理服务就绪
     * 
     * @param servingId 服务ID
     */
    boolean waitForServingReady(String servingId);
    
    /**
     * 删除在线推理服务
     * 
     * @param servingId 服务ID
     */
    void deleteServing(String servingId);

    /**
     * Execute stream prediction
     *
     * @param servingId serving id
     * @param projectId project id
     * @param initiatorNodeId initiator node id
     * @param inputFilePath input file path
     * @param inputColumnName input column name
     * @param outputResultColumn output result column name
     */
    void executeStreamPrediction(String servingId, String projectId, String initiatorNodeId,
                                String inputFilePath, String inputColumnName,
                                String outputResultColumn);
    
    /**
     * 流式执行预测并提供状态通知
     * 
     * @param servingId 服务ID
     * @param initiatorNodeId 发起方节点ID
     * @param inputFilePath 输入文件路径
     * @param inputColumnName 输入列名
     * @param outputFilePath 输出文件路径
     * @param outputResultColumn 输出结果列名
     */
    void executeStreamPredictionWithStatusNotification(String servingId, String projectId, String initiatorNodeId,
                                                      String inputFilePath, String inputColumnName,
                                                      String outputResultColumn);

}