package org.secretflow.secretpad.service.handler.vote;

import org.secretflow.secretpad.common.errorcode.InstErrorCode;
import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.errorcode.NodeErrorCode;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.errorcode.VoteErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.Base64Utils;
import org.secretflow.secretpad.common.util.DateTimes;
import org.secretflow.secretpad.common.util.EncryptUtils;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.common.errorcode.ProjectErrorCode;
import org.secretflow.secretpad.manager.integration.node.NodeManager;
import org.secretflow.secretpad.persistence.entity.CommonProjectApprovalConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.InstDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.VoteInviteDO;
import org.secretflow.secretpad.persistence.entity.VoteRequestDO;
import org.secretflow.secretpad.persistence.entity.ProjectDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.model.ParticipantNodeInstVO;
import org.secretflow.secretpad.persistence.repository.CommonProjectApprovalConfigRepository;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.InstRepository;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.ProjectRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.VoteInviteRepository;
import org.secretflow.secretpad.persistence.repository.VoteRequestRepository;
import org.secretflow.secretpad.persistence.util.JobTypeResolver;
import org.secretflow.secretpad.service.CertificateService;
import org.secretflow.secretpad.service.CenterNodeService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.enums.VoteExecuteEnum;
import org.secretflow.secretpad.service.enums.VoteStatusEnum;
import org.secretflow.secretpad.service.enums.VoteTypeEnum;
import org.secretflow.secretpad.service.fi.FiJobExecutor;
import org.secretflow.secretpad.service.job.JobChain;
import org.secretflow.secretpad.service.job.chain.AbstractJobHandler;
import org.secretflow.secretpad.service.model.approval.AbstractVoteConfig;
import org.secretflow.secretpad.service.model.approval.CommonProjectJobVoteConfig;
import org.secretflow.secretpad.service.model.approval.VoteRequestBody;
import org.secretflow.secretpad.service.model.approval.VoteRequestMessage;
import org.secretflow.secretpad.service.model.message.AbstractVoteTypeMessage;
import org.secretflow.secretpad.service.model.message.CommonJobDetailsMessage;
import org.secretflow.secretpad.service.model.message.CommonJobListMessage;
import org.secretflow.secretpad.service.model.message.MessageDetailVO;
import org.secretflow.secretpad.service.model.message.PartyVoteStatus;
import org.secretflow.v1alpha1.kusciaapi.Certificate;

import com.google.common.collect.Lists;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.beans.factory.annotation.Value;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


/**
 * Common project job vote type handler for processing vote requests related to project jobs.
 * <p>
 * This handler extends {@link AbstractVoteTypeHandler} and provides specific implementations
 * for handling vote operations on common project jobs including PSI (Private Set Intersection)
 * and FI (Federated Intelligence) jobs.
 * </p>
 * 
 * <p>Key responsibilities:</p>
 * <ul>
 *   <li>Processing vote requests for project job approvals</li>
 *   <li>Managing vote message details and participant information</li>
 *   <li>Handling job execution callbacks after vote approval/rejection</li>
 *   <li>Supporting both center/edge and P2P deployment modes</li>
 * </ul>
 *
 * @author yangfangfan
 * @since 1.0.0
 */
@Component
public class CommonProjectJobVoteTypeHandler extends AbstractVoteTypeHandler {

    // Job type constants
    private static final String PSI_JOB_TYPE = "PSI";
    private static final String FI_JOB_TYPE = "联合预测";
    
    // Error message constants
    private static final String JOB_APPROVAL_REJECTED_MSG = "任务审批被拒绝";
    private static final String JOB_NOT_EXISTS_MSG = "任务不存在: ";
    private static final String JOB_AUTO_START_FAILED_MSG = "任务自动启动失败: ";
    private static final String JOB_AUTO_START_SYSTEM_ERROR_MSG = "任务自动启动出现系统错误";
    
    // Log message constants
    private static final String PSI_JOB_AUTO_STARTED_LOG = "PSI任务已自动启动: jobId={}";
    private static final String PSI_JOB_AUTO_START_FAILED_LOG = "PSI任务自动启动失败: {}, 错误信息: {}";
    private static final String PSI_JOB_AUTO_START_ERROR_LOG = "PSI任务自动启动出现未预期错误: {}";
    private static final String FI_JOB_AUTO_STARTED_LOG = "联合预测任务已自动启动: jobId={}";
    private static final String FI_JOB_AUTO_START_FAILED_LOG = "联合预测任务自动启动失败: jobId={}, error={}";
    private static final String CENTER_EDGE_MODE_LOG = "Center-Edge mode: using center node as voteCounter, majorNodeId: {}, initiatorId: {}";
    private static final String P2P_MODE_LOG = "P2P mode: using initiator as voteCounter, initiatorId: {}";
    private static final String VOTE_MESSAGE_GENERATED_LOG = "生成投票消息，voteRequestMessage: {}";
    private static final String MAJOR_NODE_ID_LOG = "majorNodeId: {}";
    // center node id
    private final String kusciaSystemNodeId = "kuscia-system";
    // center node name
    private final String centerNodeName = "Center Node";

    /**
     * Common job callback action data transfer object.
     * <p>
     * This class encapsulates the necessary information for job callback operations
     * after vote approval or rejection.
     * </p>
     *
     * @since 1.0.0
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

    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    /**
     * 通用任务拒绝处理方法
     */
    private <T> void handleJobRejected(String jobId, String jobType, VoteRequestDO voteRequestDO,
                                       java.util.function.Supplier<Optional<T>> jobFinder,
                                       java.util.function.Function<T, String> projectIdExtractor,
                                       java.util.function.Consumer<T> jobUpdater) {
        // 获取任务信息
        Optional<T> jobOpt = jobFinder.get();
        if (!jobOpt.isPresent()) {
            String errMsg = String.format("%s任务审批拒绝回调执行失败: 任务不存在, jobId=%s", jobType, jobId);
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        T job = jobOpt.get();
        
        // 检查任务状态（假设所有任务都有getStatus方法）
        String currentStatus;
        try {
            currentStatus = (String) job.getClass().getMethod("getStatus").invoke(job);
        } catch (Exception e) {
            String errMsg = String.format("%s任务审批拒绝回调执行失败: 无法获取任务状态, jobId=%s", jobType, jobId);
            LOGGER.error(errMsg, e);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        if (!CommonJobStatusEnum.PENDING_APPROVAL.name().equals(currentStatus)) {
            String errMsg = String.format("%s任务审批拒绝回调执行失败: 任务状态不是审批中, jobId=%s, status=%s", 
                    jobType, jobId, currentStatus);
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        // 更新任务状态
        jobUpdater.accept(job);
        
        // 获取项目ID
        String safeProjectId = projectIdExtractor.apply(job);
        
        // 记录日志
        projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobId, safeProjectId, 
                jobType + "任务审批拒绝，已拒绝");
        
        // 标记投票成功
        success(voteRequestDO);
        LOGGER.info("{}任务审批拒绝回调执行成功: jobId={}, projectId={}", jobType, jobId, safeProjectId);
    }
    
    /**
     * 通用任务审批通过处理方法
     * 
     * @param jobId 任务ID
     * @param taskType 任务类型（用于日志）
     * @param voteRequestDO 投票请求对象
     * @param jobFinder 任务查找函数
     * @param projectIdExtractor 项目ID提取函数
     * @param statusUpdater 状态更新函数
     * @param jobStarter 任务启动函数
     */
    private <T> void handleJobApproved(String jobId, String taskType, VoteRequestDO voteRequestDO,
                                     java.util.function.Supplier<Optional<T>> jobFinder,
                                     java.util.function.Function<T, String> projectIdExtractor,
                                     java.util.function.Consumer<T> statusUpdater,
                                     java.util.function.BiConsumer<String, String> jobStarter) {
        Optional<T> jobOpt = jobFinder.get();
        if (!jobOpt.isPresent()) {
            String errMsg = String.format("%s任务审批通过回调执行失败: 任务不存在, jobId=%s", taskType, jobId);
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        T job = jobOpt.get();
        
        // 检查任务状态是否为待审批
        String currentStatus;
        try {
            currentStatus = (String) job.getClass().getMethod("getStatus").invoke(job);
        } catch (Exception e) {
            String errMsg = String.format("%s任务审批通过回调执行失败: 无法获取任务状态, jobId=%s", taskType, jobId);
            LOGGER.error(errMsg, e);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        if (!CommonJobStatusEnum.PENDING_APPROVAL.name().equals(currentStatus)) {
            String errMsg = String.format("%s任务审批通过回调执行失败: 任务状态不是待审批, jobId=%s, status=%s", 
                    taskType, jobId, currentStatus);
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        // 更新任务状态为已批准
        statusUpdater.accept(job);
        
        // 获取项目ID
        String safeProjectId = projectIdExtractor.apply(job);
        
        // 记录日志
        projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, safeProjectId, 
                String.format("%s任务审批通过，准备启动", taskType));
        
        // 启动任务
        jobStarter.accept(jobId, safeProjectId);
        
        // 标记投票成功
        success(voteRequestDO);
        LOGGER.info("{}任务审批通过回调执行成功: jobId={}, projectId={}", taskType, jobId, safeProjectId);
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(CommonProjectJobVoteTypeHandler.class);

    private final NodeManager nodeManager;
    private final CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository;
    private final PsiProjectJobRepository psiProjectJobRepository;
    private final ProjectJobLogService projectJobLogService;

    private final FiProjectJobRepository fiProjectJobRepository;
    private final FiJobExecutor fiJobExecutor;
    private final JobTypeResolver jobTypeResolver;

    @Autowired
    private List<AbstractJobHandler> jobHandlers;
    
    @Autowired
    private JobChain psiJobChain;

    /**
     * Constructs a new CommonProjectJobVoteTypeHandler with required dependencies.
     *
     * @param voteInviteRepository the vote invite repository
     * @param voteRequestRepository the vote request repository
     * @param nodeRepository the node repository
     * @param instRepository the institution repository
     * @param envService the environment service
     * @param certificateService the certificate service
     * @param centerNodeService the center node service
     * @param projectRepository the project repository
     * @param commonProjectApprovalConfigRepository the common project approval config repository
     * @param psiProjectJobRepository the PSI project job repository
     * @param nodeManager the node manager
     * @param projectJobLogService the project job log service
     * @param fiProjectJobRepository the FI project job repository
     * @param fiJobExecutor the FI job executor
     * @param jobTypeResolver the job type resolver
     */
    @Autowired
    public CommonProjectJobVoteTypeHandler(VoteInviteRepository voteInviteRepository,
                                          VoteRequestRepository voteRequestRepository,
                                          NodeRepository nodeRepository,
                                          InstRepository instRepository,
                                          EnvService envService,
                                          CertificateService certificateService,
                                          CenterNodeService centerNodeService,
                                          ProjectRepository projectRepository,
                                          CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository,
                                          PsiProjectJobRepository psiProjectJobRepository,
                                          NodeManager nodeManager,
                                          ProjectJobLogService projectJobLogService,
                                          FiProjectJobRepository fiProjectJobRepository,
                                          FiJobExecutor fiJobExecutor,
                                          JobTypeResolver jobTypeResolver) {
        super(voteInviteRepository, voteRequestRepository, nodeRepository, instRepository, envService, certificateService, centerNodeService, projectRepository);
        this.commonProjectApprovalConfigRepository = commonProjectApprovalConfigRepository;
        this.psiProjectJobRepository = psiProjectJobRepository;
        this.nodeManager = nodeManager;
        this.projectJobLogService = projectJobLogService;
        this.fiProjectJobRepository = fiProjectJobRepository;
        this.fiJobExecutor = fiJobExecutor;
        this.jobTypeResolver = jobTypeResolver;
    }

    /**
     * Returns the list of vote types supported by this handler.
     *
     * @return a list containing {@link VoteTypeEnum#PROJECT_CREATE_APPROVAL}
     */
    @Override
    public List<VoteTypeEnum> supportTypes() {
        return Lists.newArrayList(VoteTypeEnum.COMMON_JOB_CREATE);
    }

    /**
     * Retrieves detailed vote message information for display purposes.
     * <p>
     * This method handles both center/edge and P2P deployment modes, providing
     * appropriate participant information including virtual center nodes.
     * </p>
     *
     * @param isInitiator whether the requesting node is the vote initiator
     * @param nodeID the ID of the requesting node
     * @param voteID the ID of the vote request
     * @return detailed vote message information
     * @throws SecretpadException if vote request is not found or node information is invalid
     */
    @Override
    public MessageDetailVO getVoteMessageDetail(Boolean isInitiator, String nodeID, String voteID) {
        Optional<VoteRequestDO> voteRequestDOOptional = voteRequestRepository.findById(voteID);
        if (voteRequestDOOptional.isEmpty()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        VoteRequestDO voteRequestDO = voteRequestDOOptional.get();

        String requestMsg = voteRequestDO.getRequestMsg();
        VoteRequestMessage voteRequestMessage = JsonUtils.toJavaObject(requestMsg, VoteRequestMessage.class);
        String voteRequestMessageBodyBase64 = voteRequestMessage.getBody();
        VoteRequestBody voteRequestBody = JsonUtils.toJavaObject(new String(Base64Utils.decode(voteRequestMessageBodyBase64)), VoteRequestBody.class);
        
        verify(voteRequestMessage, voteRequestBody);

        Optional<CommonProjectApprovalConfigDO> configOptional = commonProjectApprovalConfigRepository.findByVoteId(voteID);
        if (configOptional.isEmpty()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        CommonProjectApprovalConfigDO configDO = configOptional.get();
        List<ParticipantNodeInstVO> participantNodeInstVOS = configDO.getParticipantNodeInfo();

        if (participantNodeInstVOS != null) {
            for (ParticipantNodeInstVO participantNodeInstVO : participantNodeInstVOS) {
                String initiatorNodeId = participantNodeInstVO.getInitiatorNodeId();
                if (centerNodeService.isCenterNode(initiatorNodeId) || StringUtils.equals(initiatorNodeId, kusciaSystemNodeId)) {
                    participantNodeInstVO.setInitiatorNodeName(centerNodeService.getCenterNodeName());
                } else {
                    NodeDO initiatorNode = nodeRepository.findByNodeId(initiatorNodeId);
                    if (initiatorNode == null) {
                        throw SecretpadException.of(NodeErrorCode.NODE_NOT_EXIST_ERROR, initiatorNodeId);
                    }
                    participantNodeInstVO.setInitiatorNodeName(initiatorNode.getName());
                }
                
                for (ParticipantNodeInstVO.NodeInstVO invitee : participantNodeInstVO.getInvitees()) {
                    String inviteeId = invitee.getInviteeId();
                    NodeDO inviteeNode = nodeRepository.findByNodeId(inviteeId);
                    if (inviteeNode == null) {
                        throw SecretpadException.of(NodeErrorCode.NODE_NOT_EXIST_ERROR, inviteeId);
                    }
                    if (envService.isEdge() || envService.isCenter()) {
                        invitee.setInstId(inviteeId);
                        invitee.setInstName(inviteeNode.getName());
                        invitee.setInviteeName(inviteeNode.getName());
                    
                    } else {
                        // For P2P deployment, query institution info normally
                        Optional<InstDO> optionalInstDO = instRepository.findById(inviteeNode.getInstId());
                        if (optionalInstDO.isEmpty()) {
                            LOGGER.warn("instDO is null, inviteeId = {}", inviteeId);
                            throw SecretpadException.of(InstErrorCode.INST_NOT_EXISTS);
                        }
                        InstDO instDO = optionalInstDO.get();
                        invitee.setInstId(instDO.getInstId());
                        invitee.setInstName(instDO.getName());
                        invitee.setInviteeName(inviteeNode.getName());
                    }
                }
            }
        }
        
        String initiatorId = voteRequestBody.getInitiator();
        String initiatorName;
        if (centerNodeService.isCenterNode(initiatorId) || StringUtils.equals(initiatorId, kusciaSystemNodeId)) {
            initiatorName = centerNodeService.getCenterNodeName();
        } else if (envService.isEdge() || envService.isCenter()){
            NodeDO initiatorNode = nodeRepository.findByNodeId(initiatorId);
            if (initiatorNode == null) {
                throw SecretpadException.of(NodeErrorCode.NODE_NOT_EXIST_ERROR, initiatorId);
            }
            initiatorName = initiatorNode.getName();
        } else {
            // For P2P deployment, query institution info normally
            InstDO initiatorInst = instRepository.findByInstId(initiatorId);
            if (initiatorInst == null) {
                throw SecretpadException.of(InstErrorCode.INST_NOT_EXISTS, initiatorId);
            }
            initiatorName = initiatorInst.getName();
        }
        
        String projectName = "";
        String projectType = "";
        ProjectDO projectDO = projectRepository.findByIdIncludingDeleted(configDO.getProjectId());
        if (projectDO != null) {
            projectName = projectDO.getName();
            projectType = projectDO.getProjectType();
        }
        
        CommonJobDetailsMessage detailsMessage = CommonJobDetailsMessage.builder()
                .jobId(configDO.getJobId())
                .projectId(configDO.getProjectId())
                .projectName(projectName)
                .projectType(projectType)
                .jobName(getJobName(configDO.getJobId(), configDO.getProjectId()))
                .initiatorId(initiatorId)
                .initiatorName(initiatorName)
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

    /**
     * Retrieves necessary information for vote message list display.
     *
     * @param voteId the ID of the vote request
     * @return vote message information for list display
     * @throws SecretpadException if vote request is not found
     */
    @Override
    public AbstractVoteTypeMessage getMessageListNecessaryInfo(String voteId) {
        Optional<CommonProjectApprovalConfigDO> configOptional = commonProjectApprovalConfigRepository.findByVoteId(voteId);
        if (!configOptional.isPresent()) {
            LOGGER.warn("can not find common project approval config: voteId={}", voteId);
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        CommonProjectApprovalConfigDO config = configOptional.get();
        JobTypeResolver.JobType jobType = jobTypeResolver.determineJobType(config.getJobId());
        String projectName = "";
        String projectType = "";
        ProjectDO projectDO = projectRepository.findByIdIncludingDeleted(config.getProjectId());
        if (projectDO != null) {
            projectName = projectDO.getName();
            projectType = projectDO.getProjectType();
        }
        return CommonJobListMessage.builder()
                .projectId(config.getProjectId())
                .projectName(projectName)
                .projectType(projectType)
                .jobId(config.getJobId())
                .jobType(jobType.name())
                .build();
    }

    /**
     * Handles callback operations when a vote is approved.
     * <p>
     * This method processes the approved vote by executing the corresponding job
     * based on the job type (PSI or FI). It updates job status and initiates
     * job execution through the appropriate job chain.
     * </p>
     *
     * @param voteRequestDO the approved vote request
     * @throws SecretpadException if job processing fails
     */
    @Override
    @Transactional
    public void doCallBackApproved(VoteRequestDO voteRequestDO) {
        LOGGER.info("handle vote approved callback: voteId={}", voteRequestDO.getVoteID());

        String initiator = voteRequestDO.getInitiator();
        boolean shouldHandleCallback = false;
        
        if (envService.isAutonomy()) {
            shouldHandleCallback = envService.isCurrentInstEnvironment(initiator);
        } else {
            // 中心-边缘模式：统一由中心节点处理所有回调
            if (envService.isCenter()) {
                // 中心节点处理所有回调（包括边缘节点发起的审批）
                shouldHandleCallback = true;
                LOGGER.info("center node handle vote approved callback: initiator={}, voteId={}", initiator, voteRequestDO.getVoteID());
            } else {
                // 边缘节点不处理任何回调，统一由中心节点处理
                shouldHandleCallback = false;
            }
        }
        
        if (!shouldHandleCallback) {
            LOGGER.info("edge node skip vote approved callback, handle by center node: initiator={}, currentNodeId={}, platformType={}", 
                       initiator, envService.getPlatformNodeId(), envService.getPlatformType());
            return;
        }

        VoteRequestBody voteRequestBody = getVoteRequestBody(voteRequestDO);
        String approvedActionStr = voteRequestBody.getApprovedAction();
  
        if (StringUtils.isEmpty(approvedActionStr) || !approvedActionStr.startsWith(VoteTypeEnum.COMMON_JOB_CREATE.name())) {
            String errMsg = "handle vote approved callback failed: invalid callback action";
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }

        String actionJson = approvedActionStr.substring(VoteTypeEnum.COMMON_JOB_CREATE.name().length() + 1);
        CommonJobCallBackAction callBackAction;
        try {
            callBackAction = JsonUtils.toJavaObject(actionJson, CommonJobCallBackAction.class);
        } catch (Exception e) {
            String errMsg = "handle vote approved callback failed: parse callback action failed";
            LOGGER.error(errMsg + ": {}", e.getMessage());
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }

        String jobId = callBackAction.getJobId();
        String projectId = callBackAction.getProjectId();
        try {
            JobTypeResolver.JobType jobType = jobTypeResolver.determineJobType(jobId);
            LOGGER.info("handle vote approved callback, jobType={}, jobId={}, projectId={}", jobType, jobId, projectId);
            switch (jobType) {
                case PSI:
                    handlePsiJobApproved(jobId, projectId, voteRequestDO);
                    break;
                case FI:
                    handleFiJobApproved(jobId, projectId, voteRequestDO);
                    break;
                case UNKNOWN:
                default:
                    String errMsg = String.format("handle vote approved callback failed: can not find job record, jobId=%s", jobId);
                    LOGGER.error(errMsg);
                    voteRequestDO.setMsg(errMsg);
                    failed(voteRequestDO);
                    return;
            }

            if (!VoteExecuteEnum.FAILED.name().equals(voteRequestDO.getExecuteStatus())) {
                success(voteRequestDO);
                LOGGER.info("handle vote approved callback success, jobId={}, projectId={}", jobId, projectId);
            }
        } catch (Exception e) {
            LOGGER.error("handle vote approved callback failed: {}", e.getMessage(), e);
            voteRequestDO.setMsg(e.getMessage());
            failed(voteRequestDO);
        }
    }

    /**
     * Handles callback operations when a vote is rejected.
     * <p>
     * This method processes the rejected vote by updating the corresponding job
     * status to rejected and performing necessary cleanup operations.
     * </p>
     *
     * @param voteRequestDO the rejected vote request
     * @throws SecretpadException if job processing fails
     */
    @Override
    @Transactional
    public void doCallBackRejected(VoteRequestDO voteRequestDO) {
        LOGGER.info("doCallBackRejected, voteId={}", voteRequestDO.getVoteID());

        String initiator = voteRequestDO.getInitiator();
        boolean shouldHandleCallback = false;
        
        if (envService.isAutonomy()) {
            // P2P模式：使用机构ID判断，只有发起方环境才处理回调
            shouldHandleCallback = envService.isCurrentInstEnvironment(initiator);
        } else {
            // 中心-边缘模式：统一由中心节点处理所有回调
            if (envService.isCenter()) {
                // 中心节点处理所有回调（包括边缘节点发起的审批）
                shouldHandleCallback = true;
                LOGGER.info("center node handle rejected callback, initiator={}, voteId={}", initiator, voteRequestDO.getVoteID());
            } else {
                // 边缘节点不处理任何回调，统一由中心节点处理
                shouldHandleCallback = false;
                LOGGER.info("edge node skip rejected callback, initiator={}, currentNodeId={}", 
                           initiator, envService.getPlatformNodeId());
            }
        }
        
        if (!shouldHandleCallback) {
            LOGGER.info("edge node skip rejected callback, initiator={}, currentNodeId={}, platformType={}", 
                       initiator, envService.getPlatformNodeId(), envService.getPlatformType());
            return;
        }

        VoteRequestBody voteRequestBody = getVoteRequestBody(voteRequestDO);
        String rejectedActionStr = voteRequestBody.getRejectedAction();
 
        if (StringUtils.isEmpty(rejectedActionStr) || !rejectedActionStr.startsWith(VoteTypeEnum.COMMON_JOB_CREATE.name())) {
            String errMsg = "edge node handle rejected callback failed: 无效的回调动作";
            LOGGER.error(errMsg);
            voteRequestDO.setMsg(errMsg);
            failed(voteRequestDO);
            return;
        }
        
        try {
            String rejectedAction = rejectedActionStr.substring(VoteTypeEnum.COMMON_JOB_CREATE.name().length() + 1);
            LOGGER.info("rejectedAction = {}", rejectedAction);
            CommonJobCallBackAction callBackAction = JsonUtils.toJavaObject(rejectedAction, CommonJobCallBackAction.class);
            
            String jobId = callBackAction.getJobId();
            String projectId = callBackAction.getProjectId();

            JobTypeResolver.JobType jobType = jobTypeResolver.determineJobType(jobId);
            switch (jobType) {
                case PSI:
                    handlePsiJobRejected(jobId, projectId, voteRequestDO);
                    break;
                case FI:
                    handleFiJobRejected(jobId, projectId, voteRequestDO);
                    break;
                case UNKNOWN:
                default:
                    String errMsg = String.format("edge node handle rejected callback failed: unkonw job type, jobId=%s", jobId);
                    LOGGER.error(errMsg);
                    voteRequestDO.setMsg(errMsg);
                    failed(voteRequestDO);
                    break;
            }
        } catch (Exception e) {
            LOGGER.error("edge node handle rejected callback failed: {}", e.getMessage(), e);
            voteRequestDO.setMsg(e.getMessage());
            failed(voteRequestDO);
        }
    }

    /**
     * Verify signature of vote request message
     * 
     * @param voteRequestMessage the vote request message to verify
     * @return true if signature is valid or verification is skipped, false otherwise
     * @throws Exception if signature verification fails
     */
    public boolean verifySignature(VoteRequestMessage voteRequestMessage) throws Exception {
        LOGGER.info("Starting signature verification for vote request message");
        
        String voteRequestMessageBodyBase64 = voteRequestMessage.getBody();
        List<String> certChain = voteRequestMessage.getCertChain();
        String voteRequestSignature = voteRequestMessage.getVoteRequestSignature();
        
        if (certChain == null || voteRequestSignature == null) {
            LOGGER.info("Skipping signature verification due to missing certificate chain or signature");
            return true;
        }
        
        if (StringUtils.isEmpty(voteRequestMessageBodyBase64)) {
            LOGGER.error("Vote request message body is empty, cannot verify signature");
            throw new IllegalArgumentException("Vote request message body cannot be empty");
        }
        
        if (certChain.isEmpty()) {
            LOGGER.error("Certificate chain is empty, cannot verify signature");
            throw new IllegalArgumentException("Certificate chain cannot be empty");
        }
        
        try {
            boolean result = EncryptUtils.verifySHA256withRSA(
                voteRequestMessageBodyBase64.getBytes(), 
                certChain.get(0), 
                voteRequestSignature
            );
            
            if (result) {
                LOGGER.info("Signature verification completed successfully");
            } else {
                LOGGER.error("Signature verification failed - signature does not match");
            }
            
            return result;
        } catch (Exception e) {
            LOGGER.error("Unexpected error during signature verification: {}", e.getMessage(), e);
            throw e;
        }
    }

    @Override
    public List<? extends PartyVoteStatus> getPartyStatusByVoteID(String voteID) {
        Optional<VoteRequestDO> voteRequestDOOptional = voteRequestRepository.findById(voteID);
        VoteRequestDO voteRequestDO = voteRequestDOOptional.get();
        Set<VoteRequestDO.PartyVoteInfo> partyVoteInfos = voteRequestDO.getPartyVoteInfos();
        List<PartyVoteStatus> partyVoteStatusList = new ArrayList<>();
        
        String initiator = voteRequestDO.getInitiator();
        boolean isCenterEdgeMode = centerNodeService.isCenterNode(initiator);
        
        Map<String, String> nameMap = new HashMap<>();
        if (isCenterEdgeMode) {
            List<String> nodeIds = partyVoteInfos.stream()
                    .map(VoteRequestDO.PartyVoteInfo::getPartyId)
                    .collect(Collectors.toList());
            List<NodeDO> nodeDOS = nodeRepository.findByNodeIdIn(nodeIds);
            nameMap = nodeDOS.stream().collect(Collectors.toMap(NodeDO::getNodeId, NodeDO::getName));
        } else {
            // P2P mode: partyId is institution ID, query institution info
            if (envService.isCenter() || envService.isEdge()) {
                List<String> partyIds = partyVoteInfos.stream()
                        .map(VoteRequestDO.PartyVoteInfo::getPartyId)
                        .collect(Collectors.toList());
                List<NodeDO> nodeDOS = nodeRepository.findByNodeIdIn(partyIds);
                nameMap = nodeDOS.stream().collect(Collectors.toMap(NodeDO::getNodeId, NodeDO::getName));
                LOGGER.debug("Center/Edge deployment mode: using node info for party vote status");
            } else {
                // For normal P2P deployment, query institution info
                List<String> instIds = partyVoteInfos.stream()
                        .map(VoteRequestDO.PartyVoteInfo::getPartyId)
                        .collect(Collectors.toList());
                List<InstDO> instDOS = instRepository.findByInstIdIn(instIds);
                nameMap = instDOS.stream().collect(Collectors.toMap(InstDO::getInstId, InstDO::getName));
            }
        }
        
        for (VoteRequestDO.PartyVoteInfo partyVoteInfo : partyVoteInfos) {
            PartyVoteStatus partyVoteStatus = PartyVoteStatus.builder()
                    .reason(partyVoteInfo.getReason())
                    .action(partyVoteInfo.getAction())
                    .participantID(partyVoteInfo.getPartyId())
                    .participantName(nameMap.get(partyVoteInfo.getPartyId()))
                    .build();
            partyVoteStatusList.add(partyVoteStatus);
        }
        return partyVoteStatusList;
    }

    /**
     * Perform pre-check validation for job approval request
     * 
     * @param nodeId node identifier initiating the vote
     * @param voteConfig vote configuration containing job and project details
     * @throws SecretpadException when validation fails
     */
    @Override
    protected void preCheck(String nodeId, AbstractVoteConfig voteConfig) {
        LOGGER.info("Starting job approval pre-check validation: nodeId={}", nodeId);
        
        try {
            // Validate vote configuration object
            if (!nodeId.equals(localNodeId)) {
                LOGGER.error("Non-self-initiated vote is not allowed, nodeId={}, localNodeId={}", nodeId, localNodeId);
                throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "Non-self-initiated vote is not allowed, nodeId=" + nodeId + ", localNodeId=" + localNodeId);
            }
            if (voteConfig == null) {
                LOGGER.error("Vote configuration is null for nodeId: {}", nodeId);
                throw SecretpadException.of(VoteErrorCode.VOTE_CONFIG_IS_NULL);
            }
            
            if (!(voteConfig instanceof CommonProjectJobVoteConfig)) {
                LOGGER.error("Invalid vote configuration type: expected CommonProjectJobVoteConfig, got {} for nodeId: {}", 
                        voteConfig.getClass().getSimpleName(), nodeId);
                throw SecretpadException.of(VoteErrorCode.VOTE_CONFIG_TYPE_ERROR);
            }

            CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
            String projectId = config.getProjectId();
            String jobId = config.getJobId();
            List<String> participants = config.getParticipants();
            
            LOGGER.debug("Validating job approval parameters: projectId={}, jobId={}, participantCount={}", 
                    projectId, jobId, participants != null ? participants.size() : 0);
            
            // Validate basic parameters
            if (StringUtils.isBlank(projectId)) {
                LOGGER.error("Project ID is blank for job approval request from nodeId: {}", nodeId);
                throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "Project ID cannot be empty");
            }
            
            if (StringUtils.isBlank(jobId)) {
                LOGGER.error("Job ID is blank for project: {} from nodeId: {}", projectId, nodeId);
                throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "Job ID cannot be empty");
            }
            
            if (CollectionUtils.isEmpty(participants)) {
                LOGGER.error("Participants list is empty for job: {} in project: {} from nodeId: {}", 
                        jobId, projectId, nodeId);
                throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "Participants list cannot be empty");
            }
            
            // Special validation for center-edge deployment mode
            if (centerNodeService.isCenterNode(nodeId)) {
                LOGGER.info("Center node initiating approval: nodeId={}, participantCount={}", 
                        nodeId, participants.size());
                
                // For center node initiation, participants should be edge nodes, requiring at least 2 edge nodes
                List<String> edgeNodes = participants.stream()
                        .filter(participant -> !centerNodeService.isCenterNode(participant))
                        .collect(Collectors.toList());
                
                LOGGER.debug("Edge nodes identified: count={}, nodes={}", edgeNodes.size(), edgeNodes);
                
                if (edgeNodes.size() < 2) {
                    LOGGER.error("Insufficient edge nodes for center node approval: required=2, actual={}, edgeNodes={}", 
                            edgeNodes.size(), edgeNodes);
                    throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, 
                        "Center node approval requires at least 2 edge nodes, current edge node count: " + edgeNodes.size());
                }
                
                LOGGER.info("Center node approval pre-check passed: edgeNodeCount={}", edgeNodes.size());
            } else {
                // P2P mode validation for edge node initiation
                LOGGER.info("Edge node initiating approval in P2P mode: nodeId={}", nodeId);
                LOGGER.debug("P2P mode participants: {}", participants);
            }
                    
        } catch (SecretpadException e) {
            LOGGER.error("Job approval pre-check validation failed: nodeId={}, error={}", nodeId, e.getMessage());
            throw e;
        } catch (Exception e) {
            LOGGER.error("Unexpected error during job approval pre-check validation: nodeId={}, error={}", 
                    nodeId, e.getMessage(), e);
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "Pre-check validation failed: " + e.getMessage());
        }
    }

    @Override
    protected void createVoteConfig(String voteId, String nodeId, AbstractVoteConfig voteConfig) {
        LOGGER.info("create vote config: voteId={}, nodeId={}", voteId, nodeId);
        
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        String jobId = config.getJobId();
        String projectId = config.getProjectId();
        List<String> parties = config.getParticipants();
        List<ParticipantNodeInstVO> participantNodeInstVOS = config.getParticipantNodeInstVOS();
        CommonProjectApprovalConfigDO approvalConfig = CommonProjectApprovalConfigDO.builder()
                .voteId(voteId)
                .jobId(jobId)
                .initiator(nodeId)
                .projectId(projectId)
                .participantNodeInfo(participantNodeInstVOS)
                .parties(parties)
                .type(VoteTypeEnum.COMMON_JOB_CREATE.name())
                .build();
        
        commonProjectApprovalConfigRepository.save(approvalConfig);
        LOGGER.info("create vote config success: voteId={}, jobId={}, projectId={}, participant count={}", 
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
        return Lists.newArrayList(nodeId);
    }

    @Override
    protected List<String> getVoters(String nodeId, AbstractVoteConfig voteConfig) {
        CommonProjectJobVoteConfig config = (CommonProjectJobVoteConfig) voteConfig;
        List<String> allParticipants = config.getParticipants();
        List<String> voters = Lists.newArrayList();
        
        if (centerNodeService.isCenterNode(nodeId)) {
            LOGGER.info("center node initiate vote, voters are all edge nodes: {}", allParticipants);
            // 中心节点发起时，所有参与方都是投票者（边缘节点）
            voters.addAll(allParticipants);
        } else {
            // 边缘节点发起时，投票者是除发起方外的其他参与方
            for (String participant : allParticipants) {
                if (!participant.equals(nodeId)) {
                    voters.add(participant);
                }
            }
        }
        
        LOGGER.info("node {} initiate vote, voters are: {}", nodeId, voters);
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
        
        String jobName = jobTypeResolver.getJobName(jobId);
        if (jobName == null) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, 
                    JOB_NOT_EXISTS_MSG + jobId);
        }
        
        return jobName;
    }
    
    @Override
    protected String generateVoteRequestMsg(String initiatorId, AbstractVoteConfig voteConfig, String voteId) {
        String majorNodeId = envService.getPlatformNodeId();
        List<String> voters = getVoters(initiatorId, voteConfig);
        List<String> executors = getExecutors(initiatorId, voteConfig);
        
        // 在中心-边缘模式下，voteCounter应该是中心节点；P2P模式下使用发起方节点
        String voteCounter;
        if (!envService.isAutonomy()) {
            // 中心-边缘模式：统一使用中心节点作为voteCounter
            voteCounter = majorNodeId;
            LOGGER.info(CENTER_EDGE_MODE_LOG, majorNodeId, initiatorId);
        } else {
            // P2P模式：使用发起方节点作为voteCounter
            voteCounter = initiatorId;
            LOGGER.info(P2P_MODE_LOG, initiatorId);
        }
        
        VoteRequestBody voteRequestBody = VoteRequestBody.builder()
                .rejectedAction(getRejectAction(initiatorId, voteConfig))
                .approvedAction(getApprovedAction(initiatorId, voteConfig))
                .type(getVoteType())
                .approvedThreshold(voters.size())
                .initiator(initiatorId)
                .voteRequestID(voteId)
                .voteCounter(voteCounter)
                .voters(voters)
                .executors(executors)
                .build();
        LOGGER.info(MAJOR_NODE_ID_LOG, majorNodeId);
        Certificate.GenerateKeyCertsResponse generateKeyCertsResponse = certificateService.generateCertByNodeID(majorNodeId);
        String voteRequestBodyBase64 = Base64Utils.encode(JsonUtils.toJSONString(voteRequestBody).getBytes());
        String key = generateKeyCertsResponse.getKey();
        VoteRequestMessage voteRequestMessage = VoteRequestMessage.builder()
                .body(voteRequestBodyBase64)
                .voteRequestSignature(EncryptUtils.signSHA256withRSA(voteRequestBodyBase64.getBytes(), key))
                .certChain(generateKeyCertsResponse.getCertChainList())
                .build();
        LOGGER.info(VOTE_MESSAGE_GENERATED_LOG, voteRequestMessage);
        return JsonUtils.toJSONString(voteRequestMessage);
    }

    private String getJobName(String jobId, String projectId) {
        return jobTypeResolver.getJobName(jobId);
    }

    private void handlePsiJobRejected(String jobId, String projectId, VoteRequestDO voteRequestDO) {
        handleJobRejected(jobId, PSI_JOB_TYPE, voteRequestDO, 
            () -> psiProjectJobRepository.findByJobId(jobId),
            job -> {
                PsiProjectJobDO psiJob = (PsiProjectJobDO) job;
                String safeProjectId = psiJob.getUpk().getProjectId();
                return StringUtils.isEmpty(safeProjectId) ? DatatableConstants.PSI_PROJECT_ID : safeProjectId;
            },
            job -> {
                PsiProjectJobDO psiJob = (PsiProjectJobDO) job;
                psiJob.setStatus(CommonJobStatusEnum.REJECTED.name());
                psiJob.setErrMsg(JOB_APPROVAL_REJECTED_MSG);
                psiProjectJobRepository.save(psiJob);
            });
    }

    private void handlePsiJobApproved(String jobId, String projectId, VoteRequestDO voteRequestDO) {
        handleJobApproved(jobId, PSI_JOB_TYPE, voteRequestDO,
            () -> psiProjectJobRepository.findByJobId(jobId),
            job -> {
                PsiProjectJobDO psiJob = (PsiProjectJobDO) job;
                String safeProjectId = psiJob.getUpk().getProjectId();
                return StringUtils.isEmpty(safeProjectId) ? DatatableConstants.PSI_PROJECT_ID : safeProjectId;
            },
            job -> {
                PsiProjectJobDO psiJob = (PsiProjectJobDO) job;
                psiJob.setStatus(CommonJobStatusEnum.APPROVE.name());
                psiJob.setGmtModified(LocalDateTime.now());
                psiProjectJobRepository.save(psiJob);
            },
            (jobIdParam, safeProjectId) -> {
                try {
                    psiJobChain.proceed(jobIdParam);
                    LOGGER.info(PSI_JOB_AUTO_STARTED_LOG, jobIdParam);
                } catch (SecretpadException e) {
                    LOGGER.warn(PSI_JOB_AUTO_START_FAILED_LOG, jobIdParam, e.getMessage());
                    if (e.getErrorCode().equals(JobErrorCode.JOB_ALREADY_COMPLETED)) {
                        projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobIdParam, safeProjectId, e.getMessage());
                    } else {
                        projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.WARN, jobIdParam, safeProjectId, JOB_AUTO_START_FAILED_MSG + e.getMessage());
                    }
                } catch (Exception e) {
                    LOGGER.error(PSI_JOB_AUTO_START_ERROR_LOG, jobIdParam, e);
                    projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobIdParam, safeProjectId, JOB_AUTO_START_SYSTEM_ERROR_MSG);
                }
            });
    }
    
    private void handleFiJobApproved(String jobId, String projectId, VoteRequestDO voteRequestDO) {
        handleJobApproved(jobId, FI_JOB_TYPE, voteRequestDO,
            () -> fiProjectJobRepository.findByJobId(jobId),
            job -> DatatableConstants.FI_PROJECT_ID,
            job -> {
                FiProjectJobDO fiJob = (FiProjectJobDO) job;
                fiJob.setStatus(CommonJobStatusEnum.APPROVE.name());
                fiJob.setGmtModified(LocalDateTime.now());
                fiProjectJobRepository.save(fiJob);
            },
            (jobIdParam, safeProjectId) -> {
                try {
                    fiJobExecutor.execute(jobIdParam, FiJobExecutor.ExecuteStage.PSI);
                    LOGGER.info(FI_JOB_AUTO_STARTED_LOG, jobIdParam);
                } catch (Exception e) {
                    LOGGER.error(FI_JOB_AUTO_START_FAILED_LOG, jobIdParam, e.getMessage(), e);
                    projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobIdParam, safeProjectId, JOB_AUTO_START_FAILED_MSG + e.getMessage());
                }
            });
    }

    private void handleFiJobRejected(String jobId, String projectId, VoteRequestDO voteRequestDO) {
        handleJobRejected(jobId, FI_JOB_TYPE, voteRequestDO,
            () -> fiProjectJobRepository.findByJobId(jobId),
            job -> DatatableConstants.FI_PROJECT_ID,
            job -> {
                FiProjectJobDO fiJob = (FiProjectJobDO) job;
                fiJob.setStatus(CommonJobStatusEnum.REJECTED.name());
                fiJob.setErrMsg(JOB_APPROVAL_REJECTED_MSG);
                fiProjectJobRepository.save(fiJob);
            });
    }

    /**
     * Extract vote request body from vote request DO
     * 
     * @param voteRequestDO the vote request data object
     * @return parsed vote request body
     * @throws SecretpadException if parsing fails
     */
    private VoteRequestBody getVoteRequestBody(VoteRequestDO voteRequestDO) {
        if (voteRequestDO == null) {
            LOGGER.error("Vote request DO is null");
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        
        String requestMsg = voteRequestDO.getRequestMsg();
        if (StringUtils.isBlank(requestMsg)) {
            LOGGER.error("Vote request message is empty for voteId: {}", voteRequestDO.getVoteID());
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED);
        }
        
        try {
            LOGGER.debug("Parsing vote request message for voteId: {}", voteRequestDO.getVoteID());
            VoteRequestMessage voteRequestMessage = JsonUtils.toJavaObject(requestMsg, VoteRequestMessage.class);
            
            if (voteRequestMessage == null || StringUtils.isBlank(voteRequestMessage.getBody())) {
                LOGGER.error("Vote request message body is empty for voteId: {}", voteRequestDO.getVoteID());
                throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED);
            }
            
            String voteRequestMessageBodyBase64 = voteRequestMessage.getBody();
            String voteRequestBodyStr = new String(Base64Utils.decode(voteRequestMessageBodyBase64));
            
            VoteRequestBody result = JsonUtils.toJavaObject(voteRequestBodyStr, VoteRequestBody.class);
            if (result == null) {
                LOGGER.error("Failed to parse vote request body for voteId: {}", voteRequestDO.getVoteID());
                throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED);
            }
            
            LOGGER.debug("Successfully parsed vote request body for voteId: {}", voteRequestDO.getVoteID());
            return result;
        } catch (Exception e) {
            LOGGER.error("Failed to parse vote request body for voteId: {}, error: {}", 
                    voteRequestDO.getVoteID(), e.getMessage(), e);
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, e);
        }
    }

    /**
     * Create job callback action from vote configuration
     * 
     * @param config the common project job vote configuration
     * @return job callback action with job ID and project ID
     * @throws SecretpadException if configuration is invalid
     */
    private CommonJobCallBackAction getJobCallBackAction(CommonProjectJobVoteConfig config) {
        if (config == null) {
            LOGGER.error("Vote configuration is null");
            throw SecretpadException.of(VoteErrorCode.VOTE_CONFIG_IS_NULL);
        }
        
        String jobId = config.getJobId();
        String projectId = config.getProjectId();
        
        if (StringUtils.isBlank(jobId)) {
            LOGGER.error("Job ID is empty in vote configuration");
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS);
        }
        
        if (StringUtils.isBlank(projectId)) {
            LOGGER.error("Project ID is empty in vote configuration for jobId: {}", jobId);
            throw SecretpadException.of(VoteErrorCode.VOTE_CONFIG_TYPE_ERROR);
        }
        
        LOGGER.debug("Creating job callback action for jobId: {}, projectId: {}", jobId, projectId);
        
        return CommonJobCallBackAction.builder()
                .jobId(jobId)
                .projectId(projectId)
                .build();
    }

    /**
     * Verify certificate chain for the specified initiator
     * 
     * @param initiator the node ID of the certificate initiator
     * @param certChain the certificate chain to verify
     * @throws SecretpadException if certificate verification fails
     */
    private void verifyCert(String initiator, List<String> certChain) {
        LOGGER.info("Starting certificate verification for initiator: {}", initiator);
        
        try {
            String cert = nodeManager.getCert(initiator);
            if (StringUtils.isEmpty(cert)) {
                LOGGER.error("Certificate not found for initiator: {}", initiator);
                throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR);
            }
            
            if (certChain == null || certChain.size() < 2) {
                LOGGER.error("Invalid certificate chain for initiator: {}, chain size: {}", 
                           initiator, certChain != null ? certChain.size() : 0);
                throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR);
            }
            
            String rootCert = certChain.get(1);
            if (!EncryptUtils.compareCertPubKey(cert, rootCert)) {
                LOGGER.error("Certificate public key mismatch for initiator: {}", initiator);
                throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR);
            }
            
            boolean success = EncryptUtils.validateCertChain(certChain);
            if (!success) {
                LOGGER.error("Certificate chain validation failed for initiator: {}", initiator);
                throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR);
            }
            
            LOGGER.info("Certificate verification completed successfully for initiator: {}", initiator);
        } catch (SecretpadException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.error("Unexpected error during certificate verification for initiator: {}", initiator, e);
            throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR, e);
        }
    }

    /**
     * Verify signature and certificate chain for vote request message
     */
    private void verify(VoteRequestMessage voteRequestMessage, VoteRequestBody voteRequestBody) {
        // Skip verification if certificate chain or signature is missing
        if (voteRequestMessage.getCertChain() == null || voteRequestMessage.getVoteRequestSignature() == null) {
            LOGGER.info("Skip signature verification because certChain or signature is null");
            return;
        }
        
        // In center-edge mode, always use vote counter for certificate verification
        // In P2P mode, use initiator for certificate verification
        String certNodeId;
        if (!envService.isAutonomy()) {
            // Center-edge mode: use vote counter (center node) for certificate verification
            certNodeId = voteRequestBody.getVoteCounter();
            LOGGER.info("Center-edge mode: using vote counter for cert verification, voteCounter: {}", certNodeId);
        } else {
            // P2P mode: use initiator for certificate verification
            certNodeId = voteRequestBody.getInitiator();
            LOGGER.info("P2P mode: using initiator for cert verification, initiator: {}", certNodeId);
        }
        
        if (StringUtils.isEmpty(certNodeId)) {
            LOGGER.error("Certificate node ID is empty, cannot verify certificate");
            throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR);
        }
        
        List<String> certChain = voteRequestMessage.getCertChain();
        try {
            LOGGER.info("Starting signature verification for voteRequestMessage: {}", voteRequestMessage);
            verifySignature(voteRequestMessage);
            LOGGER.info("Signature verification success, verifying certificate for certNodeId: {}", certNodeId);
            verifyCert(certNodeId, certChain);
            LOGGER.info("Certificate verification success for certNodeId: {}", certNodeId);

        } catch (Exception e) {
            LOGGER.error("Verification failed for certNodeId: {}", certNodeId, e);
            throw SecretpadException.of(SystemErrorCode.VERIFY_SIGNATURE_ERROR, e);
        }
    }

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
                NodeDO voteNodeInfo = nodeRepository.findByNodeId(partyVoteInfo.getPartyId());
                String voteNodeName = voteNodeInfo != null ? voteNodeInfo.getName() : null;
                if (partyVoteInfo.getPartyId().equals(kusciaSystemNodeId)) {
                    voteNodeName = centerNodeName;
                }
                PartyVoteStatus partyVoteStatus = PartyVoteStatus.builder()
                        .reason(partyVoteInfo.getReason())
                        .action(partyVoteInfo.getAction())
                        .participantID(partyVoteInfo.getPartyId())
                        .participantName(envService.isAutonomy() ? instMap.get(partyVoteInfo.getPartyId()) : voteNodeName)
                        .build();
                partyVoteStatusList.add(partyVoteStatus);
            }
        }
        
        return partyVoteStatusList;
    }

    public void setJobHandlers(List<AbstractJobHandler> jobHandlers) {
        this.jobHandlers = jobHandlers;
    }
}