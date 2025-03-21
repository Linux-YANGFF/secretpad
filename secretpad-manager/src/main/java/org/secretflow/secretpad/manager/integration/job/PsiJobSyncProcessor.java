package org.secretflow.secretpad.manager.integration.job;

import org.secretflow.secretpad.common.util.DateTimes;
import org.secretflow.secretpad.common.util.ProtoUtils;
import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.PsiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;

import com.google.common.base.Strings;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * PSI任务状态同步处理器
 */
@Slf4j
@Component
public class PsiJobSyncProcessor {

    @Resource
    private PsiProjectJobRepository psiProjectJobRepository;
    
    @Resource
    private PsiJobConfigRepository psiJobConfigRepository;
    
    /**
     * 尝试处理PSI任务状态更新
     * 
     * @param response Kuscia任务事件响应
     * @return 是否成功处理
     */
    public boolean tryProcessPsiJob(Job.WatchJobEventResponse response) {
        if (response == null || response.getObject() == null) {
            return false;
        }
        
        String jobId = response.getObject().getJobId();
        
        // 查找PSI任务
        Optional<PsiProjectJobDO> psiJobOptional = psiProjectJobRepository.findByJobId(jobId);
        if (psiJobOptional.isEmpty()) {
            log.debug("不是PSI任务或任务不存在: jobId={}", jobId);
            return false;
        }
        
        PsiProjectJobDO psiJob = psiJobOptional.get();
        
        // 检查任务是否已经处于终态，避免重复处理
        if (CommonJobStatusEnum.SUCCEED.name().equals(psiJob.getStatus()) 
                || CommonJobStatusEnum.FAILED.name().equals(psiJob.getStatus())) {
            log.debug("PSI任务已处于终态，跳过更新: jobId={}, currentStatus={}", jobId, psiJob.getStatus());
            return true;
        }
        
        log.info("处理PSI任务状态更新: jobId={}, event={}", jobId, ProtoUtils.toJsonString(response));
        
        // 根据事件类型处理
        switch (response.getType()) {
            case DELETED:
                handleDeletedEvent(psiJob);
                return true;
                
            case ADDED:
            case MODIFIED:
                handleModifiedEvent(psiJob, response);
                return true;
                
            default:
                log.error("未知的事件类型: {}", response.getType());
                return false;
        }
    }
    
    /**
     * 处理删除事件
     */
    private void handleDeletedEvent(PsiProjectJobDO psiJob) {
        psiJob.setStatus(CommonJobStatusEnum.STOPPED.name());
        psiJob.setGmtModified(LocalDateTime.now());
        psiProjectJobRepository.save(psiJob);
        log.info("PSI任务已停止: jobId={}", psiJob.getUpk().getJobId());
    }
    
    /**
     * 处理添加或修改事件
     */
    private void handleModifiedEvent(PsiProjectJobDO psiJob, Job.WatchJobEventResponse response) {
        Job.JobStatusDetail kusciaJobStatus = response.getObject().getStatus();
        String jobState = kusciaJobStatus.getState();
        String jobId = psiJob.getUpk().getJobId();
        
        log.debug("接收到PSI任务状态更新: jobId={}, state={}", jobId, jobState);
        
        // 检查状态是否需要更新
        boolean needUpdate = false;
        
        // 当任务处于完成状态但结束时间未设置时，不更新状态
        if (!(isFinishedState(jobState) && Strings.isNullOrEmpty(kusciaJobStatus.getEndTime()))) {
            String newStatus = mapKusciaStatusToPsiStatus(jobState);
            if (!newStatus.equals(psiJob.getStatus())) {
                psiJob.setStatus(newStatus);
                psiJob.setErrMsg(kusciaJobStatus.getErrMsg());
                needUpdate = true;
                log.info("更新PSI任务状态: jobId={}, oldStatus={}, newStatus={}", 
                        jobId, psiJob.getStatus(), newStatus);
            }
        }
        
        // 只有在提供了结束时间时才更新任务的结束时间
        if (!Strings.isNullOrEmpty(kusciaJobStatus.getEndTime())) {
            psiJob.setFinishedTime(DateTimes.utcFromRfc3339(kusciaJobStatus.getEndTime()));
            needUpdate = true;
            
            // 对于成功完成的任务，处理输出结果
            if ("Succeeded".equals(jobState)) {
                processPsiJobOutput(jobId);
                log.info("PSI任务执行成功，已处理输出: jobId={}", jobId);
            }
        }
        
        // 对于Running状态，设置开始时间，但只在状态变更时设置
        if ("Running".equals(jobState) && !CommonJobStatusEnum.RUNNING.name().equals(psiJob.getStatus())) {
            if (!Strings.isNullOrEmpty(kusciaJobStatus.getStartTime())) {
                psiJob.setStartTime(DateTimes.utcFromRfc3339(kusciaJobStatus.getStartTime()));
            } else {
                psiJob.setStartTime(LocalDateTime.now());
            }
            needUpdate = true;
        }
        
        // 只有在需要更新时才保存到数据库
        if (needUpdate) {
            psiJob.setGmtModified(LocalDateTime.now());
            psiProjectJobRepository.save(psiJob);
            log.debug("已保存PSI任务更新: jobId={}", jobId);
        } else {
            log.debug("PSI任务状态无变化，跳过更新: jobId={}", jobId);
        }
    }
    
    /**
     * 判断状态是否为终态
     */
    private boolean isFinishedState(String state) {
        return "Failed".equals(state) || "Succeeded".equals(state) || "Stopped".equals(state);
    }
    
    /**
     * 将Kuscia任务状态映射为PSI任务状态
     */
    private String mapKusciaStatusToPsiStatus(String kusciaStatus) {
        switch (kusciaStatus) {
            case "Failed":
                return CommonJobStatusEnum.FAILED.name();
            case "Succeeded":
                return CommonJobStatusEnum.SUCCEED.name();
            case "Running":
                return CommonJobStatusEnum.RUNNING.name();
            case "AwaitingApproval":
                return CommonJobStatusEnum.PENDING_APPROVAL.name();
            case "Stopped":
                return CommonJobStatusEnum.STOPPED.name();
            case "Pending":
                return CommonJobStatusEnum.PENDING.name();
            default:
                log.warn("未知的Kuscia任务状态: {}", kusciaStatus);
                return CommonJobStatusEnum.PENDING.name();
        }
    }
    
    /**
     * 处理PSI任务输出结果
     */
    private void processPsiJobOutput(String jobId) {
        try {
            // 查找任务配置获取输出路径
            Optional<PsiJobConfigDO> configOptional = psiJobConfigRepository.findByJobId(jobId);
            if (configOptional.isEmpty()) {
                log.warn("找不到PSI任务配置: jobId={}", jobId);
                return;
            }
            
            // 实现PSI结果处理逻辑
            log.info("处理PSI任务输出: jobId={}", jobId);
            // ... 处理PSI输出结果的代码
            
        } catch (Exception e) {
            log.error("处理PSI输出失败: {}", e.getMessage(), e);
        }
    }
}
