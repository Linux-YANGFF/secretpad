package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.persistence.entity.AbstractProjectJobDO;
import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.CommonProjectJobTaskLogRepository;
import org.secretflow.secretpad.service.event.JobStatusChangeEvent;
import org.secretflow.secretpad.service.model.common.JobConfig;

import lombok.extern.slf4j.Slf4j;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

/**
 * 通用任务管理服务基类
 */
@Slf4j
public abstract class AbstractJobServiceImpl<T extends AbstractProjectJobDO, C extends JobConfig> {
    
    protected final JpaRepository<T, Long> jobRepository;
    protected final CommonProjectJobTaskLogRepository taskLogRepository;
    protected final ApplicationEventPublisher eventPublisher;
    
    protected AbstractJobServiceImpl(
            JpaRepository<T, Long> jobRepository,
            CommonProjectJobTaskLogRepository taskLogRepository,
            ApplicationEventPublisher eventPublisher) {
        this.jobRepository = jobRepository;
        this.taskLogRepository = taskLogRepository;
        this.eventPublisher = eventPublisher;
    }
    
    /**
     * 更新任务状态
     */
    @Transactional
    public void updateJobStatus(T job, Job.QueryJobResponse response) {
        // 获取当前时间
        Date now = new Date();
        
        // 从Kuscia响应中获取状态
        String kusciaStatus = response.getJob().getStatus();
        CommonJobStatusEnum newStatus = CommonJobStatusEnum.fromKusciaJobStatus(kusciaStatus);
        
        // 只有当状态发生变化时才更新
        if (!newStatus.name().equals(job.getStatus())) {
            // 记录日志
            log.info("Job {} status changed from {} to {}", 
                    job.getJobId(), job.getStatus(), newStatus.name());
            
            // 更新状态
            job.setStatus(newStatus.name());
            job.setGmtModified(now);
            
            // 如果是最终状态，设置完成时间
            if (CommonJobStatusEnum.isFinalStatus(newStatus)) {
                job.setFinishedTime(now);
                
                // 如果是失败状态，记录错误信息
                if (newStatus == CommonJobStatusEnum.FAILED) {
                    String errMsg = response.getJob().getErrMsg();
                    job.setErrMsg(errMsg);
                }
            }
            
            // 保存到数据库
            jobRepository.save(job);
            
            // 添加状态变更日志
            addStatusChangeLog(job, newStatus);
            
            // 触发状态变更事件
            eventPublisher.publishEvent(new JobStatusChangeEvent<>(job));
        }
    }
    
    /**
     * 添加状态变更日志
     */
    private void addStatusChangeLog(T job, CommonJobStatusEnum status) {
        String statusLog = String.format("任务状态变更为: %s", status.getDisplayName());
        
        CommonProjectJobTaskLogDO logDO = CommonProjectJobTaskLogDO.builder()
                .projectId(job.getProjectId())
                .jobId(job.getJobId())
                .log(statusLog)
                .gmtCreate(new Date())
                .build();
        
        taskLogRepository.save(logDO);
    }
    
    /**
     * 同步任务日志
     */
    protected abstract void syncJobLogs(String jobId, String projectId);
} 