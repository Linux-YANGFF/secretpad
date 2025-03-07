package org.secretflow.secretpad.service.util;

import org.secretflow.secretpad.persistence.entity.AbstractProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobOperationEnum;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.service.model.common.JobConfig;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用任务状态工具类
 * 适用于PSI、匿踪查询、联合预测等多种任务类型
 */
@Component
public class CommonJobStatusUtils {

    /**
     * 获取指定节点可执行的操作
     *
     * @param status 当前任务状态
     * @param nodeId 当前节点ID
     * @param job    任务信息
     * @return 可执行操作列表
     */
    public <T extends AbstractProjectJobDO> List<CommonJobOperationEnum> getAvailableOperations(
            CommonJobStatusEnum status, String nodeId, T job, JobConfig initiatorConfig, JobConfig partnerConfig) {
        
        List<CommonJobOperationEnum> operations = new ArrayList<>();
        
        boolean isInitiator = StringUtils.equals(nodeId, job.getInitiatorNodeId());
        boolean isPartner = StringUtils.equals(nodeId, job.getPartnerNodeId());
        boolean canAccessResult = canAccessResult(initiatorConfig, partnerConfig, isInitiator, job.getJobType());
        
        switch (status) {
            case PENDING_APPROVAL:
                if (isInitiator) {
                    operations.add(CommonJobOperationEnum.CANCEL);
                }
                if (isPartner) {
                    operations.add(CommonJobOperationEnum.APPROVE);
                    operations.add(CommonJobOperationEnum.REJECT);
                }
                break;
                
            case RUNNING:
                operations.add(CommonJobOperationEnum.VIEW_LOGS);
                operations.add(CommonJobOperationEnum.PAUSE);
                operations.add(CommonJobOperationEnum.CANCEL);
                break;
                
            case PAUSED:
                operations.add(CommonJobOperationEnum.VIEW_LOGS);
                operations.add(CommonJobOperationEnum.RESUME);
                operations.add(CommonJobOperationEnum.CANCEL);
                break;
                
            case FAILED:
                operations.add(CommonJobOperationEnum.VIEW_LOGS);
                operations.add(CommonJobOperationEnum.RESUME);
                operations.add(CommonJobOperationEnum.CANCEL);
                break;
                
            case TIMEOUT:
                operations.add(CommonJobOperationEnum.VIEW_LOGS);
                operations.add(CommonJobOperationEnum.DELETE);
                operations.add(CommonJobOperationEnum.RESUME);
                break;
                
            case CANCELED:
                operations.add(CommonJobOperationEnum.VIEW_LOGS);
                operations.add(CommonJobOperationEnum.DELETE);
                break;
                
            case REJECTED:
                operations.add(CommonJobOperationEnum.DELETE);
                break;
                
            case SUCCEEDED:
                operations.add(CommonJobOperationEnum.VIEW_LOGS);
                operations.add(CommonJobOperationEnum.DELETE);
                if (canAccessResult) {
                    operations.add(CommonJobOperationEnum.DOWNLOAD_RESULT);
                }
                break;
        }
        
        return operations;
    }
    
    /**
     * 获取指定节点可执行的操作
     *
     * @param status 当前任务状态
     * @param nodeId 当前节点ID
     * @param job    任务信息
     * @return 可执行操作列表
     */
    public <T extends AbstractProjectJobDO> List<CommonJobOperationEnum> getAvailableOperations(
            CommonJobStatusEnum status, String nodeId, T job) {
            
        // 如果没有提供配置信息，则使用默认逻辑
        return getAvailableOperations(status, nodeId, job, null, null);
    }
    
    /**
     * 检查当前状态是否可执行指定操作
     *
     * @param status    当前状态
     * @param operation 要执行的操作
     * @return 是否可执行
     */
    public boolean isOperationAllowed(CommonJobStatusEnum status, CommonJobOperationEnum operation) {
        switch (operation) {
            case APPROVE:
            case REJECT:
                return status == CommonJobStatusEnum.PENDING_APPROVAL;
                
            case PAUSE:
                return status == CommonJobStatusEnum.RUNNING;
                
            case RESUME:
                return status == CommonJobStatusEnum.PAUSED || 
                       status == CommonJobStatusEnum.FAILED || 
                       status == CommonJobStatusEnum.TIMEOUT;
                
            case CANCEL:
                return status == CommonJobStatusEnum.PENDING_APPROVAL || 
                       status == CommonJobStatusEnum.RUNNING || 
                       status == CommonJobStatusEnum.PAUSED || 
                       status == CommonJobStatusEnum.FAILED;
                
            case DELETE:
                return status == CommonJobStatusEnum.SUCCEEDED || 
                       status == CommonJobStatusEnum.CANCELED || 
                       status == CommonJobStatusEnum.REJECTED || 
                       status == CommonJobStatusEnum.TIMEOUT;
                
            case VIEW_LOGS:
                return status != CommonJobStatusEnum.PENDING_APPROVAL && 
                       status != CommonJobStatusEnum.REJECTED;
                
            case DOWNLOAD_RESULT:
                return status == CommonJobStatusEnum.SUCCEEDED;
                
            default:
                return false;
        }
    }
    
    /**
     * 检查是否可以访问结果
     * 不同任务类型有不同的结果访问规则
     */
    private boolean canAccessResult(JobConfig initiatorConfig, JobConfig partnerConfig, 
                                   boolean isInitiator, String jobType) {
        if (initiatorConfig == null || partnerConfig == null) {
            return true; // 默认允许访问
        }
        
        // 根据任务类型决定结果访问权限
        switch (jobType) {
            case "PSI":
                // PSI可能需要根据结果接收方来判断
                Boolean broadcastResult = initiatorConfig.getBooleanParam("broadcastResult", false);
                if (broadcastResult) {
                    return true;
                }
                // 检查是否是接收方
                String resultReceiver = initiatorConfig.getStringParam("resultReceiver", "initiator");
                return ("initiator".equals(resultReceiver) && isInitiator) || 
                       ("partner".equals(resultReceiver) && !isInitiator);
                
            case "PIR":
                // 匿踪查询结果通常只返回给查询方
                String queryRole = initiatorConfig.getStringParam("queryRole", "initiator");
                return ("initiator".equals(queryRole) && isInitiator) || 
                       ("partner".equals(queryRole) && !isInitiator);
                
            case "FEDERATED_PREDICTION":
                // 联合预测结果可能需要向双方返回
                return initiatorConfig.getBooleanParam("shareResults", true);
                
            default:
                return true; // 默认允许访问
        }
    }
} 