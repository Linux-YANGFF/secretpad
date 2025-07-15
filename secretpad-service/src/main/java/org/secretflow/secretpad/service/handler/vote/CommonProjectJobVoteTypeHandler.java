package org.secretflow.secretpad.service.handler.vote;

import org.secretflow.secretpad.common.errorcode.*;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.*;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.CertificateService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.model.approval.*;
import org.secretflow.secretpad.service.model.message.*;
import org.secretflow.secretpad.service.enums.*;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.model.ParticipantNodeInstVO;
import org.secretflow.secretpad.manager.integration.node.NodeManager;
import org.secretflow.v1alpha1.kusciaapi.Certificate;
import org.secretflow.secretpad.service.job.JobChain;
import org.secretflow.secretpad.service.job.chain.AbstractJobHandler;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.fi.FiJobExecutor;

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
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.CollectionUtils;
import java.util.*;
import java.time.LocalDateTime;
import java.util.stream.Collectors;


/**
 * 通用任务审批处理器
 * 
 * @author yangfangfan
 * @date 2025-03-14
 */
@Component
public class CommonProjectJobVoteTypeHandler extends AbstractVoteTypeHandler {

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

    private static final Logger LOGGER = LoggerFactory.getLogger(CommonProjectJobVoteTypeHandler.class);

    private final NodeManager nodeManager;
    private final CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository;
    private final PsiProjectJobRepository psiProjectJobRepository;
    private final ProjectJobLogService projectJobLogService;
    private final PsiJobConfigRepository psiJobConfigRepository;
    private final FiProjectJobRepository fiProjectJobRepository;
    private final FiJobExecutor fiJobExecutor;

    @Autowired
    private List<AbstractJobHandler> jobHandlers;
    
    @Autowired
    private JobChain psiJobChain;

    @Autowired
    public CommonProjectJobVoteTypeHandler(VoteInviteRepository voteInviteRepository,
                                          VoteRequestRepository voteRequestRepository,
                                          NodeRepository nodeRepository,
                                          InstRepository instRepository,
                                          EnvService envService,
                                          CertificateService certificateService,
                                          ProjectRepository projectRepository,
                                          CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository,
                                          PsiProjectJobRepository psiProjectJobRepository,
                                          NodeManager nodeManager,
                                          ProjectJobLogService projectJobLogService,
                                          PsiJobConfigRepository psiJobConfigRepository,
                                          FiProjectJobRepository fiProjectJobRepository,
                                          FiJobExecutor fiJobExecutor) {
        super(voteInviteRepository, voteRequestRepository, nodeRepository, instRepository, envService, certificateService, projectRepository);
        this.commonProjectApprovalConfigRepository = commonProjectApprovalConfigRepository;
        this.psiProjectJobRepository = psiProjectJobRepository;
        this.nodeManager = nodeManager;
        this.projectJobLogService = projectJobLogService;
        this.psiJobConfigRepository = psiJobConfigRepository;
        this.fiProjectJobRepository = fiProjectJobRepository;
        this.fiJobExecutor = fiJobExecutor;
    }

    @Override
    public List<VoteTypeEnum> supportTypes() {
        return Lists.newArrayList(VoteTypeEnum.COMMON_JOB_CREATE);
    }

    @Override
    public MessageDetailVO getVoteMessageDetail(Boolean isInitiator, String nodeID, String voteID) {
        // 获取投票请求信息
        Optional<VoteRequestDO> voteRequestDOOptional = voteRequestRepository.findById(voteID);
        if (voteRequestDOOptional.isEmpty()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        VoteRequestDO voteRequestDO = voteRequestDOOptional.get();
        
        // 解析投票请求消息
        String requestMsg = voteRequestDO.getRequestMsg();
        VoteRequestMessage voteRequestMessage = JsonUtils.toJavaObject(requestMsg, VoteRequestMessage.class);
        String voteRequestMessageBodyBase64 = voteRequestMessage.getBody();
        
        // 验证签名等
        VoteRequestBody voteRequestBody = JsonUtils.toJavaObject(new String(Base64Utils.decode(voteRequestMessageBodyBase64)), VoteRequestBody.class);
        verify(voteRequestMessage, voteRequestBody);
        
        // 获取通用任务投票配置
        Optional<CommonProjectApprovalConfigDO> configOptional = commonProjectApprovalConfigRepository.findByVoteId(voteID);
        if (configOptional.isEmpty()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        CommonProjectApprovalConfigDO configDO = configOptional.get();
        
        // 获取参与节点实例信息
        List<ParticipantNodeInstVO> participantNodeInstVOS = configDO.getParticipantNodeInfo();
        
        // 处理参与节点实例信息，填充名称等
        if (participantNodeInstVOS != null) {
            for (ParticipantNodeInstVO participantNodeInstVO : participantNodeInstVOS) {
                // 设置发起方节点名称
                participantNodeInstVO.setInitiatorNodeName(
                    nodeRepository.findByNodeId(participantNodeInstVO.getInitiatorNodeId()).getName()
                );
                
                // 设置每个被邀请方的节点和机构信息
                for (ParticipantNodeInstVO.NodeInstVO invitee : participantNodeInstVO.getInvitees()) {
                    Optional<InstDO> optionalInstDO = instRepository.findById(
                        nodeRepository.findByNodeId(invitee.getInviteeId()).getInstId()
                    );
                    if (optionalInstDO.isEmpty()) {
                        throw SecretpadException.of(InstErrorCode.INST_NOT_EXISTS);
                    }
                    InstDO instDO = optionalInstDO.get();
                    invitee.setInstId(instDO.getInstId());
                    invitee.setInstName(instDO.getName());
                    invitee.setInviteeName(nodeRepository.findByNodeId(invitee.getInviteeId()).getName());
                }
            }
        }
        
        // 构建返回消息
        CommonJobDetailsMessage detailsMessage = CommonJobDetailsMessage.builder()
                .jobId(configDO.getJobId())
                .projectId(configDO.getProjectId())
                .jobName(getJobName(configDO.getJobId(), configDO.getProjectId()))
                .initiatorId(voteRequestBody.getInitiator())
                .initiatorName(instRepository.findByInstId(voteRequestBody.getInitiator()).getName())
                .partyVoteStatuses(getPartyVoteStatusesAutonomyStyle(voteRequestDO.getVoteID()))
                .parties(configDO.getParties())
                .status(VoteStatusEnum.parse(voteRequestDO.getStatus()))
                .type(configDO.getType())
                .messageName(getJobName(configDO.getJobId(), configDO.getProjectId()))
                .gmtCreated(DateTimes.toRfc3339(voteRequestDO.getGmtCreate()))
                .participantNodeInstVOS(participantNodeInstVOS)
                .build();
        
        return detailsMessage;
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
    @Transactional
    public void doCallBackApproved(VoteRequestDO voteRequestDO) {
        LOGGER.info("执行任务审批通过回调: voteId={}", voteRequestDO.getVoteID());
        
        // 检查当前环境是否是发起方环境
        if (!envService.isCurrentInstEnvironment(voteRequestDO.getInitiator())) {
            LOGGER.info("当前节点不是发起方，跳过回调处理");
            return;
        }
        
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
            if (DatatableConstants.PSI_PROJECT_ID.equals(projectId)) {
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
                
                // 更新任务状态为已批准
                job.setStatus(CommonJobStatusEnum.APPROVE.name());
                job.setGmtModified(LocalDateTime.now());
                psiProjectJobRepository.save(job);
                
                // 从配置中获取项目ID，确保不为null
                String safeProjectId = job.getUpk().getProjectId();
                if (StringUtils.isEmpty(safeProjectId)) {
                    safeProjectId = DatatableConstants.PSI_PROJECT_ID; // 使用默认值
                }
                
                // 记录日志，使用安全的projectId
                projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, safeProjectId, "PSI任务审批通过，准备启动");
                
                // 审批通过后立即启动任务
                try {
                    // 使用任务责任链启动任务
                    psiJobChain.proceed(jobId);
                    
                    LOGGER.info("PSI任务已自动启动: jobId={}", jobId);
                } catch (SecretpadException e) {
                    // 捕获可预期的业务异常
                    LOGGER.warn("PSI任务自动启动失败: {}, 错误信息: {}", jobId, e.getMessage());
                    
                    // 如果是因为任务已经成功，则记录日志但不标记为失败
                    if (e.getErrorCode().equals(JobErrorCode.JOB_ALREADY_COMPLETED)) {
                        projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, safeProjectId, e.getMessage());
                    } else {
                        // 其他错误记录为警告
                        projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.WARN, jobId, safeProjectId, "任务自动启动失败: " + e.getMessage());
                    }
                } catch (Exception e) {
                    // 捕获意外异常
                    LOGGER.error("PSI任务自动启动出现未预期错误: {}", jobId, e);
                    projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobId, safeProjectId, "任务自动启动出现系统错误");
                }
            }
            else if (DatatableConstants.FI_PROJECT_ID.equals(projectId)) {
                // 处理联合预测任务
                handleFiJobApproved(jobId, projectId, voteRequestDO);
            }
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
            if (DatatableConstants.PSI_PROJECT_ID.equals(jobType)) {
                // 处理PSI任务
                handlePsiJobRejected(jobId, projectId, voteRequestDO);
            } 
            else if (DatatableConstants.FI_PROJECT_ID.equals(jobType)) {
                // 处理联合预测任务
                handleFiJobRejected(jobId, projectId, voteRequestDO);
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

    public boolean verifySignature(VoteRequestMessage voteRequestMessage) throws Exception {
        String voteRequestMessageBodyBase64 = voteRequestMessage.getBody();
        List<String> certChain = voteRequestMessage.getCertChain();
        String voteRequestSignature = voteRequestMessage.getVoteRequestSignature();
        
        // 如果缺少证书链或签名，返回true（验证通过）
        if (certChain == null || voteRequestSignature == null) {
            return true;
        }
        
        return EncryptUtils.verifySHA256withRSA(voteRequestMessageBodyBase64.getBytes(), certChain.get(0), voteRequestSignature);
    }

    @Override
    public List<? extends PartyVoteStatus> getPartyStatusByVoteID(String voteID) {
        Optional<VoteRequestDO> voteRequestDOOptional = voteRequestRepository.findById(voteID);
        VoteRequestDO voteRequestDO = voteRequestDOOptional.get();
        Set<VoteRequestDO.PartyVoteInfo> partyVoteInfos = voteRequestDO.getPartyVoteInfos();
        List<PartyVoteStatus> partyVoteStatusList = new ArrayList<>();
        List<InstDO> instDOS = instRepository.findByInstIdIn(partyVoteInfos.stream().map(VoteRequestDO.PartyVoteInfo::getPartyId).collect(Collectors.toList()));
        Map<String, String> instMap = instDOS.stream().collect(Collectors.toMap(InstDO::getInstId, InstDO::getName));
        for (VoteRequestDO.PartyVoteInfo partyVoteInfo : partyVoteInfos) {
            PartyVoteStatus partyVoteStatus = PartyVoteStatus.builder()
                    .reason(partyVoteInfo.getReason())
                    .action(partyVoteInfo.getAction())
                    .participantID(partyVoteInfo.getPartyId())
                    .participantName(instMap.get(partyVoteInfo.getPartyId()))
                    .build();
            partyVoteStatusList.add(partyVoteStatus);
        }
        return partyVoteStatusList;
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
        String projectId = config.getProjectId();
        String jobId = config.getJobId();
        List<String> participants = config.getParticipants();
        
        // 基本参数校验
        if (StringUtils.isBlank(projectId)) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "项目ID不能为空");
        }
        
        if (StringUtils.isBlank(jobId)) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "任务ID不能为空");
        }
        
        if (CollectionUtils.isEmpty(participants)) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "参与方列表不能为空");
        }
    }

    @Override
    protected void createVoteConfig(String voteId, String nodeId, AbstractVoteConfig voteConfig) {
        LOGGER.info("创建任务审批配置: voteId={}, nodeId={}", voteId, nodeId);
        
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        String jobId = config.getJobId();
        String projectId = config.getProjectId();
        List<String> parties = config.getParticipants();
        List<ParticipantNodeInstVO> participantNodeInstVOS = config.getParticipantNodeInstVOS();

        // 创建审批配置记录
        CommonProjectApprovalConfigDO approvalConfig = CommonProjectApprovalConfigDO.builder()
                .voteId(voteId)
                .jobId(jobId)
                .initiator(nodeId)
                .projectId(projectId)
                .participantNodeInfo(participantNodeInstVOS)
                .parties(parties)                 // 设置参与方列表
                .type(VoteTypeEnum.COMMON_JOB_CREATE.name())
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
        return getInviteDesc(nodeId, voteConfig);
    }
    
    @Override
    protected String getInviteDesc(String nodeId, AbstractVoteConfig voteConfig) {
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        String jobId = config.getJobId();
        String projectId = config.getProjectId();
        
        // 获取任务名称
        String jobName;
        
        // 根据projectId判断任务类型并查询对应表
        if (DatatableConstants.FI_PROJECT_ID.equals(projectId)) {
            // 查询联合预测(FI)任务
            FiProjectJobDO fiJobDO = fiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, 
                        "联合预测任务不存在: " + jobId));
            jobName = fiJobDO.getName();
        } else if (DatatableConstants.PSI_PROJECT_ID.equals(projectId)) {
            // 查询PSI任务
            PsiProjectJobDO psiJobDO = psiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> SecretpadException.of(PsiJobErrorCode.PSI_JOB_NOT_EXISTS, 
                        "PSI任务不存在: " + jobId));
            jobName = psiJobDO.getName();
        } else {
            // 未知的任务类型
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, 
                    "未知的任务类型: " + projectId);
        }
        
        return jobName;
    }
    
    @Override
    protected String generateVoteRequestMsg(String initiatorId, AbstractVoteConfig voteConfig, String voteId) {
        String majorNodeId = envService.getPlatformNodeId();
        List<String> voters = getVoters(initiatorId, voteConfig);
        VoteRequestBody voteRequestBody = VoteRequestBody.builder()
                .rejectedAction(getRejectAction(initiatorId, voteConfig))
                .approvedAction(getApprovedAction(initiatorId, voteConfig))
                .type(getVoteType())
                .approvedThreshold(voters.size())
                .initiator(initiatorId)
                .voteRequestID(voteId)
                .voteCounter(initiatorId)
                .voters(voters)
                .executors(Lists.newArrayList(majorNodeId))
                .build();
        LOGGER.info("majorNodeId:{}", majorNodeId);
        Certificate.GenerateKeyCertsResponse generateKeyCertsResponse = certificateService.generateCertByNodeID(majorNodeId);
        String voteRequestBodyBase64 = Base64Utils.encode(JsonUtils.toJSONString(voteRequestBody).getBytes());
        String key = generateKeyCertsResponse.getKey();
        VoteRequestMessage voteRequestMessage = VoteRequestMessage.builder()
                .body(voteRequestBodyBase64)
                .voteRequestSignature(EncryptUtils.signSHA256withRSA(voteRequestBodyBase64.getBytes(), key))
                .certChain(generateKeyCertsResponse.getCertChainList())
                .build();
        LOGGER.info("生成投票消息，voteRequestMessage: {}", voteRequestMessage);
        return JsonUtils.toJSONString(voteRequestMessage);
    }
    
    @Override
    protected void failed(VoteRequestDO voteRequestDO) {
        voteRequestDO.setExecuteStatus(VoteExecuteEnum.FAILED.name());
        voteRequestDO.setGmtModified(LocalDateTime.now());
        voteRequestRepository.save(voteRequestDO);
        LOGGER.info("投票处理失败: voteId={}, msg={}", voteRequestDO.getVoteID(), voteRequestDO.getMsg());
    }

    /**
     * 根据任务ID和项目ID获取任务名称
     */
    private String getJobName(String jobId, String projectId) {
        // 根据项目ID确定任务类型，然后获取任务名称
        if (DatatableConstants.PSI_PROJECT_ID.equals(projectId)) {
            Optional<PsiProjectJobDO> jobOptional = psiProjectJobRepository.findByJobId(jobId);
            return jobOptional.map(PsiProjectJobDO::getName).orElse(jobId);
        }
        else if (DatatableConstants.FI_PROJECT_ID.equals(projectId)) {
            Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
            return jobOptional.map(FiProjectJobDO::getName).orElse(jobId);
        }
        // 可以添加其他任务类型的处理
        
        return jobId; // 默认返回任务ID作为名称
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
        if (!CommonJobStatusEnum.PENDING_APPROVAL.name().equals(job.getStatus())) {
            String errMsg = String.format("PSI任务审批拒绝回调执行失败: 任务状态不是审批中, jobId=%s, status=%s", 
                    jobId, job.getStatus());
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        // 更新任务状态为拒绝
        job.setStatus(CommonJobStatusEnum.REJECTED.name());
        job.setErrMsg("任务审批被拒绝");
        psiProjectJobRepository.save(job);

        // 从配置中获取项目ID，确保不为null
        String safeProjectId = job.getUpk().getProjectId();
        if (StringUtils.isEmpty(safeProjectId)) {
            safeProjectId = DatatableConstants.PSI_PROJECT_ID; // 使用默认值
        }
        
        // 记录日志
        projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobId, safeProjectId, "PSI任务审批拒绝，已拒绝");
        
        // 标记投票成功
        success(voteRequestDO);
        LOGGER.info("PSI任务审批拒绝回调执行成功: jobId={}, projectId={}", jobId, safeProjectId);
    }

    /**
     * 处理联合预测任务被拒绝
     */
    private void handleFiJobRejected(String jobId, String projectId, VoteRequestDO voteRequestDO) {
        // 获取联合预测任务信息
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (!jobOpt.isPresent()) {
            String errMsg = String.format("联合预测任务审批拒绝回调执行失败: 任务不存在, jobId=%s", jobId);
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        FiProjectJobDO job = jobOpt.get();
        
        // 检查任务状态
        if (!CommonJobStatusEnum.PENDING_APPROVAL.name().equals(job.getStatus())) {
            String errMsg = String.format("联合预测任务审批拒绝回调执行失败: 任务状态不是审批中, jobId=%s, status=%s", 
                    jobId, job.getStatus());
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        // 更新任务状态为拒绝
        job.setStatus(CommonJobStatusEnum.REJECTED.name());
        job.setErrMsg("任务审批被拒绝");
        fiProjectJobRepository.save(job);
        
        // 记录日志
        projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobId, 
                DatatableConstants.FI_PROJECT_ID, "联合预测任务审批拒绝，已拒绝");
        
        // 标记投票成功
        success(voteRequestDO);
        LOGGER.info("联合预测任务审批拒绝回调执行成功: jobId={}, projectId={}", jobId, DatatableConstants.FI_PROJECT_ID);
    }

    private VoteRequestBody getVoteRequestBody(VoteRequestDO voteRequestDO) {
        String requestMsg = voteRequestDO.getRequestMsg();
        VoteRequestMessage voteRequestMessage = JsonUtils.toJavaObject(requestMsg, VoteRequestMessage.class);
        String voteRequestMessageBodyBase64 = voteRequestMessage.getBody();
        String voteRequestBodyStr = new String(Base64Utils.decode(voteRequestMessageBodyBase64));
        return JsonUtils.toJavaObject(voteRequestBodyStr, VoteRequestBody.class);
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

    private void verifyCert(String initiator, List<String> certChain) {
        String cert = nodeManager.getCert(initiator);
        String rootCert = certChain.get(1);
        if (!EncryptUtils.compareCertPubKey(cert, rootCert)) {
            LOGGER.info("cert does not match,verify fail");
            throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR);
        }
        boolean success = EncryptUtils.validateCertChain(certChain);
        LOGGER.info("validateCertChain success");
        if (!success) {
            throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR);
        }
    }

    /**
     * 验证签名
     */
    private void verify(VoteRequestMessage voteRequestMessage, VoteRequestBody voteRequestBody) {
        // 如果缺少证书链或签名，跳过验证
        if (voteRequestMessage.getCertChain() == null || voteRequestMessage.getVoteRequestSignature() == null) {
            LOGGER.info("跳过签名验证，因为certChain或signature为null");
            return;
        }
        
        String majorNodeId = voteRequestBody.getExecutors().get(0);
        List<String> certChain = voteRequestMessage.getCertChain();
        try {
            LOGGER.info("verifySignature, voteRequestMessage: {}", voteRequestMessage);
            verifySignature(voteRequestMessage);
            LOGGER.info("verifySignature success, verifyCert majorNodeId:{}", majorNodeId);
            verifyCert(majorNodeId, certChain);
            LOGGER.info("verifySignature success");

        } catch (Exception e) {
            LOGGER.error("verify error", e);
            throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR, e);
        }
    }


    /**
     * 按照AbstractAutonomyVoteTypeHandler的实现获取党派投票状态
     */
    private List<PartyVoteStatus> getPartyVoteStatusesAutonomyStyle(String voteID) {
        Optional<VoteRequestDO> voteRequestDOOptional = voteRequestRepository.findById(voteID);
        if (voteRequestDOOptional.isEmpty()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        
        VoteRequestDO voteRequestDO = voteRequestDOOptional.get();
        Set<VoteRequestDO.PartyVoteInfo> partyVoteInfos = voteRequestDO.getPartyVoteInfos();
        List<PartyVoteStatus> partyVoteStatusList = new ArrayList<>();
        
        if (partyVoteInfos != null && !partyVoteInfos.isEmpty()) {
            List<InstDO> instDOS = instRepository.findByInstIdIn(
                    partyVoteInfos.stream()
                            .map(VoteRequestDO.PartyVoteInfo::getPartyId)
                            .collect(Collectors.toList())
            );
            
            Map<String, String> instMap = instDOS.stream()
                    .collect(Collectors.toMap(InstDO::getInstId, InstDO::getName));
            
            for (VoteRequestDO.PartyVoteInfo partyVoteInfo : partyVoteInfos) {
                PartyVoteStatus partyVoteStatus = PartyVoteStatus.builder()
                        .reason(partyVoteInfo.getReason())
                        .action(partyVoteInfo.getAction())
                        .participantID(partyVoteInfo.getPartyId())
                        .participantName(instMap.get(partyVoteInfo.getPartyId()))
                        .build();
                partyVoteStatusList.add(partyVoteStatus);
            }
        }
        
        return partyVoteStatusList;
    }

    public void setJobHandlers(List<AbstractJobHandler> jobHandlers) {
        this.jobHandlers = jobHandlers;
    }

    private void handleFiJobApproved(String jobId, String projectId, VoteRequestDO voteRequestDO) {
        // 更新任务状态为已审批
        Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (jobOptional.isPresent()) {
            FiProjectJobDO job = jobOptional.get();
            job.setStatus(CommonJobStatusEnum.APPROVE.name());
            job.setGmtModified(LocalDateTime.now());
            fiProjectJobRepository.save(job);
            
            // 记录日志
            projectJobLogService.addJobLog(
                ProjectJobLogService.LogLevel.INFO,
                jobId, 
                DatatableConstants.FI_PROJECT_ID,
                "联合预测任务审批通过"
            );
            
            // 审批通过后立即启动PSI任务
            try {
                fiJobExecutor.execute(jobId, FiJobExecutor.ExecuteStage.PSI);
                LOGGER.info("联合预测任务已自动启动: jobId={}", jobId);
            } catch (Exception e) {
                LOGGER.error("联合预测任务自动启动失败: jobId={}, error={}", jobId, e.getMessage(), e);
            }
        }
    }
}