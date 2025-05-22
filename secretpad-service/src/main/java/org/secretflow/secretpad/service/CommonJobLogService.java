package org.secretflow.secretpad.service;

import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.PsiJobConfigRepository;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.log.JobLogStrategy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 通用任务日志服务
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Slf4j
@Service
public class CommonJobLogService {
    
    @Autowired
    private ExternalLogService externalLogService;
    
    @Autowired
    private List<JobLogStrategy> logStrategies;
    
    @Autowired
    private EnvService envService;
    
    @Autowired
    private PsiJobConfigRepository psiJobConfigRepository;
    
    @Autowired
    private FiJobConfigRepository fiJobConfigRepository;
    
    private Map<String, JobLogStrategy> strategyMap = new HashMap<>();
    
    @PostConstruct
    public void init() {
        log.info("初始化任务日志策略...");
        for (JobLogStrategy strategy : logStrategies) {
            String jobType = strategy.getSupportedJobType();
            strategyMap.put(jobType, strategy);
            log.info("已注册任务日志策略: {}", jobType);
        }
    }
    
    /**
     * 处理任务状态变更事件 - 所有日志记录逻辑集中在这里
     */
    public void processStatusChangeEvent(JobStatusChangeEvent event) {
        String jobType = event.getJobType();
        String jobId = event.getJobId();
        String fromStatus = event.getFromStatus();
        String toStatus = event.getToStatus();
        
        // 同一状态不处理
        if (fromStatus.equals(toStatus)) {
            return;
        }
        
        log.info("处理任务状态变更: type={}, jobId={}, fromStatus={}, toStatus={}", 
                jobType, jobId, fromStatus, toStatus);
        
        // 将字符串转换为枚举
        CommonJobStatusEnum status = CommonJobStatusEnum.valueOf(toStatus);
        switch (status) {
            case RUNNING:
                recordInternalLog(event);
                break;
            case SUCCEED:
            case FAILED:
                recordInternalLog(event);
                recordExternalLog(event);
                break;
            case FI_PSI_COMPLETED:
                recordInternalLog(event);
                break;
            default:
                recordInternalLog(event);
                break;
        }
    }
    
    /**
     * 记录到内部日志库
     */
    private void recordInternalLog(JobStatusChangeEvent event) {
        String jobType = event.getJobType();
        
        // 使用对应的策略处理内部数据库日志
        JobLogStrategy strategy = strategyMap.get(jobType);
        if (strategy != null) {
            try {
                strategy.processStatusChange(event);
            } catch (Exception e) {
                log.error("记录内部日志失败: type={}, jobId={}, error={}", 
                        jobType, event.getJobId(), e.getMessage(), e);
            }
        } else {
            log.warn("未找到对应的任务日志策略: type={}, jobId={}", jobType, event.getJobId());
        }
    }
    
    /**
     * 记录到外部日志系统
     */
    private void recordExternalLog(JobStatusChangeEvent event) {
        String jobType = event.getJobType();
        String jobId = event.getJobId();
        String toStatus = event.getToStatus();
        
        try {
            // 构建日志内容
            JsonObject logContent = new JsonObject();
            logContent.addProperty("jobType", jobType);
            logContent.addProperty("projectId", event.getProjectId());
            logContent.addProperty("jobId", jobId);
            logContent.addProperty("jobName", event.getJobName());
            logContent.addProperty("fromStatus", event.getFromStatus());
            logContent.addProperty("toStatus", toStatus);
            if (event.getErrMsg() != null && !event.getErrMsg().isEmpty()) {
                logContent.addProperty("errMsg", event.getErrMsg());
            }
            
            // 获取任务相关的所有节点
            List<String> nodeIds = getRelatedNodeIds(event);
            
            if (nodeIds.size() > 1) {
                // 如果涉及多个节点，为每个节点写入一条日志
                externalLogService.logJobStatusForNodes(logContent, toStatus, nodeIds);
                log.debug("已为多个节点记录外部任务日志: type={}, jobId={}, status={}, nodes={}", 
                        jobType, jobId, toStatus, nodeIds);
            } else {
                // 如果只有一个节点或未能获取节点信息，使用常规方法
                externalLogService.logJobStatus(logContent, toStatus);
                log.debug("已记录外部任务日志: type={}, jobId={}, status={}", jobType, jobId, toStatus);
            }
        } catch (Exception e) {
            log.error("写入外部日志失败: type={}, jobId={}, error={}", 
                    jobType, jobId, e.getMessage(), e);
        }
    }
    
    /**
     * 获取与任务相关的所有节点ID
     * 
     * @param event 任务状态变更事件
     * @return 节点ID列表
     */
    private List<String> getRelatedNodeIds(JobStatusChangeEvent event) {
        List<String> nodeIds = new ArrayList<>();
        
        try {
            Object source = event.getSource();
            
            // 根据不同任务类型，获取相关的节点ID
            if ("PSI".equals(event.getJobType()) && source instanceof PsiProjectJobDO) {
                PsiProjectJobDO psiJob = (PsiProjectJobDO) source;
                
                // 查询配置获取相关节点
                PsiJobConfigDO config = psiJobConfigRepository.findByJobId(psiJob.getUpk().getJobId()).orElse(null);
                if (config != null) {
                    // 添加发起方节点ID
                    addIfNotEmpty(nodeIds, config.getInitiatorNodeId());
                    // 添加合作方节点ID
                    addIfNotEmpty(nodeIds, config.getPartnerNodeId());
                }
            } else if ("FI".equals(event.getJobType()) && source instanceof FiProjectJobDO) {
                FiProjectJobDO fiJob = (FiProjectJobDO) source;
                
                // 查询配置获取相关节点
                FiJobConfigDO config = fiJobConfigRepository.findByJobId(fiJob.getJobId()).orElse(null);
                if (config != null) {
                    // 添加发起方节点ID
                    addIfNotEmpty(nodeIds, config.getInitiatorNodeId());
                    // 添加参与方节点ID
                    addIfNotEmpty(nodeIds, config.getPartnerNodeId());
                }
            }
            
            // 如果没有获取到任何节点ID，至少添加本地节点ID
            if (nodeIds.isEmpty()) {
                addIfNotEmpty(nodeIds, envService.getPlatformNodeId());
            }
        } catch (Exception e) {
            log.warn("获取任务相关节点失败，将使用本地节点ID: {}", e.getMessage());
            nodeIds.add(envService.getPlatformNodeId());
        }
        
        return nodeIds;
    }
    
    /**
     * 添加非空字符串到列表
     */
    private void addIfNotEmpty(List<String> list, String value) {
        if (value != null && !value.trim().isEmpty() && !list.contains(value)) {
            list.add(value);
        }
    }
}