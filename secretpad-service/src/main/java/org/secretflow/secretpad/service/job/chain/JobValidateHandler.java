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
import org.springframework.stereotype.Component;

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

    @Override
    public void doHandler(String jobId, String projectId) {
        log.info("验证任务状态: {}, 项目类型: {}", jobId, projectId);

        try {
            if (DatatableConstants.PSI_PROJECT_ID.equals(projectId)) {
                // 处理PSI任务
                validatePsiJob(jobId);
            } else if (DatatableConstants.FI_PROJECT_ID.equals(projectId)) {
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

        // 查找任务配置
        Optional<FiJobConfigDO> configOptional = fiJobConfigRepository.findByJobId(jobId);
        if (configOptional.isEmpty()) {
            log.error("找不到联合预测任务配置: {}", jobId);
            throw SecretpadException.of(JobErrorCode.JOB_CONFIG_NOT_FOUND, "找不到联合预测任务配置");
        }

        // 暂时不使用JobContext，后续可以添加FiJobContext
    }

    @Override
    public int getOrder() {
        return 1;
    }
}