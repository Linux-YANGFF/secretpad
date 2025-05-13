package org.secretflow.secretpad.service.job.chain;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.PsiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.job.JobContext;
import org.secretflow.secretpad.service.constant.DatatableConstants;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 任务校验处理器 - 验证任务状态和配置
 * 
 * @author yangfangfan
 * @date 2025/03/18
 */
@Slf4j
@Component
public class JobValidateHandler extends AbstractJobHandler {

    @Resource
    private PsiProjectJobRepository psiProjectJobRepository;

    @Resource
    private PsiJobConfigRepository psiJobConfigRepository;
    
    @Resource
    private FiProjectJobRepository fiProjectJobRepository;

    @Resource
    private FiJobConfigRepository fiJobConfigRepository;

    @Resource
    private ProjectJobLogService projectJobLogService;

    @Resource
    private ApplicationEventPublisher eventPublisher;

    @Override
    public void doHandler(String jobId, String projectId) {
        log.info("验证任务状态: {}, 项目类型: {}", jobId, projectId);
        
        // 记录当前状态用于事件发布
        String fromStatus = null;
        
        try {
            if (DatatableConstants.PSI_PROJECT_ID.equals(projectId)) {
                // 获取PSI任务原始状态
                Optional<PsiProjectJobDO> psiJobOptional = psiProjectJobRepository.findByJobId(jobId);
                if (psiJobOptional.isPresent()) {
                    fromStatus = psiJobOptional.get().getStatus();
                }
                
                // 处理PSI任务
                validatePsiJob(jobId);
            } else if (DatatableConstants.FI_PROJECT_ID.equals(projectId)) {
                // 获取FI任务原始状态
                Optional<FiProjectJobDO> fiJobOptional = fiProjectJobRepository.findByJobId(jobId);
                if (fiJobOptional.isPresent()) {
                    fromStatus = fiJobOptional.get().getStatus();
                }
                
                // 处理联合预测任务
                validateFiJob(jobId);
            } else {
                log.error("不支持的项目类型: {}", projectId);
                throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, "不支持的项目类型: " + projectId);
            }
            
            // 继续处理链
            if (next != null) {
                next.doHandler(jobId, projectId);
            }
        } catch (Exception e) {
            log.error("任务校验失败: {}", e.getMessage(), e);
            
            String errorMsg = e.getMessage();
            
            // 更新任务状态为失败
            if (DatatableConstants.PSI_PROJECT_ID.equals(projectId)) {
                // 处理PSI任务失败
                Optional<PsiProjectJobDO> psiJobOptional = psiProjectJobRepository.findByJobId(jobId);
                if (psiJobOptional.isPresent()) {
                    PsiProjectJobDO psiJob = psiJobOptional.get();
                    
                    // 更新状态为失败
                    psiJob.setStatus(CommonJobStatusEnum.FAILED.name());
                    psiJob.setErrMsg(errorMsg);
                    psiJob.setGmtModified(LocalDateTime.now());
                    
                    // 发布状态变更事件
                    final PsiProjectJobDO.StatusChangeEvent event = 
                        new PsiProjectJobDO.StatusChangeEvent(psiJob, fromStatus, CommonJobStatusEnum.FAILED.name(), errorMsg);
                    eventPublisher.publishEvent(event);
                    
                    // 保存更新后的任务
                    psiProjectJobRepository.save(psiJob);
                    
                    log.info("PSI任务验证失败，已更新状态: jobId={}", jobId);
                }
            } else if (DatatableConstants.FI_PROJECT_ID.equals(projectId)) {
                // 处理联合预测任务失败
                Optional<FiProjectJobDO> fiJobOptional = fiProjectJobRepository.findByJobId(jobId);
                if (fiJobOptional.isPresent()) {
                    FiProjectJobDO fiJob = fiJobOptional.get();
                    
                    // 更新状态为失败
                    fiJob.setStatus(CommonJobStatusEnum.FAILED.name());
                    fiJob.setErrMsg(errorMsg);
                    fiJob.setGmtModified(LocalDateTime.now());
                    
                    // 发布状态变更事件
                    final FiProjectJobDO.StatusChangeEvent event = 
                        new FiProjectJobDO.StatusChangeEvent(fiJob, fromStatus, CommonJobStatusEnum.FAILED.name(), errorMsg);
                    eventPublisher.publishEvent(event);
                    
                    // 保存更新后的任务
                    fiProjectJobRepository.save(fiJob);
                    
                    log.info("联合预测任务验证失败，已更新状态: jobId={}", jobId);
                }
            }
            
            // 重新抛出异常以终止处理链
            throw e;
        }
    }
    
    /**
     * 验证PSI任务状态
     */
    private void validatePsiJob(String jobId) {
        // 查找任务
        Optional<PsiProjectJobDO> jobOptional = psiProjectJobRepository.findByJobId(jobId);
        if (jobOptional.isEmpty()) {
            log.error("找不到PSI任务: {}", jobId);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "找不到PSI任务: " + jobId);
        }

        PsiProjectJobDO jobDO = jobOptional.get();
        
        // 检查任务是否已经成功完成 - 不作为错误处理
        if (CommonJobStatusEnum.SUCCEED.name().equals(jobDO.getStatus())) {
            log.info("任务已经成功完成，无需重复执行: {}", jobId);
            // 设置已完成标志和消息
            JobContext.setJobDO(jobDO);
            JobContext.setAlreadyCompleted(true);
            JobContext.setCompletionMessage("任务已经成功完成，无需重复执行");
            return;
        }

        // 检查任务状态
        if (!CommonJobStatusEnum.APPROVE.name().equals(jobDO.getStatus())) {
            log.error("任务状态不正确，无法启动. jobId={}, 当前状态={}", jobId, jobDO.getStatus());
            throw SecretpadException.of(JobErrorCode.JOB_STATUS_ERROR, 
                "任务必须是已审批状态才能启动，当前状态: " + jobDO.getStatus());
        }

        // 查找任务配置
        Optional<PsiJobConfigDO> configOptional = psiJobConfigRepository.findByJobId(jobId);
        if (configOptional.isEmpty()) {
            log.error("找不到任务配置: {}", jobId);
            throw SecretpadException.of(JobErrorCode.JOB_CONFIG_NOT_FOUND, "找不到任务配置");
        }

        // 存入上下文
        JobContext.setJobDO(jobDO);
        JobContext.setJobConfig(configOptional.get());
    }
    
    /**
     * 验证联合预测任务状态
     */
    private void validateFiJob(String jobId) {
        // 查找任务
        Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (jobOptional.isEmpty()) {
            log.error("找不到联合预测任务: {}", jobId);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "找不到联合预测任务: " + jobId);
        }

        FiProjectJobDO jobDO = jobOptional.get();
        
        // 检查任务是否已经成功完成 - 不作为错误处理
        if (CommonJobStatusEnum.SUCCEED.name().equals(jobDO.getStatus())) {
            log.info("联合预测任务已经成功完成，无需重复执行: {}", jobId);
            // 暂时不使用JobContext，后续可以添加FiJobContext
            return;
        }

        // 获取当前任务状态
        String currentStatus = jobDO.getStatus();
        
        // 判断当前处理场景
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(currentStatus)) {
            // 当前是预测阶段，任务状态必须是FI_PSI_COMPLETED
            log.info("验证联合预测任务预测阶段: {}, 当前状态: {}", jobId, currentStatus);
            // 状态已经是FI_PSI_COMPLETED，验证通过
        } else if (CommonJobStatusEnum.APPROVE.name().equals(currentStatus)) {
            // 当前是隐私求交阶段，任务状态必须是APPROVE
            log.info("验证联合预测任务隐私求交阶段: {}, 当前状态: {}", jobId, currentStatus);
            // 状态已经是APPROVE，验证通过
        } else {
            // 其他状态都不符合要求
            log.error("联合预测任务状态不正确，无法启动. jobId={}, 当前状态={}", jobId, currentStatus);
            throw SecretpadException.of(JobErrorCode.JOB_STATUS_ERROR, 
                "任务状态不正确，当前状态: " + currentStatus + "，需要是已审批或隐私求交完成状态");
        }
    }

    @Override
    public int getOrder() {
        return 1;
    }
}