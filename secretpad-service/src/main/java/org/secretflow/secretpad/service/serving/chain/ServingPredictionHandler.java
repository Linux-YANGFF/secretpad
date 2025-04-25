package org.secretflow.secretpad.service.serving.chain;

import org.secretflow.secretpad.common.errorcode.ServingErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;
import org.secretflow.secretpad.service.serving.context.ServingContextDTO;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.EnvService;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.nio.file.Paths;

/**
 * 服务预测处理器 - 负责执行预测
 *
 * @author yangfangfan
 * @date 2025/04/18
 */
@Slf4j
@Component
public class ServingPredictionHandler extends AbstractServingHandler {
    
    @Resource
    private FiServingService fiServingService;

    @Resource
    private EnvService envService;
    
    @Value("${secretpad.data.dir-path:/app/data/}")
    private String storeDir;
    
    @Override
    public void doHandler(ServingContextDTO context) {
        if (context == null || context.isError()) {
            return;
        }

        if (!envService.isCurrentNodeEnvironment(context.getInitiatorNodeId())) {
            log.info("当前节点不是发起方，跳过预测");
            // 继续处理链
            if (next != null) {
                next.doHandler(context);
            }

            return;
        }
        
        String servingId = context.getServingId();
        String initiatorNodeId = context.getInitiatorNodeId();
        String resultName = context.getResultName();
        
        try {
            // 获取连接ID字段名
            String joinId = getJoinId(context);
            
            // 获取输入文件路径
            String initiatorNodeFeatureFile = getNodeFeatureFileName(context.getPartyConfigs(), initiatorNodeId);
            if (!StringUtils.hasText(initiatorNodeFeatureFile)) {
                throw SecretpadException.of(ServingErrorCode.PARAM_ERROR, "未找到输入文件路径");
            }
            
            // 构建完整文件路径
            String filePath = Paths.get(storeDir, initiatorNodeId, initiatorNodeFeatureFile).toString();
            
            // 构建输出文件路径
            String outputFileName = DatatableConstants.FI_RESULT_TABLE_PREFIX + servingId + DatatableConstants.FI_RESULT_TABLE_SUFFIX;
            String outputFilePath = Paths.get(storeDir, initiatorNodeId, outputFileName).toString();
            log.info("预测输出文件: {}", outputFilePath);
            
            try {
                // 直接调用流式处理方法
                fiServingService.executeStreamPrediction(
                        servingId,
                        initiatorNodeId,
                        filePath,      // 输入文件路径
                        joinId,       // 输入文件中的列名
                        outputFilePath,     // 输出文件路径
                        joinId,       // 输出文件中的 Join ID 列名 (与输入相同)
                        resultName          // 输出文件中的结果列名
                );
                
                // 设置结果路径到上下文
                context.setResultFilePath(outputFilePath);
                
                log.info("流式预测执行成功: servingId={}, 输出文件={}", servingId, outputFilePath);
                
            } catch (Exception e) {
                log.error("执行联合预测失败: {}", e.getMessage(), e);
                
                // 设置错误信息
                context.setError(true);
                context.setErrorMessage("执行联合预测失败: " + e.getMessage());
                
                // 清理资源 - 删除服务
                try {
                    log.info("清理失败任务的Serving资源: servingId={}", servingId);
                    fiServingService.deleteServing(servingId);
                } catch (Exception cleanupEx) {
                    log.warn("清理Serving资源失败: servingId={}, error={}", servingId, cleanupEx.getMessage());
                }
                
                return; // 不继续处理链
            }
            
            // 继续处理链
            if (next != null) {
                next.doHandler(context);
            }
            
        } catch (Exception e) {
            log.error("执行联合预测失败: {}", e.getMessage(), e);
            
            // 设置错误信息
            context.setError(true);
            context.setErrorMessage("执行联合预测失败: " + e.getMessage());
            
            // 清理资源 - 删除服务
            try {
                log.info("清理失败任务的Serving资源: servingId={}", servingId);
                fiServingService.deleteServing(servingId);
            } catch (Exception cleanupEx) {
                log.warn("清理Serving资源失败: servingId={}, error={}", servingId, cleanupEx.getMessage());
            }
        }
    }
    
    /**
     * 获取连接ID字段名
     */
    private String getJoinId(ServingContextDTO context) {
        String initiatorNodeId = context.getInitiatorNodeId();
        
        // 从参与方配置中获取连接ID字段
        String joinId = getNodeJoinId(context.getPartyConfigs(), initiatorNodeId);
        
        if (!StringUtils.hasText(joinId)) {
            throw SecretpadException.of(ServingErrorCode.PARAM_ERROR, "连接ID字段不能为空");
        }
        
        return joinId;
    }
    
    /**
     * 获取节点特征文件名
     */
    private String getNodeFeatureFileName(List<PredictModelServingRequest.PartyConfig> partyConfigs, String nodeId) {
        if (partyConfigs == null || partyConfigs.isEmpty()) {
            return null;
        }
        
        return partyConfigs.stream()
                .filter(p -> p.getNodeId().equals(nodeId))
                .map(p -> p.getFeaturesCscFileName())
                .findFirst()
                .orElse(null);
    }
    
    /**
     * 获取节点连接ID字段
     */
    private String getNodeJoinId(List<PredictModelServingRequest.PartyConfig> partyConfigs, String nodeId) {
        if (partyConfigs == null || partyConfigs.isEmpty()) {
            return null;
        }
        
        return partyConfigs.stream()
                .filter(p -> p.getNodeId().equals(nodeId))
                .map(p -> p.getJoinId())
                .findFirst()
                .orElse(null);
    }
    
    @Override
    public int getOrder() {
        return 300; // 预测执行处理器，在状态检查之后执行
    }
} 