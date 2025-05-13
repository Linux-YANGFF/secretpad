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
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.job.JobContext;
import org.secretflow.secretpad.service.job.convert.PsiKusciaJobConverter;
import org.secretflow.secretpad.manager.integration.job.AbstractJobManager;
import org.secretflow.secretpad.service.fi.manager.FiPsiTemplateManager;
import org.secretflow.secretpad.service.job.convert.FiKusciaJobConverter;
import org.secretflow.secretpad.service.EnvService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.ApplicationEventPublisher;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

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
    private FiKusciaJobConverter fiKusciaJobConverter;

    @Resource
    private AbstractJobManager jobManager;

    @Resource
    private PsiProjectJobRepository psiProjectJobRepository;
    
    @Resource
    private FiProjectJobRepository fiProjectJobRepository;
    
    @Resource
    private PsiJobConfigRepository psiJobConfigRepository;
    
    @Resource
    private FiJobConfigRepository fiJobConfigRepository;

    @Resource
    private ProjectJobLogService projectJobLogService;

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private EnvService envService;

    @Resource
    private FiPsiTemplateManager fiPsiTemplateManager;

    @Resource
    private ApplicationEventPublisher eventPublisher;

    @Override
    public void doHandler(String jobId, String projectId) {
        log.info("开始提交任务: {}, 项目类型: {}", jobId, projectId);

        // 记录当前状态用于事件发布
        String fromStatus = null;

        // 如果任务已完成，跳过处理
        if (JobContext.isAlreadyCompleted()) {
            log.info("任务已完成，跳过提交处理: {}", jobId);
            
            // 继续处理链
            if (next != null) {
                next.doHandler(jobId, projectId);
            }
            return;
        }

        try {
            if (DatatableConstants.PSI_PROJECT_ID.equals(projectId)) {
                // 获取PSI任务原始状态
                Optional<PsiProjectJobDO> psiJobOptional = psiProjectJobRepository.findByJobId(jobId);
                if (psiJobOptional.isPresent()) {
                    fromStatus = psiJobOptional.get().getStatus();
                }
                
                // 处理PSI任务
                handlePsiJob(jobId);
            } else if (DatatableConstants.FI_PROJECT_ID.equals(projectId)) {
                // 获取FI任务原始状态
                Optional<FiProjectJobDO> fiJobOptional = fiProjectJobRepository.findByJobId(jobId);
                if (fiJobOptional.isPresent()) {
                    fromStatus = fiJobOptional.get().getStatus();
                }
                
                // 处理联合预测任务
                handleFiJob(jobId);
            } else {
                log.error("不支持的项目类型: {}", projectId);
                throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, "不支持的项目类型: " + projectId);
            }
            
            // 继续处理链
            if (next != null) {
                next.doHandler(jobId, projectId);
            }
        } catch (Exception e) {
            log.error("提交任务失败: {}", e.getMessage(), e);
            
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
                    
                    // 记录日志
                    projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobId, projectId, "任务提交失败: " + errorMsg);
                    
                    log.info("PSI任务提交失败，已更新状态: jobId={}", jobId);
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
                    
                    // 记录日志
                    projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobId, projectId, "任务提交失败: " + errorMsg);
                    
                    log.info("联合预测任务提交失败，已更新状态: jobId={}", jobId);
                }
            }
            
            throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, errorMsg);
        }
    }
    
    /**
     * 处理PSI任务
     */
    private void handlePsiJob(String jobId) {
        // 从上下文获取数据
        PsiProjectJobDO jobDO = JobContext.getJobDO();
        PsiJobConfigDO jobConfig = JobContext.getJobConfig();

        // 检查是否为发起方节点，只有发起方节点提交任务
        if (!envService.isCurrentNodeEnvironment(jobConfig.getInitiatorNodeId())) {
            log.info("当前节点不是任务发起方，跳过提交: jobId={}, initiator={}, currentNode={}", 
                    jobId, jobConfig.getInitiatorNodeId(), envService.getPlatformNodeId());
            return;
        }

        // 构建Kuscia请求
        var request = psiKusciaJobConverter.convert(jobId, jobConfig);
        JobContext.setKusciaRequest(request);

        // 提交任务到Kuscia
        jobManager.createJob(request);

        // 发布任务状态变更事件
        final PsiProjectJobDO.StatusChangeEvent event = 
        new PsiProjectJobDO.StatusChangeEvent(jobDO, jobDO.getStatus(), CommonJobStatusEnum.RUNNING.name(), "");
        eventPublisher.publishEvent(event);

        // 更新任务状态
        jobDO.setStatus(CommonJobStatusEnum.RUNNING.name());
        jobDO.setStartTime(LocalDateTime.now());
        jobDO.setGmtModified(LocalDateTime.now());
        psiProjectJobRepository.save(jobDO);

        log.info("PSI任务提交成功: {}", jobId);
    }
    
    /**
     * 处理联合预测任务
     */
    private void handleFiJob(String jobId) {
        // 查找任务和配置
        Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (jobOptional.isEmpty()) {
            log.error("找不到联合预测任务: {}", jobId);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "找不到联合预测任务: " + jobId);
        }
        FiProjectJobDO job = jobOptional.get();

         Optional<FiJobConfigDO> configOptional = fiJobConfigRepository.findByJobId(jobId);
         if (configOptional.isEmpty()) {
             log.error("找不到联合预测任务配置: {}", jobId);
             throw SecretpadException.of(JobErrorCode.JOB_CONFIG_NOT_FOUND, "找不到联合预测任务配置");
         }
         FiJobConfigDO config = configOptional.get();

        // 如果任务已处于预测阶段，跳过任务提交
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(job.getStatus())) {
            log.info("联合预测任务已处于预测阶段，跳过任务提交: {}", jobId);
            // 继续执行责任链中下一个处理器
            if (next != null) {
                next.doHandler(jobId, DatatableConstants.FI_PROJECT_ID);
            }
            return;
        }
        
        // 检查是否为发起方节点，只有发起方节点提交任务
        if (!envService.isCurrentNodeEnvironment(config.getInitiatorNodeId())) {
            log.info("当前节点不是任务发起方，跳过提交: jobId={}, initiator={}, currentNode={}", 
                    jobId, config.getInitiatorNodeId(), envService.getPlatformNodeId());
            return;
        }
        
        try {
            // 直接构建Kuscia请求
            var request = fiKusciaJobConverter.convert(jobId, config);
            
            // 提交任务到Kuscia
            jobManager.createJob(request);

            // 发布任务状态变更事件
            final FiProjectJobDO.StatusChangeEvent event = 
                    new FiProjectJobDO.StatusChangeEvent(job, job.getStatus(), CommonJobStatusEnum.RUNNING.name(), "");
            eventPublisher.publishEvent(event);
            
            // 更新任务状态
            job.setStatus(CommonJobStatusEnum.RUNNING.name());
            job.setStartTime(LocalDateTime.now());
            job.setGmtModified(LocalDateTime.now());
            fiProjectJobRepository.save(job);
            
            log.info("联合预测任务提交成功: {}", jobId);
        } catch (Exception e) {
            log.error("联合预测任务提交失败: {}", e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, "联合预测任务提交失败: " + e.getMessage());
        }
    }

    @Override
    public int getOrder() {
        return 2;
    }
}
