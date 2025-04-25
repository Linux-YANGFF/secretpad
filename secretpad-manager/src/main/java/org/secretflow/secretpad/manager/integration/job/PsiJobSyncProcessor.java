package org.secretflow.secretpad.manager.integration.job;

import org.secretflow.secretpad.common.util.ProtoUtils;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.PsiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;

import com.google.common.base.Strings;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * PSI任务状态同步处理器
 * 也负责联合预测(FI)任务的PSI阶段状态同步
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Slf4j
@Component
public class PsiJobSyncProcessor {

    @Resource
    private PsiProjectJobRepository psiProjectJobRepository;
    
    @Resource
    private PsiJobConfigRepository psiJobConfigRepository;
    
    @Resource
    private FiProjectJobRepository fiProjectJobRepository;
    
    @Resource
    private FiJobConfigRepository fiJobConfigRepository;
    
    @Resource
    private ApplicationEventPublisher eventPublisher;
    
    // 任务类型标识
    private static final String TYPE_PSI = "PSI";
    private static final String TYPE_FI_PSI = "FI_PSI";
    
    /**
     * 尝试处理PSI或联合预测PSI阶段任务状态更新
     * 
     * @param response Kuscia任务事件响应
     * @return 是否成功处理
     */
    public boolean tryProcessPsiJob(final Job.WatchJobEventResponse response) {
        if (response == null || response.getObject() == null) {
            return false;
        }
        
        final String jobId = response.getObject().getJobId();
        
        // 确定任务类型
        final String jobType = determineJobType(jobId);
        
        if (TYPE_PSI.equals(jobType)) {
            // 处理普通PSI任务
            return processPsiJob(response);
        } else if (TYPE_FI_PSI.equals(jobType)) {
            // 处理联合预测PSI阶段任务
            return processFiPsiJob(response);
        }
        
        log.debug("不是PSI或联合预测PSI任务，或任务不存在: jobId={}", jobId);
        return false;
    }
    
    /**
     * 确定任务类型
     */
    private String determineJobType(String jobId) {
        // 首先检查是否为普通PSI任务
        if (psiProjectJobRepository.findByJobId(jobId).isPresent()) {
            return TYPE_PSI;
        }
        
        // 检查是否为联合预测任务的PSI阶段
        if (fiProjectJobRepository.findByJobId(jobId).isPresent()) {
            return TYPE_FI_PSI;
        }
        
        return "UNKNOWN";
    }
    
    /**
     * 处理普通PSI任务状态
     */
    private boolean processPsiJob(final Job.WatchJobEventResponse response) {
        final String jobId = response.getObject().getJobId();
        
        // 查找PSI任务
        final Optional<PsiProjectJobDO> psiJobOptional = psiProjectJobRepository.findByJobId(jobId);
        if (psiJobOptional.isEmpty()) {
            log.debug("不是PSI任务或任务不存在: jobId={}", jobId);
            return false;
        }
        
        final PsiProjectJobDO psiJob = psiJobOptional.get();
        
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
                handleDeletedPsiEvent(psiJob);
                return true;
                
            case ADDED:
            case MODIFIED:
                handleModifiedPsiEvent(response);
                return true;
                
            default:
                log.error("未知的事件类型: {}", response.getType());
                return false;
        }
    }
    
    /**
     * 处理联合预测PSI阶段状态
     */
    private boolean processFiPsiJob(final Job.WatchJobEventResponse response) {
        final String jobId = response.getObject().getJobId();
        
        // 查找联合预测任务
        final Optional<FiProjectJobDO> fiJobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (fiJobOptional.isEmpty()) {
            log.debug("不是联合预测任务或任务不存在: jobId={}", jobId);
            return false;
        }
        
        final FiProjectJobDO fiJob = fiJobOptional.get();
        
        // 检查任务是否已经处于终态，避免重复处理
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(fiJob.getStatus()) 
                || CommonJobStatusEnum.FAILED.name().equals(fiJob.getStatus())) {
            log.debug("联合预测任务PSI阶段已处于终态，跳过更新: jobId={}, currentStatus={}", jobId, fiJob.getStatus());
            return true;
        }
        
        log.info("处理联合预测任务PSI阶段状态更新: jobId={}, event={}", jobId, ProtoUtils.toJsonString(response));
        
        // 根据事件类型处理
        switch (response.getType()) {
            case DELETED:
                handleDeletedFiPsiEvent(fiJob);
                return true;
                
            case ADDED:
            case MODIFIED:
                handleModifiedFiPsiEvent(response);
                return true;
                
            default:
                log.error("未知的事件类型: {}", response.getType());
                return false;
        }
    }
    
    /**
     * 处理PSI任务删除事件
     */
    private void handleDeletedPsiEvent(final PsiProjectJobDO psiJob) {
        final String oldStatus = psiJob.getStatus();
        final String newStatus = CommonJobStatusEnum.STOPPED.name();
        
        psiJob.setStatus(newStatus);
        psiJob.setGmtModified(LocalDateTime.now());
        psiProjectJobRepository.save(psiJob);
        
        // 发布状态变更事件
        if (!oldStatus.equals(newStatus)) {
            final PsiProjectJobDO.StatusChangeEvent event = 
                new PsiProjectJobDO.StatusChangeEvent(psiJob, oldStatus, newStatus, null);
            eventPublisher.publishEvent(event);
            log.debug("已发布PSI任务状态变更事件: jobId={}, fromStatus={}, toStatus={}", 
                    psiJob.getUpk().getJobId(), oldStatus, newStatus);
        }
        
        log.info("PSI任务已停止: jobId={}", psiJob.getUpk().getJobId());
    }
    
    /**
     * 处理联合预测PSI阶段删除事件
     */
    private void handleDeletedFiPsiEvent(final FiProjectJobDO fiJob) {
        final String oldStatus = fiJob.getStatus();
        final String newStatus = CommonJobStatusEnum.STOPPED.name();
        
        fiJob.setStatus(newStatus);
        fiJob.setGmtModified(LocalDateTime.now());
        fiProjectJobRepository.save(fiJob);
        
        // 发布状态变更事件
        if (!oldStatus.equals(newStatus)) {
            final FiProjectJobDO.StatusChangeEvent event = 
                new FiProjectJobDO.StatusChangeEvent(fiJob, oldStatus, newStatus, null);
            eventPublisher.publishEvent(event);
            log.debug("已发布联合预测PSI阶段状态变更事件: jobId={}, fromStatus={}, toStatus={}", 
                    fiJob.getJobId(), oldStatus, newStatus);
        }
        
        log.info("联合预测PSI阶段已停止: jobId={}", fiJob.getJobId());
    }
    
    /**
     * 处理PSI任务添加或修改事件
     */
    private void handleModifiedPsiEvent(final Job.WatchJobEventResponse response) {
        final Job.JobStatusDetail kusciaJobStatus = response.getObject().getStatus();
        final String jobId = response.getObject().getJobId();
        final String kusciaStatus = kusciaJobStatus.getState();
        final String newStatus = mapKusciaStatusToPsiStatus(kusciaStatus);
        
        log.info("处理PSI任务状态更新: jobId={}, kusciaStatus={}, mappedStatus={}", 
                jobId, kusciaStatus, newStatus);
        
        // 查询PSI任务信息
        final Optional<PsiProjectJobDO> psiJobOpt = psiProjectJobRepository.findByJobId(jobId);
        if (psiJobOpt.isEmpty()) {
            log.warn("找不到PSI任务记录: jobId={}", jobId);
            return;
        }
        
        final PsiProjectJobDO psiJob = psiJobOpt.get();
        final String oldStatus = psiJob.getStatus();
        
        // 如果状态没变，不处理
        if (newStatus.equals(oldStatus)) {
            return;
        }
        
        // 获取任务结束时间
        final boolean hasEndTime = !Strings.isNullOrEmpty(kusciaJobStatus.getEndTime());
        
        // 如果是终态（成功或失败）且没有结束时间，则不更新状态
        // 这可以防止因为Kuscia多次回调导致的重复记录
        if ((CommonJobStatusEnum.SUCCEED.name().equals(newStatus) || 
             CommonJobStatusEnum.FAILED.name().equals(newStatus)) && 
            !hasEndTime) {
            return;
        }
        
        // 更新状态
        psiJob.setStatus(newStatus);
        
        // 如果任务失败，获取错误信息
        String errMsg = "";
        if (CommonJobStatusEnum.FAILED.name().equals(newStatus)) {
            errMsg = extractTaskErrorMessage(kusciaJobStatus);
            psiJob.setErrMsg(errMsg);
        }
        
        // 更新任务信息
        psiProjectJobRepository.save(psiJob);
        log.info("PSI任务状态已更新: jobId={}, fromStatus={}, toStatus={}", 
                jobId, oldStatus, newStatus);
                
        // 发布状态变更事件 - 仅在有结束时间时发布终态事件
        if ((CommonJobStatusEnum.SUCCEED.name().equals(newStatus) || 
            CommonJobStatusEnum.FAILED.name().equals(newStatus)) && 
            hasEndTime) {
            psiJob.setFinishedTime(LocalDateTime.now());
            psiProjectJobRepository.save(psiJob);
            // 发布任务状态变更事件
            final PsiProjectJobDO.StatusChangeEvent event = 
                    new PsiProjectJobDO.StatusChangeEvent(psiJob, oldStatus, newStatus, extractDetailedErrorMessage(kusciaJobStatus));
            eventPublisher.publishEvent(event);
            log.debug("已发布PSI任务状态变更事件: jobId={}, fromStatus={}, toStatus={}", 
                    jobId, oldStatus, newStatus);
        } else {
            // 非终态或没有结束时间的状态变更也发布事件，但可能不会被记录到日志
            final PsiProjectJobDO.StatusChangeEvent event = 
                    new PsiProjectJobDO.StatusChangeEvent(psiJob, oldStatus, newStatus, extractDetailedErrorMessage(kusciaJobStatus));
            eventPublisher.publishEvent(event);
            log.debug("已发布PSI任务状态变更事件(非终态): jobId={}, fromStatus={}, toStatus={}", 
                    jobId, oldStatus, newStatus);
        }
    }
    
    /**
     * 处理联合预测PSI阶段添加或修改事件
     */
    private void handleModifiedFiPsiEvent(final Job.WatchJobEventResponse response) {
        final Job.JobStatusDetail kusciaJobStatus = response.getObject().getStatus();
        final String jobId = response.getObject().getJobId();
        final String kusciaStatus = kusciaJobStatus.getState();
        
        // 将Kuscia状态映射为FI PSI状态
        final String newStatus = mapKusciaStatusToFiPsiStatus(kusciaStatus);
        
        log.info("处理联合预测PSI阶段状态更新: jobId={}, kusciaStatus={}, mappedStatus={}", 
                jobId, kusciaStatus, newStatus);
        
        // 查询联合预测任务信息
        final Optional<FiProjectJobDO> fiJobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (fiJobOpt.isEmpty()) {
            log.warn("找不到联合预测任务记录: jobId={}", jobId);
            return;
        }
        
        final FiProjectJobDO fiJob = fiJobOpt.get();
        final String oldStatus = fiJob.getStatus();
        
        // // 如果状态没变或者已经是PSI完成状态，不处理
        // if (newStatus.equals(oldStatus) || CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(oldStatus)) {
        //     return;
        // }
        
        // 获取任务结束时间
        final boolean hasEndTime = !Strings.isNullOrEmpty(kusciaJobStatus.getEndTime());
        
        // 如果是终态（成功=FI_PSI_COMPLETED或失败）且没有结束时间，则不更新状态
        if ((CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(newStatus) || 
             CommonJobStatusEnum.FAILED.name().equals(newStatus)) && 
            !hasEndTime) {
            return;
        }
        
        // 更新状态
        fiJob.setStatus(newStatus);
        
        // 如果任务失败，获取错误信息
        String errMsg = "";
        if (CommonJobStatusEnum.FAILED.name().equals(newStatus)) {
            errMsg = extractTaskErrorMessage(kusciaJobStatus);
            fiJob.setErrMsg(errMsg);
        }
        
        // 更新任务信息
        fiProjectJobRepository.save(fiJob);
        log.info("联合预测PSI阶段状态已更新: jobId={}, fromStatus={}, toStatus={}", 
                jobId, oldStatus, newStatus);
                
        // 发布状态变更事件 - 仅在有结束时间时发布终态事件
        if ((CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(newStatus) || 
            CommonJobStatusEnum.FAILED.name().equals(newStatus)) && 
            hasEndTime) {
            
            // 如果是成功状态，设置完成时间，但不是整个任务的完成时间
            // 仅表示PSI阶段完成，整个任务还需要继续训练
            if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(newStatus)) {
                // 不设置finishedTime，因为整个任务还未完成
                log.info("联合预测PSI阶段已完成，任务将进入联合训练阶段: jobId={}", jobId);
            } else if (CommonJobStatusEnum.FAILED.name().equals(newStatus)) {
                // 失败时才设置finishedTime
                fiJob.setFinishedTime(LocalDateTime.now());
                fiProjectJobRepository.save(fiJob);
            }
            
            // 发布任务状态变更事件
            final FiProjectJobDO.StatusChangeEvent event = 
                    new FiProjectJobDO.StatusChangeEvent(fiJob, oldStatus, newStatus, extractDetailedErrorMessage(kusciaJobStatus));
            eventPublisher.publishEvent(event);
            log.debug("已发布联合预测PSI阶段状态变更事件: jobId={}, fromStatus={}, toStatus={}", 
                    jobId, oldStatus, newStatus);
        } else {
            // 非终态或没有结束时间的状态变更也发布事件
            final FiProjectJobDO.StatusChangeEvent event = 
                    new FiProjectJobDO.StatusChangeEvent(fiJob, oldStatus, newStatus, extractDetailedErrorMessage(kusciaJobStatus));
            eventPublisher.publishEvent(event);
            log.debug("已发布联合预测PSI阶段状态变更事件(非终态): jobId={}, fromStatus={}, toStatus={}", 
                    jobId, oldStatus, newStatus);
        }
    }

    /**
     * 提取任务级别的错误信息 - 用于数据库存储
     */
    private String extractTaskErrorMessage(final Job.JobStatusDetail status) {
        if (status.getTasksCount() > 0) {
            final Job.TaskStatus taskStatus = status.getTasks(0);
            if (!Strings.isNullOrEmpty(taskStatus.getErrMsg())) {
                return taskStatus.getErrMsg();
            }
        }
        
        // 如果没有任务级别错误信息，回退到顶层错误信息
        return status.getErrMsg();
    }
    
    /**
     * 提取详细的参与方错误信息 - 用于日志记录
     */
    private String extractDetailedErrorMessage(final Job.JobStatusDetail status) {
        // 1. 先尝试获取参与方错误信息（本方节点）
        if (status.getTasksCount() > 0) {
            final Job.TaskStatus taskStatus = status.getTasks(0);
            
            // 遍历所有参与方，查找有错误信息的参与方
            for (int i = 0; i < taskStatus.getPartiesCount(); i++) {
                final Job.PartyStatus partyStatus = taskStatus.getParties(i);
                if (!Strings.isNullOrEmpty(partyStatus.getErrMsg())) {
                    // 直接返回参与方错误信息，不做额外拼接
                    return partyStatus.getErrMsg();
                }
            }
            
            // 如果没有找到参与方错误，则使用任务级错误
            if (!Strings.isNullOrEmpty(taskStatus.getErrMsg())) {
                return taskStatus.getErrMsg();
            }
        }
        
        // 如果以上都没有错误信息，使用顶层错误
        return status.getErrMsg();
    }
    
    /**
     * 将Kuscia任务状态映射为PSI任务状态
     */
    private String mapKusciaStatusToPsiStatus(final String kusciaStatus) {
        switch (kusciaStatus) {
            case "Failed":
                return CommonJobStatusEnum.FAILED.name();
            case "Succeeded":
                return CommonJobStatusEnum.SUCCEED.name();
            case "Running":
                return CommonJobStatusEnum.RUNNING.name();
            case "AwaitingApproval":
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
     * 将Kuscia任务状态映射为联合预测PSI阶段状态
     */
    private String mapKusciaStatusToFiPsiStatus(final String kusciaStatus) {
        switch (kusciaStatus) {
            case "Failed":
                return CommonJobStatusEnum.FAILED.name();
            case "Succeeded":
                // 对于联合预测任务，PSI成功后状态为FI_PSI_COMPLETED而不是SUCCEED
                return CommonJobStatusEnum.FI_PSI_COMPLETED.name();
            case "Running":
                return CommonJobStatusEnum.RUNNING.name();
            case "AwaitingApproval":
            case "Stopped":
                return CommonJobStatusEnum.STOPPED.name();
            case "Pending":
                return CommonJobStatusEnum.PENDING.name();
            default:
                log.warn("未知的Kuscia任务状态: {}", kusciaStatus);
                return CommonJobStatusEnum.PENDING.name();
        }
    }
}
