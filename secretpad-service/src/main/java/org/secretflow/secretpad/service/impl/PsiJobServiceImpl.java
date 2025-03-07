package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.constant.JobConstants;
import org.secretflow.secretpad.common.enums.JobStatusEnum;
import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.errorcode.VoteErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.common.util.UUIDUtils;
import org.secretflow.secretpad.manager.integration.job.AbstractJobManager;
import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobOperationEnum;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.CommonProjectJobTaskLogRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.service.ApprovalService;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.converter.KusciaJobConverter;
import org.secretflow.secretpad.service.model.common.JobConfig;
import org.secretflow.secretpad.service.model.common.JobLogsVO;
import org.secretflow.secretpad.service.model.common.JobStatusVO;
import org.secretflow.secretpad.service.model.psi.CreatePsiJobRequest;
import org.secretflow.secretpad.service.model.psi.PsiJobConfig;
import org.secretflow.secretpad.service.model.approval.CommonProjectJobVoteConfig;
import org.secretflow.secretpad.service.util.CommonJobStatusUtils;
import org.secretflow.v1alpha1.kusciaapi.Job;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
public class PsiJobServiceImpl extends AbstractJobServiceImpl<PsiProjectJobDO, JobConfig> implements PsiJobService {

    @Autowired
    private PsiProjectJobRepository psiProjectJobRepository;
    
    @Autowired
    private AbstractJobManager jobManager;
    
    @Autowired
    private KusciaJobConverter kusciaJobConverter;
    
    @Autowired
    private CommonJobStatusUtils jobStatusUtils;
    
    @Autowired
    private ApprovalService approvalService;
    
    @Autowired
    public PsiJobServiceImpl(
            PsiProjectJobRepository psiProjectJobRepository,
            CommonProjectJobTaskLogRepository taskLogRepository,
            ApplicationEventPublisher eventPublisher) {
        super(psiProjectJobRepository, taskLogRepository, eventPublisher);
        this.psiProjectJobRepository = psiProjectJobRepository;
    }
    
    /**
     * 创建PSI任务
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public String createPsiJob(CreatePsiJobRequest request) {
        // 生成任务ID
        String jobId = UUIDUtils.random(8);
        String projectId = "PSI_PROJECT";
        
        // 当前时间
        Date now = new Date();
        
        // 创建任务对象
        PsiProjectJobDO job = PsiProjectJobDO.builder()
                .projectId(projectId)
                .jobId(jobId)
                .name(request.getName())
                .initiatorNodeId(request.getInitiatorNodeId())
                .partnerNodeId(request.getPartnerNodeId())
                .description(request.getDescription())
                .initiatorConfig(JsonUtils.toJSONString(request.getInitiatorConfig()))
                .partnerConfig(JsonUtils.toJSONString(request.getPartnerConfig()))
                .status(CommonJobStatusEnum.PENDING_APPROVAL.name())
                .startTime(now)
                .gmtCreate(now)
                .gmtModified(now)
                .isDeleted(false)
                .build();
        
        // 保存任务
        psiProjectJobRepository.save(job);
        
        // 记录任务创建日志
        CommonProjectJobTaskLogDO logDO = CommonProjectJobTaskLogDO.builder()
                .projectId(projectId)
                .jobId(jobId)
                .log("PSI任务已创建，等待参与方审核")
                .gmtCreate(now)
                .build();
        taskLogRepository.save(logDO);
        
        // 如果发起方和参与方是同一个节点，自动批准任务
        if (request.getInitiatorNodeId().equals(request.getPartnerNodeId())) {
            approveJob(job);
        }
        
        // 创建审批
        if (request.getNeedApproval() && request.getParties().size() > 1) {
            try {
                CommonProjectJobVoteConfig voteConfig = CommonProjectJobVoteConfig.builder()
                        .projectId("PSI") // 任务类型
                        .jobId(jobId)
                        .participants(request.getParties())
                        .build();
                
                approvalService.createApproval(request.getInitiator(), voteConfig, VoteTypeEnum.COMMON_JOB.name());
                
                // 记录任务日志
                addJobTaskLog(jobId, projectId, "创建PSI任务并发起审批");
            } catch (Exception e) {
                log.error("创建PSI任务审批失败: {}", e.getMessage(), e);
                throw SecretpadException.of(VoteErrorCode.VOTE_CREATE_FAILED, e.getMessage());
            }
        } else {
            // 如果不需要审批，直接设置为待运行状态
            job.setStatus(CommonJobStatusEnum.CREATED.name());
            psiProjectJobRepository.save(job);
            
            // 记录任务日志
            addJobTaskLog(jobId, projectId, "创建PSI任务成功");
        }
        
        return jobId;
    }
    
    /**
     * 批准任务
     */
    private void approveJob(PsiProjectJobDO job) {
        try {
            // 更新状态为运行中
            job.setStatus(CommonJobStatusEnum.RUNNING.name());
            job.setGmtModified(new Date());
            psiProjectJobRepository.save(job);
            
            // 转换为Kuscia任务请求
            Job.CreateJobRequest kusciaRequest = kusciaJobConverter.convert(job);
            
            // 提交到Kuscia执行
            jobManager.createJob(kusciaRequest);
            
            // 记录任务启动日志
            CommonProjectJobTaskLogDO logDO = CommonProjectJobTaskLogDO.builder()
                    .projectId(job.getProjectId())
                    .jobId(job.getJobId())
                    .log("PSI任务已批准并开始运行")
                    .gmtCreate(new Date())
                    .build();
            taskLogRepository.save(logDO);
            
        } catch (Exception e) {
            // 更新状态为失败
            job.setStatus(CommonJobStatusEnum.FAILED.name());
            job.setErrMsg("任务启动失败: " + e.getMessage());
            job.setGmtModified(new Date());
            psiProjectJobRepository.save(job);
            
            log.error("Failed to approve and start PSI job {}: {}", job.getJobId(), e.getMessage(), e);
            throw new SecretpadException(JobErrorCode.JOB_START_ERROR, e.getMessage());
        }
    }
    
    /**
     * 获取PSI任务状态
     */
    @Override
    public JobStatusVO getJobStatus(String jobId) {
        // 查询任务
        PsiProjectJobDO job = psiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> new SecretpadException(JobErrorCode.JOB_NOT_FOUND));
        
        // 如果任务还在运行，尝试从Kuscia获取最新状态
        if (CommonJobStatusEnum.RUNNING.name().equals(job.getStatus())) {
            try {
                Job.QueryJobResponse response = jobManager.queryJob(Job.QueryJobRequest.newBuilder()
                        .setJobId(job.getJobId())
                        .build());
                
                // 更新任务状态
                updateJobStatus(job, response);
            } catch (Exception e) {
                log.warn("Failed to query job status from Kuscia for job {}: {}", jobId, e.getMessage());
                // 继续使用数据库中的状态
            }
        }
        
        // 解析配置信息，用于计算进度
        JobConfig initiatorConfig = JobConfig.fromJson(job.getInitiatorConfig());
        
        // 计算任务进度
        double progress = calculateJobProgress(job, initiatorConfig);
        
        // 构建响应对象
        return JobStatusVO.builder()
                .jobId(job.getJobId())
                .status(job.getStatus())
                .errMsg(job.getErrMsg())
                .startTime(job.getStartTime())
                .finishedTime(job.getFinishedTime())
                .progress(progress)
                .build();
    }
    
    /**
     * 计算任务进度
     */
    private double calculateJobProgress(PsiProjectJobDO job, JobConfig config) {
        if (CommonJobStatusEnum.SUCCEEDED.name().equals(job.getStatus())) {
            return 100.0;
        } else if (CommonJobStatusEnum.FAILED.name().equals(job.getStatus()) || 
                   CommonJobStatusEnum.CANCELED.name().equals(job.getStatus()) ||
                   CommonJobStatusEnum.REJECTED.name().equals(job.getStatus())) {
            return 0.0;
        } else if (CommonJobStatusEnum.RUNNING.name().equals(job.getStatus())) {
            // 如果有日志数据，可以尝试解析进度
            List<CommonProjectJobTaskLogDO> logs = taskLogRepository.findByJobIdOrderByGmtCreateAsc(job.getJobId());
            
            // 模拟进度计算逻辑
            if (logs.isEmpty()) {
                return 10.0; // 初始进度
            } else if (logs.size() <= 2) {
                return 30.0; // 准备阶段
            } else if (logs.size() <= 5) {
                return 60.0; // 计算阶段
            } else {
                return 90.0; // 即将完成
            }
        } else if (CommonJobStatusEnum.PENDING_APPROVAL.name().equals(job.getStatus())) {
            return 5.0; // 等待审核
        } else {
            return 0.0;
        }
    }
    
    /**
     * 获取PSI任务日志
     */
    @Override
    public JobLogsVO getJobLogs(String jobId) {
        // 查询任务
        PsiProjectJobDO job = psiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> new SecretpadException(JobErrorCode.JOB_NOT_FOUND));
        
        // 同步最新日志
        syncJobLogs(jobId, job.getProjectId());
        
        // 查询日志
        List<CommonProjectJobTaskLogDO> logDOs = taskLogRepository.findByJobIdOrderByGmtCreateAsc(jobId);
        
        // 提取日志文本
        List<String> logs = logDOs.stream()
                .map(CommonProjectJobTaskLogDO::getLog)
                .collect(Collectors.toList());
        
        // 构建响应对象
        return JobLogsVO.builder()
                .jobId(jobId)
                .status(job.getStatus())
                .logs(logs)
                .build();
    }
    
    /**
     * 同步任务日志
     */
    @Override
    protected void syncJobLogs(String jobId, String projectId) {
        try {
            // 查询Kuscia任务日志
            Job.FetchLogsResponse response = jobManager.fetchLogs(Job.FetchLogsRequest.newBuilder()
                    .setJobId(jobId)
                    .build());
            
            // 检查是否有新日志
            if (response.hasLogs() && !response.getLogs().isEmpty()) {
                // 当前时间
                Date now = new Date();
                
                // 保存日志
                CommonProjectJobTaskLogDO logDO = CommonProjectJobTaskLogDO.builder()
                        .projectId(projectId)
                        .jobId(jobId)
                        .log(response.getLogs())
                        .gmtCreate(now)
                        .build();
                taskLogRepository.save(logDO);
            }
        } catch (Exception e) {
            log.error("Failed to sync logs for job {}: {}", jobId, e.getMessage());
        }
    }
    
    /**
     * 列出项目下的所有PSI任务
     */
    @Override
    public List<JobStatusVO> listJobs(String projectId) {
        // 查询项目下的PSI任务
        List<PsiProjectJobDO> jobs = psiProjectJobRepository.findByProjectId(projectId);
        
        // 转换为视图对象
        return jobs.stream()
                .map(job -> {
                    // 解析配置
                    JobConfig initiatorConfig = JobConfig.fromJson(job.getInitiatorConfig());
                    
                    // 计算进度
                    double progress = calculateJobProgress(job, initiatorConfig);
                    
                    // 构建视图对象
                    return JobStatusVO.builder()
                            .jobId(job.getJobId())
                            .status(job.getStatus())
                            .errMsg(job.getErrMsg())
                            .startTime(job.getStartTime())
                            .finishedTime(job.getFinishedTime())
                            .progress(progress)
                            .build();
                })
                .collect(Collectors.toList());
    }
    
    /**
     * 执行任务操作
     */
    @Override
    @Transactional
    public boolean executeOperation(String jobId, String operation) {
        // 查询任务
        PsiProjectJobDO job = psiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> new SecretpadException(JobErrorCode.JOB_NOT_FOUND));
        
        try {
            CommonJobOperationEnum op = CommonJobOperationEnum.valueOf(operation.toUpperCase());
            CommonJobStatusEnum status = CommonJobStatusEnum.valueOf(job.getStatus());
            
            // 检查操作是否可以执行
            if (!jobStatusUtils.isOperationAllowed(op, status)) {
                throw new SecretpadException(JobErrorCode.JOB_OPERATION_NOT_ALLOWED, 
                        "Operation " + operation + " is not allowed in status " + status);
            }
            
            // 根据操作类型执行不同的处理
            switch (op) {
                case APPROVE:
                    approveJob(job);
                    break;
                    
                case REJECT:
                    job.setStatus(CommonJobStatusEnum.REJECTED.name());
                    job.setFinishedTime(new Date());
                    job.setGmtModified(new Date());
                    psiProjectJobRepository.save(job);
                    break;
                    
                case CANCEL:
                    // 调用Kuscia取消任务
                    jobManager.stopJob(Job.StopJobRequest.newBuilder()
                            .setJobId(jobId)
                            .build());
                    
                    // 更新状态
                    job.setStatus(CommonJobStatusEnum.CANCELED.name());
                    job.setFinishedTime(new Date());
                    job.setGmtModified(new Date());
                    psiProjectJobRepository.save(job);
                    break;
                    
                case DELETE:
                    // 逻辑删除任务
                    job.setIsDeleted(true);
                    job.setGmtModified(new Date());
                    psiProjectJobRepository.save(job);
                    break;
                    
                default:
                    throw new SecretpadException(JobErrorCode.JOB_OPERATION_NOT_SUPPORTED, 
                            "Operation " + operation + " is not supported");
            }
            
            return true;
        } catch (IllegalArgumentException e) {
            throw new SecretpadException(JobErrorCode.JOB_OPERATION_NOT_SUPPORTED, 
                    "Invalid operation: " + operation);
        }
    }
    
    /**
     * 定时任务，同步所有运行中任务的状态
     */
    @Scheduled(fixedRate = 30000) // 每30秒执行一次
    public void syncRunningJobStatus() {
        log.debug("开始同步运行中的PSI任务状态...");
        
        try {
            // 查询所有运行中的任务
            List<PsiProjectJobDO> runningJobs = psiProjectJobRepository.findAll().stream()
                    .filter(job -> CommonJobStatusEnum.RUNNING.name().equals(job.getStatus()))
                    .collect(Collectors.toList());
            
            for (PsiProjectJobDO job : runningJobs) {
                try {
                    // 查询Kuscia任务状态
                    Job.QueryJobResponse response = jobManager.queryJob(Job.QueryJobRequest.newBuilder()
                            .setJobId(job.getJobId())
                            .build());
                    
                    // 更新状态
                    updateJobStatus(job, response);
                    
                    // 同步日志
                    syncJobLogs(job.getJobId(), job.getProjectId());
                } catch (Exception e) {
                    log.error("Failed to sync job status for job {}: {}", job.getJobId(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("Failed to sync running job status: {}", e.getMessage(), e);
        }
    }
} 