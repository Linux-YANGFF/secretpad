package org.secretflow.secretpad.manager.integration.job;

import org.secretflow.secretpad.common.util.ProtoUtils;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.ProjectResultDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.ProjectResultRepository;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.model.ResultKind;
import org.secretflow.secretpad.common.util.DeploymentModeUtils;
import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.util.JsonUtils;

import com.google.common.base.Strings;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;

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
    private ProjectResultRepository projectResultRepository;
    
    @Resource
    private FiProjectJobRepository fiProjectJobRepository;
    
    @Resource
    private ApplicationEventPublisher eventPublisher;
    
    @Value("${secretpad.platform-type}")
    private String platformType;
    
    @Value("${secretpad.node-id:}")
    private String nodeId;
    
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
        
        log.info("不是PSI或联合预测PSI任务，或任务不存在: jobId={}", jobId);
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

        if (psiJob.isFinished()) {
            log.info("PSI job already finished, skip status sync to prevent loop: jobId={}, currentStatus={}, kusciaStatus={}", 
                    jobId, psiJob.getStatus(), response.getObject().getStatus().getState());
            return true;
        }

        // 根据部署模式检查是否应该处理状态更新
        if (!shouldProcessJobStatusUpdate(nodeId, psiJob.getInitiatorNodeId())) {
            log.debug("当前节点无需处理状态更新: jobId={}, initiator={}, currentNode={}", 
                jobId, psiJob.getInitiatorNodeId(), nodeId);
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
            return false;
        }
        
        final FiProjectJobDO fiJob = fiJobOptional.get();
        
        // CRITICAL FIX: 检查任务是否已经处于终态，防止死循环
        // 场景：任务在 FI_PSI_COMPLETED 后失败（如 Serving 创建失败），状态变为 FAILED
        // 但 Kuscia 的 PSI job 仍然是 Succeeded，会不断触发状态同步，导致死循环
        if (fiJob.isFinished()) {
            log.info("FI job already finished, skip PSI status sync to prevent loop: jobId={}, currentStatus={}, kusciaStatus={}", 
                    jobId, fiJob.getStatus(), response.getObject().getStatus().getState());
            return true;  // 返回 true 表示已处理，避免后续逻辑继续执行
        }
        
        // 检查是否应该处理状态更新
        PlatformTypeEnum platformTypeEnum = PlatformTypeEnum.valueOf(platformType);
        String initiatorNodeId = fiJob.getInitiatorNodeIdFromParties();
        
        if (DeploymentModeUtils.isCentralized(platformTypeEnum)) {
            // 中心化模式：中心节点处理所有任务状态更新
            if (!DeploymentModeUtils.isCenter(platformTypeEnum) && !nodeId.equals(initiatorNodeId)) {
                log.debug("边缘节点跳过状态更新: jobId={}, initiator={}, currentNode={}", 
                    jobId, initiatorNodeId, nodeId);
                return true;
            }
        } else {
            // P2P模式：只有发起方处理状态更新
            if (!nodeId.equals(initiatorNodeId)) {
                log.debug("当前节点不是发起方，跳过状态更新: jobId={}, initiator={}, currentNode={}", 
                    jobId, initiatorNodeId, nodeId);
                return true;
            }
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
        String newStatus = psiJob.getRerunFlag() == 1 ? CommonJobStatusEnum.RUNNING.name() : CommonJobStatusEnum.DELETED.name();

        // 发布状态变更事件
        if (!oldStatus.equals(newStatus)) {
            final PsiProjectJobDO.StatusChangeEvent event = 
                new PsiProjectJobDO.StatusChangeEvent(psiJob, oldStatus, newStatus, null);
            eventPublisher.publishEvent(event);
            log.debug("已发布PSI任务状态变更事件: jobId={}, fromStatus={}, toStatus={}",
                    psiJob.getUpk().getJobId(), oldStatus, newStatus);
        }

        psiJob.setStatus(newStatus);
        psiJob.setGmtModified(LocalDateTime.now());
        psiJob.setRerunFlag(0);
        psiProjectJobRepository.save(psiJob);
    }
    
    /**
     * 处理联合预测PSI阶段删除事件
     */
    private void handleDeletedFiPsiEvent(final FiProjectJobDO fiJob) {
        final String oldStatus = fiJob.getStatus();
        final String newStatus = fiJob.getRerunFlag() == 1 ? CommonJobStatusEnum.RUNNING.name() : CommonJobStatusEnum.DELETED.name();
        

        // 发布状态变更事件
        if (!oldStatus.equals(newStatus)) {
            final FiProjectJobDO.StatusChangeEvent event = 
                new FiProjectJobDO.StatusChangeEvent(fiJob, oldStatus, newStatus, null);
            eventPublisher.publishEvent(event);
            log.debug("已发布联合预测PSI阶段状态变更事件: jobId={}, fromStatus={}, toStatus={}", 
                    fiJob.getJobId(), oldStatus, newStatus);
        }

        fiJob.setStatus(newStatus);
        fiJob.setGmtModified(LocalDateTime.now());
        fiJob.setRerunFlag(0);
        fiProjectJobRepository.save(fiJob);

    }
    
    /**
     * 处理PSI任务添加或修改事件
     */
    private void handleModifiedPsiEvent(final Job.WatchJobEventResponse response) {
        final Job.JobStatusDetail kusciaJobStatus = response.getObject().getStatus();
        final String jobId = response.getObject().getJobId();;
        String newStatus = mapKusciaStatusToPsiStatus(kusciaJobStatus.getState());
        
        log.info("处理PSI任务状态更新: jobId={}, kusciaStatus={}, mappedStatus={}", 
                jobId, kusciaJobStatus.getState(), newStatus);
        
        final Optional<PsiProjectJobDO> psiJobOpt = psiProjectJobRepository.findByJobId(jobId);
        if (psiJobOpt.isEmpty()) {
            log.warn("找不到PSI任务记录: jobId={}", jobId);
            return;
        }
        
        final PsiProjectJobDO psiJob = psiJobOpt.get();
        final String oldStatus = psiJob.getStatus();
        final boolean hasEndTime = !Strings.isNullOrEmpty(kusciaJobStatus.getEndTime());
        
        // Check if job is actually stopped when Kuscia returns Failed status
        if (CommonJobStatusEnum.FAILED.name().equals(newStatus) && isJobStopped(kusciaJobStatus, psiJob.getInitiatorNodeId())) {
            newStatus = CommonJobStatusEnum.STOPPED.name();
            log.info("Job status corrected from FAILED to STOPPED based on stage_status_list: jobId={}", jobId);
        }

        if (oldStatus.equals(newStatus)) {
            log.info("PSI status not change: jobId={}, oldStatus={}, newStatus={}", jobId, oldStatus, newStatus);
            return;
        }
        
        // 发布状态变更事件 - 仅在有结束时间时发布终态事件
        if (psiIsFinished(newStatus) && hasEndTime) {

            psiJob.setStatus(newStatus);
            psiJob.setFinishedTime(LocalDateTime.now());

            String errMsg = "";
            if (CommonJobStatusEnum.FAILED.name().equals(newStatus)) {
                errMsg = extractTaskErrorMessage(kusciaJobStatus);
                psiJob.setErrMsg(errMsg);
            }

            final PsiProjectJobDO.StatusChangeEvent event = 
                    new PsiProjectJobDO.StatusChangeEvent(psiJob, oldStatus, newStatus, extractDetailedErrorMessage(kusciaJobStatus));
            eventPublisher.publishEvent(event);
            psiProjectJobRepository.save(psiJob);

           if (CommonJobStatusEnum.SUCCEED.name().equals(newStatus) ) {
                saveProjectResultForPsiJob(psiJob);
            }

            log.info("PSI任务状态已更新: jobId={}, fromStatus={}, toStatus={}", 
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
        String newStatus = mapKusciaStatusToFiPsiStatus(kusciaStatus);
        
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
        
        // CRITICAL: If job already has finishedTime, skip processing to avoid restarting
        if (fiJob.getFinishedTime() != null) {
            log.info("FI job already has finishedTime, skip PSI sync: jobId={}, status={}, finishedTime={}", 
                    jobId, fiJob.getStatus(), fiJob.getFinishedTime());
            return;
        }
        
        // 获取任务结束时间
        final boolean hasEndTime = !Strings.isNullOrEmpty(kusciaJobStatus.getEndTime());
        
        // Check if job is actually stopped when Kuscia returns Failed status
        if (CommonJobStatusEnum.FAILED.name().equals(newStatus) && isJobStopped(kusciaJobStatus, fiJob.getInitiatorNodeIdFromParties())) {
            newStatus = CommonJobStatusEnum.STOPPED.name();
            log.info("FI PSI job status corrected from FAILED to STOPPED based on stage_status_list: jobId={}", jobId);
        }
        
        if (oldStatus.equals(newStatus)) {
            log.info("FI PSI status not change: jobId={}, oldStatus={}, newStatus={}", jobId, oldStatus, newStatus);
            return;
        }
        
        // 如果是终态（成功=FI_PSI_COMPLETED或失败）且有结束时间，则更新状态
        if (fiIsFinished(newStatus) && hasEndTime) {
            // 更新状态
            fiJob.setStatus(newStatus);
            fiJob.setFinishedTime(LocalDateTime.now());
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

            // 发布任务状态变更事件（FiJobOrchestrator 将监听此事件并继续执行）
            final FiProjectJobDO.StatusChangeEvent event = 
            new FiProjectJobDO.StatusChangeEvent(fiJob, oldStatus, newStatus, extractDetailedErrorMessage(kusciaJobStatus));
            eventPublisher.publishEvent(event);
        }
    }

    private boolean psiIsFinished(final String status) {
        return CommonJobStatusEnum.SUCCEED.name().equals(status) ||
               CommonJobStatusEnum.FAILED.name().equals(status) ||
               CommonJobStatusEnum.STOPPED.name().equals(status);
    }

    private boolean fiIsFinished(final String status) {
        return CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(status) ||
               CommonJobStatusEnum.FAILED.name().equals(status) ||
               CommonJobStatusEnum.STOPPED.name().equals(status);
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
        if (status.getTasksCount() > 0) {
            final Job.TaskStatus taskStatus = status.getTasks(0);
            for (int i = 0; i < taskStatus.getPartiesCount(); i++) {
                final Job.PartyStatus partyStatus = taskStatus.getParties(i);
                if (!Strings.isNullOrEmpty(partyStatus.getErrMsg())) {
                    // 直接返回参与方错误信息，不做额外拼接
                    return partyStatus.getErrMsg();
                }
            }
            if (!Strings.isNullOrEmpty(taskStatus.getErrMsg())) {
                return taskStatus.getErrMsg();
            }
        }
        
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
    
    /**
     * Check if the job is actually stopped based on stage_status_list from Kuscia
     * When Kuscia returns Failed status but stage_status_list shows JobStopStageSucceeded for initiator,
     * it means the job was stopped rather than failed
     * 
     * @param kusciaJobStatus Kuscia job status detail
     * @param initiatorNodeId initiator node ID
     * @return true if job is stopped, false otherwise
     */
    private boolean isJobStopped(final Job.JobStatusDetail kusciaJobStatus, final String initiatorNodeId) {
        if (kusciaJobStatus == null || Strings.isNullOrEmpty(initiatorNodeId)) {
            return false;
        }
        
        // Check if Kuscia status is Failed first
        if (!"Failed".equals(kusciaJobStatus.getState())) {
            return false;
        }
        
        // Check stage_status_list for initiator node
        List<Job.PartyStageStatus> stageStatusList = kusciaJobStatus.getStageStatusListList();
        if (stageStatusList == null || stageStatusList.isEmpty()) {
            return false;
        }
        
        // Find initiator node's stage status
        for (Job.PartyStageStatus partyStageStatus : stageStatusList) {
            if (initiatorNodeId.equals(partyStageStatus.getDomainId())) {
                // If initiator's stage status is JobStopStageSucceeded, it means job was stopped
                return "JobStopStageSucceeded".equals(partyStageStatus.getState());
            }
        }
        
        return false;
    }

    /**
     * 根据部署模式判断是否应该处理任务状态更新
     * @param currentNodeId 当前节点ID
     * @param initiatorNodeId 发起方节点ID
     * @return 是否应该处理
     */
    private boolean shouldProcessJobStatusUpdate(final String currentNodeId, final String initiatorNodeId) {
        PlatformTypeEnum platformTypeEnum = PlatformTypeEnum.valueOf(platformType);
        return DeploymentModeUtils.shouldProcessJobStatusUpdate(platformTypeEnum, currentNodeId, initiatorNodeId);
    }

    /**
     * Save project result for PSI job to database
     * 
     * @param psiJob PSI project job data object
     */
    @Transactional(rollbackFor = Exception.class)
    private void saveProjectResultForPsiJob(PsiProjectJobDO psiJob) {
        try {
            // Get first output ID from sfOutputIds
            String firstOutputId = getFirstOutputIdFromPsiJob(psiJob);
            if (Strings.isNullOrEmpty(firstOutputId)) {
                log.warn("No output ID found for PSI job: {}", psiJob.getUpk().getJobId());
                return;
            }

            // Get node IDs from PSI job parties
            List<String> nodeIds = psiJob.getNodeIds();
            if (nodeIds == null || nodeIds.isEmpty()) {
                log.warn("No node IDs found for PSI job: {}", psiJob.getUpk().getJobId());
                return;
            }

            // Get receiver node IDs from receiverParties field
            List<String> receiverNodeIds = getReceiverNodeIdsFromPsiJob(psiJob);
            if (receiverNodeIds == null || receiverNodeIds.isEmpty()) {
                log.warn("No receiver node IDs found for PSI job: {}", psiJob.getUpk().getJobId());
                return;
            }

            if (!PlatformTypeEnum.EDGE.equals(PlatformTypeEnum.valueOf(platformType))) {
                // Create and save ProjectResultDO only for receiver parties
                for (String nodeId : receiverNodeIds) {
                    // Ensure the receiver node is a valid participant in the job
                    if (nodeIds.contains(nodeId)) {
                        ProjectResultDO resultDO = ProjectResultDO.builder()
                                .upk(new ProjectResultDO.UPK(
                                        psiJob.getUpk().getProjectId(),
                                        ResultKind.FedTable,
                                        nodeId,
                                        firstOutputId))
                                .taskId(psiJob.getUpk().getJobId())
                                .jobId(psiJob.getUpk().getJobId())
                                .build();
                        projectResultRepository.save(resultDO);
                        log.info("Saved PSI project result for node: {}, datatableId: {}", nodeId, firstOutputId);
                    } else {
                        log.warn("Receiver node {} is not a participant in PSI job: {}", nodeId, psiJob.getUpk().getJobId());
                    }
                }
            } else if (PlatformTypeEnum.EDGE.equals(PlatformTypeEnum.valueOf(platformType))) {
                if (receiverNodeIds.contains(nodeId)) {
                    projectResultRepository.activateProjectResult(nodeId, psiJob.getUpk().getProjectId(), firstOutputId);
                }
            }

        } catch (Exception e) {
            log.error("Failed to save PSI project result for job: {}", psiJob.getUpk().getJobId(), e);
        }
    }

    /**
     * Get first output ID from PSI job
     * 
     * @param psiJob PSI project job
     * @return first output ID or null if not found
     */
    private String getFirstOutputIdFromPsiJob(PsiProjectJobDO psiJob) {
        String sfOutputIds = psiJob.getSfOutputIds();
        if (sfOutputIds == null || sfOutputIds.trim().isEmpty()) {
            log.warn("PSI job has no output IDs: jobId={}", psiJob.getUpk().getJobId());
            return null;
        }
        
        try {
            List<String> outputIds = JsonUtils.toJavaList(sfOutputIds, String.class);
            return outputIds.isEmpty() ? null : outputIds.get(0);
        } catch (Exception e) {
            log.error("Failed to parse PSI job output IDs: jobId={}, sfOutputIds={}", 
                psiJob.getUpk().getJobId(), sfOutputIds, e);
            return null;
        }
    }

    /**
     * Get receiver node IDs from PSI job receiverParties field
     *
     * @param psiJob PSI project job
     * @return list of receiver node IDs
     */
    private List<String> getReceiverNodeIdsFromPsiJob(PsiProjectJobDO psiJob) {
        String receiverParties = psiJob.getReceiverParties();
        if (receiverParties == null || receiverParties.trim().isEmpty()) {
            log.warn("PSI job has no receiver parties: jobId={}", psiJob.getUpk().getJobId());
            return List.of();
        }
        
        try {
            List<String> receivers = JsonUtils.toJavaList(receiverParties, String.class);
            return receivers != null ? receivers : List.of();
        } catch (Exception e) {
            log.error("Failed to parse PSI job receiver parties: jobId={}, receiverParties={}", 
                psiJob.getUpk().getJobId(), receiverParties, e);
            return List.of();
        }
    }

}
