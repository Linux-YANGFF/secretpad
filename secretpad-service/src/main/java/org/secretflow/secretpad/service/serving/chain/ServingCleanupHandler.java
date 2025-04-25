package org.secretflow.secretpad.service.serving.chain;

import org.secretflow.secretpad.common.enums.ModelStatsEnum;
import org.secretflow.secretpad.persistence.entity.ProjectModelPackDO;
import org.secretflow.secretpad.persistence.repository.ProjectModelPackRepository;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.serving.context.ServingContext;
import org.secretflow.secretpad.service.serving.context.ServingContextDTO;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 服务清理处理器 - 负责删除服务和清理资源
 *
 * @author yangfangfan
 * @date 2025/04/18
 */
@Slf4j
@Component
public class ServingCleanupHandler extends AbstractServingHandler {
    
    @Resource
    private FiServingService fiServingService;
    
    @Resource
    private ProjectModelPackRepository projectModelPackRepository;

    @Resource
    private EnvService envService;
    
    @Override
    public void doHandler(ServingContextDTO context) {
        if (context == null) {
            return; // 如果上下文为空，不继续处理
        }
        
        String servingId = context.getServingId();
        if (servingId == null || servingId.isEmpty()) {
            log.warn("服务ID为空，无需清理");
            return;
        }
        
        try {
            // 删除服务
            if (envService.isCurrentNodeEnvironment(context.getInitiatorNodeId())) {
                fiServingService.deleteServing(servingId);
            }
            
            // 更新模型状态
            if (!context.isError() && context.getModelId() != null && envService.isCurrentNodeEnvironment(context.getInitiatorNodeId())) {
                // 如果预测成功，更新模型状态为已发布
                updateModelStatus(context.getModelId(), ModelStatsEnum.PUBLISHED);
            }
            
            log.info("清理联合预测服务完成: servingId={}", servingId);
            
            // 继续责任链
            if (next != null) {
                next.doHandler(context);
            }
            
        } catch (Exception e) {
            log.error("清理联合预测服务失败: {}", e.getMessage(), e);
            // 不设置错误状态，因为即使清理失败，预测结果可能已经成功
        } finally {
            // 清理线程本地变量
            ServingContext.remove();
        }
    }
    
    /**
     * 更新模型状态
     */
    private void updateModelStatus(String modelId, ModelStatsEnum status) {
        try {
            ProjectModelPackDO modelPack = projectModelPackRepository.findById(modelId).orElse(null);
            if (modelPack != null) {
                modelPack.setModelStats(status.getCode());
                projectModelPackRepository.save(modelPack);
            }
        } catch (Exception e) {
            log.warn("更新模型状态失败: modelId={}, status={}, error={}", 
                modelId, status, e.getMessage());
            // 不抛出异常继续执行
        }
    }
    
    @Override
    public int getOrder() {
        return 400; // 最后执行
    }
} 