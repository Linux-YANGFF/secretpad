package org.secretflow.secretpad.service.serving.chain;

import org.secretflow.secretpad.common.errorcode.ServingErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.ProjectModelPackDO;
import org.secretflow.secretpad.persistence.repository.ProjectModelPackRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.serving.context.ServingContextDTO;
import org.secretflow.secretpad.common.enums.ModelStatsEnum;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 服务创建处理器 - 负责创建联合预测服务
 *
 * @author yangfangfan
 * @date 2025/04/18
 */
@Slf4j
@Component
public class ServingCreateHandler extends AbstractServingHandler {
    
    @Resource
    private FiServingService fiServingService;
    
    @Resource
    private ProjectModelPackRepository projectModelPackRepository;
    
    @Resource
    private EnvService envService;
    
    @Override
    public void doHandler(ServingContextDTO context) {
        if (context == null) {
            throw new IllegalArgumentException("服务上下文不能为空");
        }
        
        try {
            log.info("开始创建联合预测服务: projectId={}, modelId={}", 
                    context.getProjectId(), context.getModelId());
            
            // 参数校验
            if (context.getPartyConfigs() == null || context.getPartyConfigs().size() != 2) {
                throw SecretpadException.of(ServingErrorCode.PARAM_ERROR, "参与方配置必须包含且仅包含两个参与方");
            }
            
            if (!envService.isAutonomy()) {
                throw SecretpadException.of(ServingErrorCode.PARAM_ERROR, "仅支持自治模式");
            }
            
            // 检查模型是否存在及状态
            ProjectModelPackDO modelPack = projectModelPackRepository.findById(context.getModelId())
                    .orElseThrow(() -> SecretpadException.of(ServingErrorCode.PROJECT_MODEL_NOT_FOUND));
            
            if (ModelStatsEnum.DISCARDED.getCode().equals(modelPack.getModelStats())) {
                throw SecretpadException.of(ServingErrorCode.PROJECT_MODEL_DISCARDED, "模型已废弃,无法使用");
            }
            
            // 创建服务
            if (envService.isCurrentNodeEnvironment(context.getInitiatorNodeId())) {
                String servingId = fiServingService.createServing(
                    context.getProjectId(), 
                    context.getModelId(), 
                    context.getJobId(),
                    context.getPartyConfigs());
                
                log.info("联合预测服务创建成功: servingId={}", servingId);
            } else {
                log.info("当前节点不是发起方，跳过创建服务");
            }
            
            // 更新上下文
            context.setServingId(context.getJobId());
            
            // 继续责任链
            if (next != null) {
                next.doHandler(context);
            }
        } catch (Exception e) {
            log.error("创建联合预测服务失败: {}", e.getMessage(), e);
            context.setError(true);
            context.setErrorMessage("创建联合预测服务失败: " + e.getMessage());
            // 不继续执行责任链
        }
    }
    
    @Override
    public int getOrder() {
        return 100; // 第一个执行
    }
} 