package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.secretflow.secretpad.persistence.repository.CommonProjectJobTaskLogRepository;
import org.secretflow.secretpad.service.ProjectJobLogService;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 项目任务日志服务实现
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Slf4j
@Service
public class ProjectJobLogServiceImpl implements ProjectJobLogService {

    private final CommonProjectJobTaskLogRepository commonProjectJobTaskLogRepository;

    @Autowired
    public ProjectJobLogServiceImpl(final CommonProjectJobTaskLogRepository commonProjectJobTaskLogRepository) {
        this.commonProjectJobTaskLogRepository = commonProjectJobTaskLogRepository;
    }

    @Override
    public void addJobLog(String logLevel, final String jobId, final String projectId, final String logMessage) {
        // 验证必填字段
        if (StringUtils.isEmpty(projectId)) {
            log.warn("记录任务日志失败: projectId为空, jobId={}, log={}", jobId, logMessage);
            return;
        }
        
        if (StringUtils.isEmpty(jobId)) {
            log.warn("记录任务日志失败: jobId为空, projectId={}, log={}", projectId, logMessage);
            return;
        }
        // 设置默认日志级别
        if (StringUtils.isEmpty(logLevel)) {
            logLevel = "INFO";
        }
        
        final LocalDateTime now = LocalDateTime.now();
        
        // 构建并保存日志实体 - 使用扁平化字段而非UPK
        final CommonProjectJobTaskLogDO logDO = CommonProjectJobTaskLogDO.builder()
                .projectId(projectId)
                .jobId(jobId)
                .logLevel(logLevel)
                .logTime(now)
                .logMessage(logMessage)
                .isDeleted(false)
                .gmtCreate(now)
                .gmtModified(now)
                .build();
        
        // 每次调用都会创建新记录
        commonProjectJobTaskLogRepository.save(logDO); 
    }

    @Override
    public List<CommonProjectJobTaskLogDO> getJobLogs(final String jobId) {
        return commonProjectJobTaskLogRepository.findByJobIdOrderByGmtCreateAsc(jobId);
    }
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteJobLogs(final String jobId) {
        if (StringUtils.isEmpty(jobId)) {
            log.warn("删除任务日志失败: jobId为空");
            return;
        }
        
        commonProjectJobTaskLogRepository.deleteByJobId(jobId);
    }
} 