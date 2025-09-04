package org.secretflow.secretpad.service;

import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.log.JobLogStrategy;
import org.springframework.beans.factory.annotation.Autowired;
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
     * Status logging configuration enum
     */
    private enum StatusLogConfig {
        RUNNING(true, false),
        SUCCEED(true, true),
        FAILED(true, true),
        FI_PSI_COMPLETED(true, false),
        DEFAULT(true, false);
        
        private final boolean needInternalLog;
        private final boolean needExternalLog;
        
        StatusLogConfig(boolean needInternalLog, boolean needExternalLog) {
            this.needInternalLog = needInternalLog;
            this.needExternalLog = needExternalLog;
        }
        
        public boolean needInternalLog() {
            return needInternalLog;
        }
        
        public boolean needExternalLog() {
            return needExternalLog;
        }
        
        public static StatusLogConfig fromStatus(String status) {
            try {
                return StatusLogConfig.valueOf(status);
            } catch (IllegalArgumentException e) {
                return DEFAULT;
            }
        }
    }
    
    /**
     * Process job status change event - centralized logging logic
     * 
     * @param event job status change event
     */
    public void processStatusChangeEvent(JobStatusChangeEvent event) {
        String jobType = event.getJobType();
        String jobId = event.getJobId();
        String fromStatus = event.getFromStatus();
        String toStatus = event.getToStatus();
        
        // Skip processing if status unchanged
        if (fromStatus.equals(toStatus)) {
            log.debug("Skipping status change processing - status unchanged: type={}, jobId={}, status={}", 
                    jobType, jobId, toStatus);
            return;
        }
        
        log.info("Processing job status change: type={}, jobId={}, fromStatus={}, toStatus={}", 
                jobType, jobId, fromStatus, toStatus);
        
        // Get logging configuration for the target status
        StatusLogConfig config = StatusLogConfig.fromStatus(toStatus);
        
        // Execute logging based on configuration
        if (config.needInternalLog()) {
            recordInternalLog(event);
        }
        
        if (config.needExternalLog()) {
            recordExternalLog(event);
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
                
                // 直接从PsiProjectJobDO获取相关节点
                // 添加发起方节点ID
                addIfNotEmpty(nodeIds, psiJob.getInitiatorNodeId());
                // 添加合作方节点ID
                addIfNotEmpty(nodeIds, psiJob.getPartnerNodeId());
            } else if ("FI".equals(event.getJobType()) && source instanceof FiProjectJobDO) {
                FiProjectJobDO fiJob = (FiProjectJobDO) source;
                
                // 从FiProjectJobDO中获取相关节点
                String initiatorNodeId = fiJob.getInitiatorNodeIdFromParties();
                String partnerNodeId = extractPartnerNodeIdFromParties(fiJob.getParties());
                
                // 添加发起方节点ID
                addIfNotEmpty(nodeIds, initiatorNodeId);
                // 添加参与方节点ID
                addIfNotEmpty(nodeIds, partnerNodeId);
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
     * Extract partner node ID from parties JSON string
     * @param parties JSON string containing party information
     * @return partner node ID or null if not found
     */
    private String extractPartnerNodeIdFromParties(String parties) {
        if (parties == null || parties.trim().isEmpty()) {
            return null;
        }
        
        try {
            JsonObject partiesJson = com.google.gson.JsonParser.parseString(parties).getAsJsonObject();
            if (partiesJson.has("partner") && partiesJson.get("partner").isJsonObject()) {
                JsonObject partner = partiesJson.getAsJsonObject("partner");
                if (partner.has("nodeId")) {
                    return partner.get("nodeId").getAsString();
                }
            }
        } catch (Exception e) {
            log.warn("Failed to extract partner node ID from parties JSON: {}", e.getMessage());
        }
        
        return null;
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