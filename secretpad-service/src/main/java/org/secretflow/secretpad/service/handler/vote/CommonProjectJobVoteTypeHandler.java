package org.secretflow.secretpad.service.handler.vote;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.errorcode.VoteErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.Base64Utils;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.persistence.entity.CommonProjectApprovalConfigDO;
import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.secretflow.secretpad.persistence.entity.InstDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.VoteInviteDO;
import org.secretflow.secretpad.persistence.entity.VoteRequestDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.CommonProjectApprovalConfigRepository;
import org.secretflow.secretpad.persistence.repository.CommonProjectJobTaskLogRepository;
import org.secretflow.secretpad.persistence.repository.InstRepository;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.ProjectRepository;
import org.secretflow.secretpad.persistence.repository.VoteInviteRepository;
import org.secretflow.secretpad.persistence.repository.VoteRequestRepository;
import org.secretflow.secretpad.service.AbstractJobService;
import org.secretflow.secretpad.service.CertificateService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.enums.VoteStatusEnum;
import org.secretflow.secretpad.service.enums.VoteTypeEnum;
import org.secretflow.secretpad.service.model.approval.AbstractVoteConfig;
import org.secretflow.secretpad.service.model.approval.CommonProjectJobVoteConfig;
import org.secretflow.secretpad.service.model.approval.VoteRequestBody;
import org.secretflow.secretpad.service.model.approval.VoteRequestMessage;
import org.secretflow.secretpad.service.model.message.AbstractVoteTypeMessage;
import org.secretflow.secretpad.service.model.message.CommonJobDetailsMessage;
import org.secretflow.secretpad.service.model.message.MessageDetailVO;
import org.secretflow.secretpad.service.model.message.PartyVoteStatus;
import org.secretflow.secretpad.persistence.model.ParticipantNodeInstVO;
import org.secretflow.secretpad.service.InstService;
import org.secretflow.secretpad.service.impl.InstServiceImpl;
import org.secretflow.secretpad.common.constant.CacheConstants;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.service.model.message.CommonJobListMessage;

import com.google.common.collect.Lists;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import java.util.*;
import java.time.LocalDateTime;

/**
 * 通用任务审批处理器
 */
@Component
public class CommonProjectJobVoteTypeHandler extends AbstractVoteTypeHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(CommonProjectJobVoteTypeHandler.class);

    private final CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository;
    private final CommonProjectJobTaskLogRepository commonProjectJobTaskLogRepository;
    private final Map<String, AbstractJobService> jobServiceMap;
    private final PsiProjectJobRepository psiProjectJobRepository;
    @Autowired
    public CommonProjectJobVoteTypeHandler(VoteInviteRepository voteInviteRepository,
                                          VoteRequestRepository voteRequestRepository,
                                          NodeRepository nodeRepository,
                                          InstRepository instRepository,
                                          EnvService envService,
                                          CertificateService certificateService,
                                          ProjectRepository projectRepository,
                                          CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository,
                                          CommonProjectJobTaskLogRepository commonProjectJobTaskLogRepository,
                                          Map<String, AbstractJobService> jobServiceMap,
                                          PsiProjectJobRepository psiProjectJobRepository) {
        super(voteInviteRepository, voteRequestRepository, nodeRepository, instRepository, envService, certificateService, projectRepository);
        this.commonProjectApprovalConfigRepository = commonProjectApprovalConfigRepository;
        this.commonProjectJobTaskLogRepository = commonProjectJobTaskLogRepository;
        this.jobServiceMap = jobServiceMap;
        this.psiProjectJobRepository = psiProjectJobRepository;
    }

    @Override
    public List<VoteTypeEnum> supportTypes() {
        return Lists.newArrayList(VoteTypeEnum.COMMON_JOB_CREATE);
    }

    @Override
    public MessageDetailVO getVoteMessageDetail(Boolean isInitiator, String nodeId, String voteId) {
        LOGGER.info("获取任务审批详情: voteId={}, nodeId={}, isInitiator={}", voteId, nodeId, isInitiator);
        
        // 查找配置
        Optional<CommonProjectApprovalConfigDO> configOptional = commonProjectApprovalConfigRepository.findByVoteId(voteId);
        if (!configOptional.isPresent()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        CommonProjectApprovalConfigDO config = configOptional.get();
        
        // 查找投票请求
        Optional<VoteRequestDO> voteRequestOpt = voteRequestRepository.findById(voteId);
        if (!voteRequestOpt.isPresent()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        VoteRequestDO voteRequest = voteRequestOpt.get();
        
        // 获取发起者信息
        String initiatorId = voteRequest.getInitiator();
        String initiatorName = initiatorId; // 默认使用ID作为名称
        
        // 尝试从机构或节点中获取发起者名称
        NodeDO initiatorNode = nodeRepository.findByNodeId(initiatorId);
        if (initiatorNode != null) {
            initiatorName = initiatorNode.getName();
        } else {
            // 也可能是机构ID
            InstDO initiatorInst = instRepository.findByInstId(initiatorId);
            if (initiatorInst != null) {
                initiatorName = initiatorInst.getName();
            }
        }
        
        // 构建详情消息
        String jobId = config.getJobId();
        String projectId = config.getProjectId();
        String status = VoteStatusEnum.parse(voteRequest.getStatus());
        
        // 获取任务名称和描述
        String jobName = "";
        String description = "";
        
        // 根据项目ID判断任务类型，获取对应的任务名称和描述
        if (projectId != null) {
            if ("PSI".equalsIgnoreCase(projectId)) {
                // 如果是PSI类型，从PsiProjectJobRepository获取任务信息
                try {
                    Optional<PsiProjectJobDO> psiJobOpt = psiProjectJobRepository.findByJobId(jobId);
                    if (psiJobOpt.isPresent()) {
                        PsiProjectJobDO psiJob = psiJobOpt.get();
                        jobName = psiJob.getName();
                        description = psiJob.getDescription();
                        LOGGER.info("获取PSI任务信息成功: jobId={}, jobName={}", jobId, jobName);
                    } else {
                        LOGGER.warn("未找到PSI任务信息: jobId={}", jobId);
                    }
                } catch (Exception e) {
                    LOGGER.warn("获取PSI任务信息失败: jobId={}, error={}", jobId, e.getMessage());
                }
            }
            // 其他任务类型暂时跳过，可以根据需要添加更多类型的处理
            // else if ("PIR".equalsIgnoreCase(projectId)) {
            //     // 处理PIR类型
            // }
        }
        
        // 如果没有获取到任务名称，使用默认格式
        String messageName = StringUtils.hasText(jobName) ? 
                jobName : 
                String.format("%s任务(JobID: %s)", projectId, jobId);
        
        // 获取所有参与方的投票状态
        List<? extends PartyVoteStatus> partyStatuses = getPartyStatusByVoteID(voteId);
        
        CommonJobDetailsMessage detailMessage = CommonJobDetailsMessage.builder()
                .jobId(jobId)
                .projectId(projectId)
                .jobName(jobName)
                .description(description)
                .initiatorId(initiatorId)
                .initiatorName(initiatorName)
                .partyVoteStatuses(partyStatuses)
                .parties(config.getParties())
                .build();
        
        // 设置基础信息
        detailMessage.setMessageName(messageName);
        detailMessage.setType(VoteTypeEnum.COMMON_JOB_CREATE.name());
        detailMessage.setStatus(status);
        
        LOGGER.info("获取任务审批详情成功: jobId={}, projectId={}", jobId, projectId);
        return detailMessage;
    }

    @Override
    public AbstractVoteTypeMessage getMessageListNecessaryInfo(String voteId) {
        Optional<CommonProjectApprovalConfigDO> configOptional = commonProjectApprovalConfigRepository.findByVoteId(voteId);
        if (!configOptional.isPresent()) {
            LOGGER.warn("找不到通用任务审批配置: voteId={}", voteId);
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        
        CommonProjectApprovalConfigDO config = configOptional.get();
        
        // 使用新的消息类返回必要信息
        return CommonJobListMessage.builder()
                .projectId(config.getProjectId())
                .jobId(config.getJobId())
                .build();
    }

    @Override
    protected void preCheck(String nodeId, AbstractVoteConfig voteConfig) {
        LOGGER.info("执行任务审批预检查: nodeId={}", nodeId);
        
        if (voteConfig == null) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CONFIG_IS_NULL);
        }
        
        if (!(voteConfig instanceof CommonProjectJobVoteConfig)) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CONFIG_TYPE_ERROR);
        }
        
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        
        if (StringUtils.isEmpty(config.getJobId())) {
            throw SecretpadException.of(JobErrorCode.JOB_ID_IS_EMPTY);
        }
        
        if (StringUtils.isEmpty(config.getProjectId())) {
            throw SecretpadException.of(JobErrorCode.PROJECT_ID_IS_EMPTY);
        }
    }

    @Override
    protected void createVoteConfig(String voteId, String nodeId, AbstractVoteConfig voteConfig) {
        LOGGER.info("创建任务审批配置: voteId={}, nodeId={}", voteId, nodeId);
        
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        String jobId = config.getJobId();
        String projectId = config.getProjectId();
        List<String> parties = config.getParticipants();
        
        // 创建审批配置记录
        CommonProjectApprovalConfigDO approvalConfig = CommonProjectApprovalConfigDO.builder()
                .voteId(voteId)
                .jobId(jobId)
                .projectId(projectId)
                .initiator(nodeId)                // 设置发起方
                .parties(parties)                 // 设置参与方列表
                .type(VoteTypeEnum.COMMON_JOB_CREATE.name())
                .isDeleted(false)                 // 设置删除标记
                .gmtCreate(LocalDateTime.now())   // 设置创建时间
                .gmtModified(LocalDateTime.now()) // 设置修改时间
                .build();
        
        commonProjectApprovalConfigRepository.save(approvalConfig);
        LOGGER.info("创建任务审批配置成功: voteId={}, jobId={}, projectId={}, 参与方数量={}", 
                voteId, jobId, projectId, parties != null ? parties.size() : 0);
    }

    @Override
    protected String getApprovedAction(String nodeId, AbstractVoteConfig voteConfig) {
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        CommonJobCallBackAction callBackAction = getJobCallBackAction(config);
        callBackAction.setAction("approve");
        return VoteTypeEnum.COMMON_JOB_CREATE.name() + "," + JsonUtils.toJSONString(callBackAction);
    }

    @Override
    protected String getRejectAction(String nodeId, AbstractVoteConfig voteConfig) {
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        CommonJobCallBackAction callBackAction = getJobCallBackAction(config);
        callBackAction.setAction("reject");
        return VoteTypeEnum.COMMON_JOB_CREATE.name() + "," + JsonUtils.toJSONString(callBackAction);
    }

    @Override
    protected List<String> getExecutors(String nodeId, AbstractVoteConfig voteConfig) {
        // 执行者通常是发起方
        return Lists.newArrayList(nodeId);
    }

    @Override
    protected List<String> getVoters(String nodeId, AbstractVoteConfig voteConfig) {
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        // 投票者通常是参与方，不包括发起方
        List<String> allParticipants = config.getParticipants();
        List<String> voters = Lists.newArrayList();
        
        for (String participant : allParticipants) {
            if (!participant.equals(nodeId)) {
                voters.add(participant);
            }
        }
        
        return voters;
    }

    @Override
    protected String getVoteType() {
        return VoteTypeEnum.COMMON_JOB_CREATE.name();
    }

    @Override
    protected String getRequestDesc(String nodeId, AbstractVoteConfig voteConfig) {
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        return String.format("%s任务(JobID: %s)", config.getProjectId(), config.getJobId());
    }

    @Override
    protected String getInviteDesc(String nodeId, AbstractVoteConfig voteConfig) {
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        // 获取发起方名称
        NodeDO nodeDO = nodeRepository.findByNodeId(nodeId);
        String nodeName = nodeDO != null ? nodeDO.getName() : nodeId;
        
        return String.format("%s发起的%s任务(JobID: %s)", nodeName, config.getProjectId(), config.getJobId());
    }

    @Override
    protected String generateVoteRequestMsg(String nodeId, AbstractVoteConfig voteConfig, String voteId) {
        List<String> voters = getVoters(nodeId, voteConfig);
        
        VoteRequestBody voteRequestBody = VoteRequestBody.builder()
                .rejectedAction(getRejectAction(nodeId, voteConfig))
                .approvedAction(getApprovedAction(nodeId, voteConfig))
                .type(getVoteType())
                .approvedThreshold(voters.size())
                .initiator(nodeId)
                .voteRequestID(voteId)
                .voteCounter(nodeId)
                .voters(voters)
                .executors(getExecutors(nodeId, voteConfig))
                .build();
        
        String voteRequestBodyBase64 = Base64Utils.encode(JsonUtils.toJSONString(voteRequestBody).getBytes());
        VoteRequestMessage voteRequestMessage = VoteRequestMessage.builder()
                .body(voteRequestBodyBase64)
                .build();
        
        return JsonUtils.toJSONString(voteRequestMessage);
    }

    @Override
    @Transactional
    public void doCallBackApproved(VoteRequestDO voteRequestDO) {
        LOGGER.info("执行任务审批通过回调: voteId={}", voteRequestDO.getVoteID());
        
        // 检查当前环境是否是发起方环境
        if (!envService.isCurrentInstEnvironment(voteRequestDO.getInitiator())) {
            LOGGER.info("当前节点不是发起方，跳过回调处理");
            return;
        }
        
        String voteId = voteRequestDO.getVoteID();
        
        // 从投票请求中解析出回调动作
        VoteRequestBody voteRequestBody = getVoteRequestBody(voteRequestDO);
        String approvedActionStr = voteRequestBody.getApprovedAction();
        
        // 检查动作字符串格式
        if (StringUtils.isEmpty(approvedActionStr) || !approvedActionStr.startsWith(VoteTypeEnum.COMMON_JOB_CREATE.name())) {
            String errMsg = "任务审批通过回调执行失败: 无效的回调动作";
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        // 解析回调动作
        String actionJson = approvedActionStr.substring(VoteTypeEnum.COMMON_JOB_CREATE.name().length() + 1);
        CommonJobCallBackAction callBackAction;
        try {
            callBackAction = JsonUtils.toJavaObject(actionJson, CommonJobCallBackAction.class);
        } catch (Exception e) {
            String errMsg = "任务审批通过回调执行失败: 解析回调动作失败";
            LOGGER.error(errMsg + ": {}", e.getMessage());
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        // 获取任务ID和项目ID
        String jobId = callBackAction.getJobId();
        String projectId = callBackAction.getProjectId();
        
        // 检查任务是否存在并且状态是否正确
        try {
            // 根据项目类型获取对应的任务服务
            if ("PSI".equalsIgnoreCase(projectId)) {
                // 检查PSI任务状态
                Optional<PsiProjectJobDO> jobOpt = psiProjectJobRepository.findByJobId(jobId);
                if (!jobOpt.isPresent()) {
                    String errMsg = String.format("任务审批通过回调执行失败: 找不到PSI任务, jobId=%s", jobId);
                    LOGGER.error(errMsg);
                    voteRequestDO.setMsg(errMsg);
                    failed(voteRequestDO);
                    return;
                }
                
                PsiProjectJobDO job = jobOpt.get();
                // 检查任务状态是否为待审批
                if (!CommonJobStatusEnum.PENDING_APPROVAL.name().equals(job.getStatus())) {
                    String errMsg = String.format("任务审批通过回调执行失败: PSI任务状态不是待审批, jobId=%s, status=%s", 
                            jobId, job.getStatus());
                    LOGGER.error(errMsg);
                    voteRequestDO.setMsg(errMsg);
                    failed(voteRequestDO);
                    return;
                }
                
                // 更新任务状态为已创建
                job.setStatus(CommonJobStatusEnum.CREATED);
                job.setGmtModified(LocalDateTime.now());
                psiProjectJobRepository.save(job);
                
                // 记录日志
                addJobTaskLog(jobId, job.getProjectId(), "PSI任务审批通过，已启动");
                LOGGER.info("PSI任务状态已更新为已批准: jobId={}, projectId={}", jobId, job.getProjectId());
            }
            // 可以添加其他任务类型的处理逻辑
            // else if ("PIR".equalsIgnoreCase(projectId)) {
            //     // 处理PIR任务
            // }
            else {
                String errMsg = String.format("任务审批通过回调执行失败: 不支持的任务类型, projectId=%s", projectId);
                LOGGER.error(errMsg);
                voteRequestDO.setMsg(errMsg);
                failed(voteRequestDO);
                return;
            }
            
            // 标记投票成功
            success(voteRequestDO);
            LOGGER.info("任务审批通过回调执行成功: jobId={}, projectId={}", jobId, projectId);
        } catch (Exception e) {
            LOGGER.error("任务审批通过回调执行失败: {}", e.getMessage(), e);
            voteRequestDO.setMsg(e.getMessage());
            failed(voteRequestDO);
        }
    }

    @Override
    @Transactional
    public void doCallBackRejected(VoteRequestDO voteRequestDO) {
        LOGGER.info("执行任务审批拒绝回调: voteId={}", voteRequestDO.getVoteID());
        
        // 检查当前环境是否是发起方环境
        if (!envService.isCurrentInstEnvironment(voteRequestDO.getInitiator())) {
            String errMsg = "当前节点不是发起方，跳过回调处理";
            LOGGER.info(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        String voteId = voteRequestDO.getVoteID();
        
        // 从投票请求中解析出回调动作
        VoteRequestBody voteRequestBody = getVoteRequestBody(voteRequestDO);
        String rejectedActionStr = voteRequestBody.getRejectedAction();
        
        // 检查动作字符串格式
        if (StringUtils.isEmpty(rejectedActionStr) || !rejectedActionStr.startsWith(VoteTypeEnum.COMMON_JOB_CREATE.name())) {
            String errMsg = "任务审批拒绝回调执行失败: 无效的回调动作";
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        try {
            // 解析回调动作
            String rejectedAction = rejectedActionStr.substring(VoteTypeEnum.COMMON_JOB_CREATE.name().length() + 1);
            LOGGER.info("rejectedAction = {}", rejectedAction);
            CommonJobCallBackAction callBackAction = JsonUtils.toJavaObject(rejectedAction, CommonJobCallBackAction.class);
            
            String jobId = callBackAction.getJobId();
            String projectId = callBackAction.getProjectId();
            
            // 查找审批配置获取任务类型
            Optional<CommonProjectApprovalConfigDO> configOpt = commonProjectApprovalConfigRepository.findByVoteId(voteId);
            if (!configOpt.isPresent()) {
                String errMsg = String.format("任务审批拒绝回调执行失败: 找不到审批配置, voteId=%s", voteId);
                LOGGER.error(errMsg);
                voteRequestDO.setMsg(errMsg);
                failed(voteRequestDO);
                return;
            }
            
            CommonProjectApprovalConfigDO config = configOpt.get();
            String jobType = config.getProjectId();
            
            // 根据任务类型处理
            if ("PSI".equalsIgnoreCase(jobType)) {
                // 处理PSI任务
                handlePsiJobRejected(jobId, projectId, voteRequestDO);
            } 
            // 可以添加其他任务类型的处理
            // else if ("PIR".equalsIgnoreCase(jobType)) {
            //     // 处理PIR任务
            // } 
            else {
                String errMsg = String.format("任务审批拒绝回调执行失败: 不支持的任务类型, jobType=%s", jobType);
                LOGGER.error(errMsg);
                voteRequestDO.setMsg(errMsg);
                failed(voteRequestDO);
            }
        } catch (Exception e) {
            LOGGER.error("任务审批拒绝回调执行失败: {}", e.getMessage(), e);
            voteRequestDO.setMsg(e.getMessage());
            failed(voteRequestDO);
        }
    }
    
    /**
     * 处理PSI任务被拒绝
     */
    private void handlePsiJobRejected(String jobId, String projectId, VoteRequestDO voteRequestDO) {
        // 获取PSI任务信息
        Optional<PsiProjectJobDO> jobOpt = psiProjectJobRepository.findByJobId(jobId);
        if (!jobOpt.isPresent()) {
            String errMsg = String.format("PSI任务审批拒绝回调执行失败: 任务不存在, jobId=%s", jobId);
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        PsiProjectJobDO job = jobOpt.get();
        
        // 检查任务状态
        if (!CommonJobStatusEnum.PENDING_APPROVAL.equals(job.getStatus())) {
            String errMsg = String.format("PSI任务审批拒绝回调执行失败: 任务状态不是审批中, jobId=%s, status=%s", 
                    jobId, job.getStatus());
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        // 更新任务状态为拒绝
        job.setStatus(CommonJobStatusEnum.REJECTED);
        job.setErrMsg("任务审批被拒绝");
        psiProjectJobRepository.save(job);
        
        // 记录日志
        addJobTaskLog(jobId, projectId, "PSI任务审批被拒绝");
        
        // 标记投票成功
        success(voteRequestDO);
        LOGGER.info("PSI任务审批拒绝回调执行成功: jobId={}, projectId={}", jobId, projectId);
    }
    
    private VoteRequestBody getVoteRequestBody(VoteRequestDO voteRequestDO) {
        String requestMsg = voteRequestDO.getRequestMsg();
        VoteRequestMessage voteRequestMessage = JsonUtils.toJavaObject(requestMsg, VoteRequestMessage.class);
        String voteRequestMessageBodyBase64 = voteRequestMessage.getBody();
        String voteRequestBodyStr = new String(Base64Utils.decode(voteRequestMessageBodyBase64));
        return JsonUtils.toJavaObject(voteRequestBodyStr, VoteRequestBody.class);
    }
    
    /**
     * 添加任务日志
     */
    private void addJobTaskLog(String jobId, String projectId, String log) {
        try {
            commonProjectJobTaskLogRepository.save(
                    CommonProjectJobTaskLogDO.builder()
                            .jobId(jobId)
                            .projectId(projectId)
                            .log(log)
                            .gmtCreate(LocalDateTime.now())
                            .build()
            );
        } catch (Exception e) {
            // 记录日志失败不影响主流程
            LOGGER.error("记录任务日志失败: jobId={}, projectId={}, log={}", 
                    jobId, projectId, log, e);
        }
    }
    
    /**
     * 通用任务回调动作类
     */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CommonJobCallBackAction {
        private String jobId;
        private String projectId;
        private String action;
    }

    /**
     * 创建任务回调动作
     */
    private CommonJobCallBackAction getJobCallBackAction(CommonProjectJobVoteConfig config) {
        return CommonJobCallBackAction.builder()
                .jobId(config.getJobId())
                .projectId(config.getProjectId())
                .build();
    }
}