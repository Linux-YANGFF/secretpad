package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.secretflow.secretpad.persistence.repository.CommonProjectJobTaskLogRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.ProjectJobLogService;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 项目任务日志服务实现
 */
@Slf4j
@Service
public class ProjectJobLogServiceImpl implements ProjectJobLogService {

    private final CommonProjectJobTaskLogRepository commonProjectJobTaskLogRepository;
    private final EnvService envService;

    @Autowired
    public ProjectJobLogServiceImpl(CommonProjectJobTaskLogRepository commonProjectJobTaskLogRepository,
                                EnvService envService) {
        this.commonProjectJobTaskLogRepository = commonProjectJobTaskLogRepository;
        this.envService = envService;
    }

    @Override
    public void addJobLog(String jobId, String projectId, String logMessage,
                         String logLevel, String taskPhase, String partyId) {
        try {
            // 验证必填字段
            if (StringUtils.isEmpty(projectId)) {
                log.warn("记录任务日志失败: projectId为空, jobId={}, log={}", jobId, logMessage);
                return;
            }
            
            if (StringUtils.isEmpty(jobId)) {
                log.warn("记录任务日志失败: jobId为空, projectId={}, log={}", projectId, logMessage);
                return;
            }
            
            // 获取发起方ID
            String initiatorId = envService.getPlatformNodeId();
            if (StringUtils.isEmpty(initiatorId)) {
                initiatorId = "unknown"; // 提供默认值
            }
            
            // 设置默认日志级别
            if (StringUtils.isEmpty(logLevel)) {
                logLevel = "INFO";
            }
            
            LocalDateTime now = LocalDateTime.now();
            
            // 构建并保存日志实体
            CommonProjectJobTaskLogDO logDO = CommonProjectJobTaskLogDO.builder()
                    .upk(new CommonProjectJobTaskLogDO.UPK(projectId, jobId))
                    .logLevel(logLevel)
                    .logTime(now)
                    .logMessage(logMessage)
                    .initiatorId(initiatorId)
                    .partyId(partyId)
                    .taskPhase(taskPhase)
                    .build();
            
            commonProjectJobTaskLogRepository.save(logDO);
            
            log.debug("任务日志记录成功: jobId={}, projectId={}, level={}", 
                    jobId, projectId, logLevel);
                    
        } catch (Exception e) {
            // 记录日志失败不影响主流程
            log.error("记录任务日志失败: jobId={}, projectId={}, log={}", 
                    jobId, projectId, logMessage, e);
        }
    }

    @Override
    public void addJobLog(String jobId, String projectId, String logMessage) {
        addJobLog(jobId, projectId, logMessage, "INFO", null, null);
    }
    
    @Override
    public void addJobLog(String jobId, String projectId, String logMessage, String taskPhase) {
        addJobLog(jobId, projectId, logMessage, "INFO", taskPhase, null);
    }

    @Override
    public void addJobWarningLog(String jobId, String projectId, String logMessage) {
        addJobLog(jobId, projectId, logMessage, "WARN", null, null);
    }

    @Override
    public void addJobErrorLog(String jobId, String projectId, String logMessage) {
        addJobLog(jobId, projectId, logMessage, "ERROR", null, null);
    }

    @Override
    public void addJobLogWithParty(String jobId, String projectId, String logMessage, String partyId) {
        addJobLog(jobId, projectId, logMessage, "INFO", null, partyId);
    }

    @Override
    public List<CommonProjectJobTaskLogDO> getJobLogs(String jobId) {
        return commonProjectJobTaskLogRepository.findByJobIdAndIsDeletedOrderByGmtCreateAsc(jobId, false);
    }

    @Override
    public List<CommonProjectJobTaskLogDO> getJobLogsByLevel(String jobId, String logLevel) {
        return commonProjectJobTaskLogRepository.findByJobIdAndLogLevelAndIsDeletedOrderByGmtCreateAsc(
                jobId, logLevel, false);
    }
} 