package org.secretflow.secretpad.service.job.chain;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.job.JobContext;
import org.secretflow.secretpad.service.job.convert.PsiKusciaJobConverter;
import org.secretflow.secretpad.manager.integration.job.AbstractJobManager;
import org.secretflow.secretpad.service.constant.DatatableConstants;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 任务提交处理器 - 将任务提交到Kuscia执行
 * 
 * @author yangfangfan
 * @date 2025/03/18
 */
@Slf4j
@Component
public class JobSubmitHandler extends AbstractJobHandler {

    @Resource
    private PsiKusciaJobConverter psiKusciaJobConverter;

    @Resource
    private AbstractJobManager jobManager;

    @Resource
    private PsiProjectJobRepository psiProjectJobRepository;

    @Resource
    private ProjectJobLogService projectJobLogService;

    @Override
    public void doHandler(String jobId) {
        log.info("开始提交任务: {}", jobId);

        // 如果任务已完成，跳过处理
        if (JobContext.isAlreadyCompleted()) {
            log.info("任务已完成，跳过提交处理: {}", jobId);
            
            // 继续处理链
            if (next != null) {
                next.doHandler(jobId);
            }
            return;
        }

        try {
            // 从上下文获取数据
            PsiProjectJobDO jobDO = JobContext.getJobDO();
            PsiJobConfigDO jobConfig = JobContext.getJobConfig();

            // 构建Kuscia请求
            var request = psiKusciaJobConverter.convert(jobId, jobConfig);
            JobContext.setKusciaRequest(request);

            // 提交任务到Kuscia
            jobManager.createJob(request);

            // 更新任务状态
            jobDO.setStatus(CommonJobStatusEnum.RUNNING.name());
            jobDO.setStartTime(LocalDateTime.now());
            jobDO.setGmtModified(LocalDateTime.now());
            psiProjectJobRepository.save(jobDO);

            log.info("任务提交成功: {}", jobId);

            // 继续处理链
            if (next != null) {
                next.doHandler(jobId);
            }
        } catch (Exception e) {
            log.error("提交任务失败: {}", e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, e.getMessage());
        }
    }

    @Override
    public int getOrder() {
        return 2;
    }
}
