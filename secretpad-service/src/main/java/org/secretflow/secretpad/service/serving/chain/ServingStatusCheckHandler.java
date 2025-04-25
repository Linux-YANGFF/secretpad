package org.secretflow.secretpad.service.serving.chain;

import org.secretflow.secretpad.common.errorcode.ServingErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.ProjectModelPackDO;
import org.secretflow.secretpad.common.enums.ModelStatsEnum;
import org.secretflow.secretpad.persistence.repository.ProjectModelPackRepository;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;
import org.secretflow.secretpad.service.serving.context.ServingContextDTO;
import org.secretflow.secretpad.persistence.entity.ProjectModelServingDO;
import org.secretflow.secretpad.persistence.repository.ProjectModelServiceRepository;
import org.secretflow.secretpad.service.EnvService;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 服务状态检查处理器
 * 
 * @author yangfangfan
 * @date 2025/04/29
 */
@Slf4j
@Component
public class ServingStatusCheckHandler extends AbstractServingHandler {
    
    @Resource
    private ProjectModelPackRepository projectModelPackRepository;
    
    @Resource
    private FiServingService fiServingService;
    
    @Resource
    private ProjectModelServiceRepository projectModelServiceRepository;
    
    @Resource
    private EnvService envService;
    
    @Value("${secretpad.serving.ready-timeout-seconds:180}")
    private int serviceReadyTimeoutSeconds;
    
    @Override
    public void doHandler(ServingContextDTO context) {
        if (context.isError()) {
            log.warn("上下文已包含错误，跳过状态检查: {}", context.getErrorMessage());
            return;
        }
        
        String servingId = context.getServingId();
        
        try {
            // 准备参与方信息
            determinePartyNodeIds(context);
            
            // 重试机制：等待服务创建完成
            boolean serviceAvailable = false;
            long startTime = System.currentTimeMillis();
            long timeoutMillis = TimeUnit.SECONDS.toMillis(serviceReadyTimeoutSeconds);
            ServingStatusVO statusVO = null;
            
            while (!serviceAvailable) {
                try {
                    // 查询服务状态
                    statusVO = fiServingService.queryServingStatus(servingId);
                    serviceAvailable = true;
                } catch (SecretpadException e) {
                    // 判断是否是服务不存在的错误
                    if (e.getMessage() != null && e.getMessage().contains("Serving不存在")) {
                        // 检查是否超时
                        long elapsed = System.currentTimeMillis() - startTime;
                        if (elapsed > timeoutMillis) {
                            throw SecretpadException.of(ServingErrorCode.SERVING_TIMEOUT, 
                                "等待联合预测服务创建超时，请稍后重试");
                        }
                        
                        // 等待一段时间后重试
                        log.info("服务尚未创建，等待后重试: servingId={}, 已等待{}秒", 
                                servingId, elapsed / 1000);
                        try {
                            Thread.sleep(3000); // 3秒后重试
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                        }
                        continue;
                    }
                    throw e; // 其他错误直接抛出
                }
            }
            
            context.setServingStatus(statusVO);
            
            // 等待服务就绪
            log.info("等待联合预测服务就绪: servingId={}, 当前状态={}", servingId, statusVO.getState());
            
            // 循环检查服务状态
            while (!statusVO.isAvailable()) {
                
                // 检查超时
                long elapsed = System.currentTimeMillis() - startTime;
                if (elapsed > timeoutMillis) {
                    log.error("联合预测服务启动超时: servingId={}, 当前状态={}, 已等待{}秒", 
                            servingId, statusVO.getState(), elapsed / 1000);
                    
                    try {
                        // 清理资源 - 删除服务
                        if (envService.isCurrentNodeEnvironment(context.getInitiatorNodeId())) {
                            log.info("清理超时服务: servingId={}", servingId);
                            fiServingService.deleteServing(servingId);
                        }
                    } catch (Exception cleanupEx) {
                        log.warn("删除超时服务失败: servingId={}, error={}", servingId, cleanupEx.getMessage());
                    }
                    
                    throw SecretpadException.of(ServingErrorCode.SERVING_TIMEOUT, 
                        "联合预测服务启动超时，请稍后重试");
                }
                
                // 等待一段时间
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    log.warn("等待服务就绪过程被中断: servingId={}", servingId);
                }
                
                // 再次查询状态
                statusVO = fiServingService.queryServingStatus(servingId);
                context.setServingStatus(statusVO);
                
                log.info("联合预测服务状态更新: servingId={}, 状态={}, 已等待{}秒", 
                        servingId, statusVO.getState(), (System.currentTimeMillis() - startTime) / 1000);
            }
            
            log.info("联合预测服务已就绪: servingId={}", servingId);
            
            if (envService.isCurrentNodeEnvironment(context.getInitiatorNodeId())) {
                // 更新服务的端点信息
                updateServingEndpoints(servingId, statusVO);
                // 更新模型状态为在线
                updateModelStatus(context.getModelId(), ModelStatsEnum.PUBLISHED);
            }
            
            // 继续处理链
            if (next != null) {
                next.doHandler(context);
            }
            
        } catch (Exception e) {
            log.error("服务状态检查失败: {}", e.getMessage(), e);
            
            // 设置错误信息
            context.setError(true);
            context.setErrorMessage("服务状态检查失败: " + e.getMessage());
            
            try {
                // 清理资源 - 删除服务
                log.info("清理失败服务: servingId={}", servingId);
                fiServingService.deleteServing(servingId);
            } catch (Exception cleanupEx) {
                log.warn("删除失败服务失败: servingId={}, error={}", servingId, cleanupEx.getMessage());
            }
        }
    }

    /**
     * 确定参与方节点ID
     */
    private void determinePartyNodeIds(ServingContextDTO context) {
        List<PredictModelServingRequest.PartyConfig> partyConfigs = context.getPartyConfigs();
        
        if (partyConfigs == null || partyConfigs.size() < 2) {
            throw SecretpadException.of(ServingErrorCode.SERVING_NEED_TWO_PARTY, 
                    "联合预测需要至少两个参与方");
        }
        
        String initiatorNodeId = context.getInitiatorNodeId();
        
        // 确定参与方节点ID
        String partnerNodeId = partyConfigs.stream()
                .map(PredictModelServingRequest.PartyConfig::getNodeId)
                .filter(nodeId -> !nodeId.equals(initiatorNodeId))
                .findFirst()
                .orElseThrow(() -> SecretpadException.of(ServingErrorCode.SERVING_NEED_TWO_PARTY, 
                        "联合预测需要两个不同的参与方"));
                
        // 设置参与方节点ID
        context.setPartnerNodeId(partnerNodeId);
        
        log.info("已确定预测参与方: 发起方={}, 参与方={}", initiatorNodeId, partnerNodeId);
    }
    
    /**
     * 更新模型状态
     */
    private void updateModelStatus(String modelId, ModelStatsEnum status) {
        try {
            if (!StringUtils.hasText(modelId)) {
                log.warn("模型ID为空，无法更新状态");
                return;
            }
            
            // 查询模型
            ProjectModelPackDO modelPackDO = projectModelPackRepository.findById(modelId)
                    .orElse(null);
                    
            if (modelPackDO == null) {
                log.warn("找不到模型: {}", modelId);
                return;
            }
            
            // 更新状态
            modelPackDO.setModelStats(status.getCode());
            projectModelPackRepository.save(modelPackDO);
            
            log.info("已更新模型状态: modelId={}, 状态={}", modelId, status.name());
            
        } catch (Exception e) {
            log.error("更新模型状态失败: modelId={}, status={}, error={}", 
                    modelId, status, e.getMessage(), e);
        }
    }
    
    /**
     * 更新服务的端点信息
     */
    private void updateServingEndpoints(String servingId, ServingStatusVO statusVO) {
        try {
            // 查询服务
            Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(servingId);
            if (servingOpt.isEmpty()) {
                log.warn("找不到服务记录，无法更新端点: servingId={}", servingId);
                return;
            }
            
            ProjectModelServingDO servingDO = servingOpt.get();
            // 获取发起方节点ID
            String initiatorNodeId = servingDO.getInitiator();
            
            if (!StringUtils.hasText(initiatorNodeId)) {
                log.warn("服务记录中发起方节点ID为空: servingId={}", servingId);
                return;
            }
            
            // 只提取发起方的service端点
            List<ProjectModelServingDO.PartyEndpoints> partyEndpointsList = statusVO.getPartyStatuses().stream()
                .filter(partyStatus -> initiatorNodeId.equals(partyStatus.getNodeId())) // 只保留发起方
                .map(partyStatus -> {
                    String nodeId = partyStatus.getNodeId();
                    // 获取service端点
                    String endpoint = partyStatus.getEndpoints().getOrDefault("service", "");
                    
                    if (endpoint.isEmpty()) {
                        log.warn("发起方缺少service端点: servingId={}, nodeId={}", servingId, nodeId);
                    }
                    
                    ProjectModelServingDO.PartyEndpoints partyEndpoints = new ProjectModelServingDO.PartyEndpoints();
                    partyEndpoints.setNodeId(nodeId);
                    partyEndpoints.setEndpoints(endpoint);
                    return partyEndpoints;
                })
                .collect(Collectors.toList());
            
            if (partyEndpointsList.isEmpty()) {
                log.warn("未找到发起方的service端点: servingId={}, initiatorNodeId={}", servingId, initiatorNodeId);
                return;
            }
            
            // 更新服务记录
            servingDO.setPartyEndpoints(partyEndpointsList);
            projectModelServiceRepository.save(servingDO);
            
        } catch (Exception e) {
            log.error("更新服务端点信息失败: servingId={}, error={}", servingId, e.getMessage(), e);
        }
    }
    
    @Override
    public int getOrder() {
        return 200; // 状态检查处理器，在创建之后执行
    }
} 