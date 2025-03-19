package org.secretflow.secretpad.service.job.chain;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.PsiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.job.JobContext;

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
    private ProjectJobLogService projectJobLogService;

    @Override
    public void doHandler(String jobId) {
        log.info("验证任务状态: {}", jobId);

        try {
            // 查找任务
            Optional<PsiProjectJobDO> jobOptional = psiProjectJobRepository.findByJobId(jobId);
            if (jobOptional.isEmpty()) {
                log.error("找不到任务: {}", jobId);
                throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "找不到任务: " + jobId);
            }

            PsiProjectJobDO jobDO = jobOptional.get();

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

            // 记录日志
            projectJobLogService.addJobLog(jobId, "PSI", "任务校验通过", 
                ProjectJobLogService.LogLevel.INFO, ProjectJobLogService.TaskPhase.EXECUTION, null);

            // 继续处理链
            if (next != null) {
                next.doHandler(jobId);
            }
        } catch (Exception e) {
            log.error("任务校验失败: {}", e.getMessage(), e);
            throw e;
        }
    }

    @Override
    public int getOrder() {
        return 1;
    }
}