/*
 * Copyright 2023 Ant Group Co., Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.errorcode.VoteErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.*;
import org.secretflow.secretpad.manager.integration.noderoute.NodeRouteManager;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.VoteInviteDO;
import org.secretflow.secretpad.persistence.entity.VoteRequestDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.ProjectDO;
import org.secretflow.secretpad.persistence.entity.InstDO;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.CertificateService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.MessageService;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.service.enums.VoteStatusEnum;
import org.secretflow.secretpad.service.enums.VoteSyncTypeEnum;
import org.secretflow.secretpad.service.enums.VoteTypeEnum;
import org.secretflow.secretpad.service.handler.vote.VoteTypeHandler;
import org.secretflow.secretpad.service.model.approval.VoteReplyBody;
import org.secretflow.secretpad.service.model.approval.VoteReplyMessage;
import org.secretflow.secretpad.service.model.approval.VoteRequestBody;
import org.secretflow.secretpad.service.model.approval.VoteRequestMessage;
import org.secretflow.secretpad.service.model.datasync.vote.DbSyncRequest;
import org.secretflow.secretpad.service.model.message.*;
import org.secretflow.secretpad.service.model.psi.PsiJobListVO;
import org.secretflow.secretpad.service.model.psi.PsiJobListRequest;
import org.secretflow.secretpad.service.model.fi.FiJobListVO;
import org.secretflow.secretpad.service.model.fi.FiJobListRequest;
import org.secretflow.secretpad.service.util.DbSyncUtil;
import org.secretflow.secretpad.persistence.entity.CommonProjectApprovalConfigDO;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.log.AdminLogParams;
import org.secretflow.secretpad.service.log.AdminLogParams.OperationType;
import org.secretflow.secretpad.service.log.AdminLogParams.Module;
import org.secretflow.secretpad.manager.integration.datatable.AbstractDatatableManager;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.v1alpha1.kusciaapi.Certificate;

import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.beans.factory.annotation.Value;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * MessageServiceImplement.
 *
 * @author cml
 * @date 2023/09/20
 */
@Service
@RequiredArgsConstructor
public class MessageServiceImpl implements MessageService {
    private final static Logger LOGGER = LoggerFactory.getLogger(MessageServiceImpl.class);

    private final VoteInviteRepository voteInviteRepository;

    private final VoteRequestRepository voteRequestRepository;

    private final NodeRepository nodeRepository;

    private final InstRepository instRepository;

    private final Map<VoteTypeEnum, VoteTypeHandler> voteTypeHandlerMap;


    private final VoteRequestCustomRepository voteRequestCustomRepository;

    private final VoteInviteCustomRepository voteInviteCustomRepository;

    private final EnvService envService;

    private final CertificateService certificateService;

    private final CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository;

    private final ProjectJobLogService projectJobLogService;

    private final NodeRouteManager nodeRouteManager;

    private final ExternalLogService externalLogService;

    private final PsiJobService psiJobService;

    private final FiProjectJobService fiProjectJobService;

    private final ObjectMapper objectMapper;

    private final PsiProjectJobRepository psiProjectJobRepository;

    private final PsiJobConfigRepository psiJobConfigRepository;

    private final FiProjectJobRepository fiProjectJobRepository;

    private final FiJobConfigRepository fiJobConfigRepository;

    private final ProjectRepository projectRepository;

    private final AbstractDatatableManager abstractDatatableManager;

    @Value("${secretpad.node-id}")
    private String localNodeId;

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void reply(String action, String reason, String voteParticipantId, String voteId) {
        identityVerification(voteParticipantId);
        Optional<VoteInviteDO> voteInviteDOOptional = voteInviteRepository.findById(new VoteInviteDO.UPK(voteId, voteParticipantId));
        if (voteInviteDOOptional.isEmpty()) {
            LOGGER.error("Cannot find vote info by voteID {} and voteParticipantID {}.", voteId, voteParticipantId);
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        VoteInviteDO voteInviteDO = voteInviteDOOptional.get();
        String voter = voteTypeHandlerMap.get(VoteTypeEnum.valueOf(voteInviteDO.getType())).getVoter(voteParticipantId);
        Optional<VoteRequestDO> optionalVoteRequestDO = voteRequestRepository.findById(voteId);
        if (optionalVoteRequestDO.isEmpty()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        // Check whether the route exists, master node routing and invitation node routing, double check
        checkVoteRoute(voteInviteDO);
        VoteRequestDO voteRequestDO = optionalVoteRequestDO.get();
        String requestMsg = voteRequestDO.getRequestMsg();
        String teeAction = VoteStatusEnum.APPROVED.name().equals(action) ? "APPROVE" : "REJECT";
        LOGGER.debug("requestMsg = {},voteID = {}", requestMsg, voteId);
        VoteRequestMessage voteRequestMessage = JsonUtils.toJavaObject(requestMsg, VoteRequestMessage.class);
        String voteType = voteRequestDO.getType();
        List<String> executors = voteRequestDO.getExecutors();
        boolean teeNodeRoute = (StringUtils.equals(VoteTypeEnum.NODE_ROUTE.name(), voteType) && executors.contains("tee"));
        if (!teeNodeRoute) {
            if (StringUtils.isBlank(voteRequestMessage.getVoteRequestSignature())) {
                throw SecretpadException.of(VoteErrorCode.VOTE_SIGNATURE_SYNCHRONIZING);
            }
        }

        VoteRequestBody voteRequestBody;
        voteRequestBody = JsonUtils.toJavaObject(new String(Base64Utils.decode(voteRequestMessage.getBody())), VoteRequestBody.class);
        if (!voteRequestBody.getVoters().contains(voteParticipantId)) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED);
        }
        //tee node route can not sign in tee node,so skip
        if (teeNodeRoute) {
            voteInviteDO.setAction(action);
        } else {
            Certificate.GenerateKeyCertsResponse generateKeyCertsResponse = certificateService.generateCertByNodeID(voter);
            String privateKey = generateKeyCertsResponse.getKey();
            List<String> certChainList = generateKeyCertsResponse.getCertChainList();
            VoteReplyBody voteReplyBodyBaseInfo = VoteReplyBody.builder()
                    .voteRequestID(voteId)
                    .voter(voter)
                    .action(teeAction)
                    .build();
            String voteStr = JsonUtils.toJSONString(voteReplyBodyBaseInfo);
            String invitorBase64Signature = Base64Utils.encode(voteStr.getBytes());
            String initiatorBase64Signature = voteRequestMessage.getVoteRequestSignature();
            String sign = EncryptUtils.signSHA256withRSA((invitorBase64Signature + initiatorBase64Signature).getBytes(), privateKey);
            List<String> decodeChain = certChainList.stream().map(e -> new String(Base64Utils.decode(e))).collect(Collectors.toList());
            VoteReplyMessage voteReplyMessage = VoteReplyMessage.builder()
                    .body(invitorBase64Signature)
                    .certChain(decodeChain)
                    .signature(sign)
                    .build();
            voteInviteDO.setVoteMsg(JsonUtils.toJSONString(voteReplyMessage));
            voteInviteDO.setAction(action);
        }
        voteInviteDO.setReason(reason);

        PlatformTypeEnum platformType = envService.getPlatformType();
        DbSyncRequest dbSyncRequest = DbSyncRequest.builder().syncDataType(VoteSyncTypeEnum.VOTE_INVITE.name()).projectNodesInfo(voteInviteDO).build();
        switch (platformType) {
            //center,it is embedded node
            case CENTER -> voteInviteRepository.saveAndFlush(voteInviteDO);
            //send to center, center sync data to edge
            case EDGE -> DbSyncUtil.dbDataSyncToCenter(dbSyncRequest);
            //p2p,according to node id rule sync
            case AUTONOMY -> {
                voteInviteRepository.saveAndFlush(voteInviteDO);
                Set<VoteRequestDO.PartyVoteInfo> partyVoteInfos = voteRequestDO.getPartyVoteInfos();
                VoteRequestDO.PartyVoteInfo partyVoteInfo = VoteRequestDO.PartyVoteInfo.builder().action(voteInviteDO.getAction()).partyId(voteInviteDO.getUpk().getVotePartitionID()).reason(voteInviteDO.getReason()).build();
                partyVoteInfos.remove(partyVoteInfo);
                partyVoteInfos.add(partyVoteInfo);
                if (partyVoteInfos.stream().allMatch(e -> StringUtils.equals(e.getAction(), VoteStatusEnum.APPROVED.name()))) {
                    voteTypeHandlerMap.get(VoteTypeEnum.valueOf(voteType)).flushVoteStatus(voteId);
                }
                voteRequestDO.setGmtModified(LocalDateTime.now());
                voteRequestRepository.saveAndFlush(voteRequestDO);
            }
        }

        if (StringUtils.equals(action, VoteStatusEnum.APPROVED.name())) {
            externalLogService.adminLog(
                "投票通过",
                "vote.approve", 
                AdminLogParams.success(AdminLogParams.OperationType.UPDATE, AdminLogParams.Module.VOTE)
                    .addRequestParam("voteId", voteId)
                    .addRequestParam("voteType", voteType)
                    .addRequestParam("action", action)
                    .addRequestParam("reason", reason)
            );
        } else {
            externalLogService.adminLog(
                "投票拒绝",
                "vote.reject", 
                AdminLogParams.success(AdminLogParams.OperationType.UPDATE, AdminLogParams.Module.VOTE)
                    .addRequestParam("voteId", voteId)
                    .addRequestParam("voteType", voteType)
                    .addRequestParam("action", action)
                    .addRequestParam("reason", reason)
            );
        }
    }

    private void identityVerification(String ownerId) {
        if (envService.isAutonomy()) {
            if (!StringUtils.equals(UserContext.getUser().getOwnerId(), ownerId)) {
                throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MessageListVO list(Boolean isInitiator, String ownerId, String type, String keyWord, Boolean isProcessed, Pageable page) {
        identityVerification(ownerId);
        if (!isInitiator) {
            List<VoteInviteDO> voteInviteDOS = voteInviteCustomRepository.pageQuery(ownerId, isProcessed, type, keyWord, page);
            Long total = voteInviteCustomRepository.queryCount(ownerId, isProcessed, type, keyWord);
            List<MessageVO> messageVOS = PageUtils.convert(voteInviteDOS, this::convert2VO);
            return MessageListVO.newInstance(messageVOS, page.getPageNumber() + 1, page.getPageSize(), total);
        } else {
            List<VoteRequestDO> voteRequestDOS = voteRequestCustomRepository.pageQuery(ownerId, type, keyWord, isProcessed, page);
            Long total = voteRequestCustomRepository.queryCount(ownerId, type, keyWord);
            List<MessageVO> messageVOS = PageUtils.convert(voteRequestDOS, this::convert2VO);
            return MessageListVO.newInstance(messageVOS, page.getPageNumber() + 1, page.getPageSize(), total);
        }
    }

    @Override
    public MessageDetailVO detail(Boolean isInitiator, String ownerId, String voteID, String voteType) {
        identityVerification(ownerId);
        VoteTypeHandler voteTypeHandler = voteTypeHandlerMap.get(VoteTypeEnum.valueOf(voteType));
        return voteTypeHandler.getVoteMessageDetail(isInitiator, ownerId, voteID);
    }

    @Override
    public Long pendingCount(String ownerId) {
        identityVerification(ownerId);
        return voteInviteRepository.queryPendingCount(ownerId, VoteStatusEnum.REVIEWING.name());
    }

    @Override
    public MessageJobDetailVO getJobDetail(MessageJobDetailRequest request) {
        LOGGER.info("获取任务详情: jobId={}, projectType={}, ownerId={}", 
            request.getJobId(), request.getProjectType(), request.getOwnerId());
        
        // 参数验证
        validateJobDetailRequest(request);
        
        // 身份验证
        identityVerification(request.getOwnerId());
        
        String jobId = request.getJobId();
        String projectType = request.getProjectType().toUpperCase();
        
        try {
            if ("PSI".equals(projectType)) {
                return getPsiJobDetailById(jobId);
            } else if ("FI".equals(projectType)) {
                return getFiJobDetailById(jobId);
            } else {
                throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "不支持的项目类型: " + projectType);
            }
        } catch (SecretpadException e) {
            // 重新抛出业务异常
            throw e;
        } catch (Exception e) {
            LOGGER.error("获取任务详情失败: jobId={}, projectType={}", jobId, projectType, e);
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "获取任务详情失败: " + e.getMessage());
        }
    }

    /**
     * 验证任务详情请求参数
     */
    private void validateJobDetailRequest(MessageJobDetailRequest request) {
        if (StringUtils.isBlank(request.getJobId())) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "任务ID不能为空");
        }
        if (StringUtils.isBlank(request.getProjectType())) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "项目类型不能为空");
        }
        if (StringUtils.isBlank(request.getOwnerId())) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "所有者ID不能为空");
        }
    }

    /**
     * 通过任务ID直接获取PSI任务详情
     */
    private MessageJobDetailVO getPsiJobDetailById(String jobId) {
        // 1. 查询PSI任务基本信息
        Optional<PsiProjectJobDO> jobOpt = psiProjectJobRepository.findById(
            new PsiProjectJobDO.UPK(jobId, DatatableConstants.PSI_PROJECT_ID)
        );
        
        if (jobOpt.isEmpty() || jobOpt.get().getIsDeleted()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "PSI任务不存在: " + jobId);
        }
        
        PsiProjectJobDO psiJob = jobOpt.get();
        
        // 2. 查询PSI任务配置
        Optional<PsiJobConfigDO> configOpt = psiJobConfigRepository.findByJobId(jobId);
        if (configOpt.isEmpty() || configOpt.get().getIsDeleted()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "PSI任务配置不存在: " + jobId);
        }
        
        PsiJobConfigDO config = configOpt.get();
        
        // 3. 获取参与节点信息
        String initiatorNodeId = config.getInitiatorNodeId();
        String partnerNodeId = config.getPartnerNodeId();
        List<String> nodeIds = Arrays.asList(initiatorNodeId, partnerNodeId);
        List<NodeDO> nodes = nodeRepository.findAllById(nodeIds);
        
        // 4. 获取机构信息
        List<String> instIds = nodes.stream()
            .map(NodeDO::getInstId)
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
        List<InstDO> insts = instRepository.findByInstIdIn(instIds);
        Map<String, InstDO> instMap = insts.stream()
            .collect(Collectors.toMap(InstDO::getInstId, inst -> inst));
        
        // 5. 获取投票信息
        String voteId = null;
        Set<MessageJobDetailVO.PartyVoteInfoVO> partyVoteInfos = new HashSet<>();
        
        List<CommonProjectApprovalConfigDO> approvalConfigs = commonProjectApprovalConfigRepository.findByJobId(jobId);
        if (!approvalConfigs.isEmpty()) {
            voteId = approvalConfigs.get(0).getVoteId();
            
            Optional<VoteRequestDO> voteRequestOpt = voteRequestRepository.findById(voteId);
            if (voteRequestOpt.isPresent()) {
                Set<VoteRequestDO.PartyVoteInfo> partyVoteInfoSet = voteRequestOpt.get().getPartyVoteInfos();
                if (partyVoteInfoSet != null) {
                    partyVoteInfos = partyVoteInfoSet.stream()
                        .map(info -> {
                            InstDO inst = instMap.get(info.getPartyId());
                            String partyName = inst != null ? inst.getName() : info.getPartyId();
                            return MessageJobDetailVO.PartyVoteInfoVO.builder()
                                .partyId(info.getPartyId())
                                .partyName(partyName)
                                .action(info.getAction())
                                .reason(info.getReason())
                                .build();
                        })
                        .collect(Collectors.toSet());
                }
            }
        }
        
        // 6. 获取发起方信息
        String initiator = null;
        String initiatorName = null;
        for (NodeDO node : nodes) {
            if (node.getNodeId().equals(initiatorNodeId)) {
                initiator = node.getInstId();
                InstDO initiatorInst = instMap.get(initiator);
                if (initiatorInst != null) {
                    initiatorName = initiatorInst.getName();
                }
                break;
            }
        }
        
        // 7. 获取接收方列表
        List<String> receiverParties = Arrays.asList(config.getReceiverParties().split(","));
        
        // 8. 构建领域数据ID
        String domainDataId = "psi-" + config.getInitiatorNodeId() + "-" + jobId + "-result-output";
        
        // 9. 获取数据表名称
        List<String> datatableIds = Arrays.asList(config.getInitiatorDatatableId(), config.getPartnerDatatableId());
        Map<String, String> datatableNameMap = getDatatableNameMap(datatableIds);
        String initiatorDatatableName = getDatatableName(config.getInitiatorDatatableId(), datatableNameMap);
        String partnerDatatableName = getDatatableName(config.getPartnerDatatableId(), datatableNameMap);
        
        // 10. 构建并返回结果
        return MessageJobDetailVO.builder()
            .jobId(jobId)
            .jobName(psiJob.getName())
            .description(psiJob.getDescription())
            .status(psiJob.getStatus())
            .createTime(psiJob.getGmtCreate() != null ? DateTimes.toRfc3339(psiJob.getGmtCreate()) : null)
            .startTime(psiJob.getStartTime() != null ? DateTimes.toRfc3339(psiJob.getStartTime()) : null)
            .finishedTime(psiJob.getFinishedTime() != null ? DateTimes.toRfc3339(psiJob.getFinishedTime()) : null)
            .error(psiJob.getErrMsg())
            .voteId(voteId)
            .nodeDef(config.getNodeDef())
            .insts(buildInstVOs(insts))
            .nodes(buildNodeVOs(nodes))
            .receiverParties(receiverParties)
            .partyVoteInfos(partyVoteInfos)
            .initiator(initiator)
            .initiatorName(initiatorName)
            .initiatorDatatableName(initiatorDatatableName)
            .partnerDatatableName(partnerDatatableName)
            .domainDataId(domainDataId)
            .build();
    }

    /**
     * 通过任务ID直接获取FI任务详情
     */
    private MessageJobDetailVO getFiJobDetailById(String jobId) {
        // 1. 查询FI任务基本信息
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findById(
            new FiProjectJobDO.UPK(jobId, DatatableConstants.FI_PROJECT_ID)
        );
        
        if (jobOpt.isEmpty() || jobOpt.get().getIsDeleted()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "FI任务不存在: " + jobId);
        }
        
        FiProjectJobDO fiJob = jobOpt.get();
        
        // 2. 查询FI任务配置
        Optional<FiJobConfigDO> configOpt = fiJobConfigRepository.findByJobId(jobId);
        if (configOpt.isEmpty() || configOpt.get().getIsDeleted()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_CHECK_FAILED, "FI任务配置不存在: " + jobId);
        }
        
        FiJobConfigDO config = configOpt.get();
        
        // 3. 获取参与节点信息
        String initiatorNodeId = config.getInitiatorNodeId();
        String partnerNodeId = config.getPartnerNodeId();
        List<String> nodeIds = Arrays.asList(initiatorNodeId, partnerNodeId);
        List<NodeDO> nodes = nodeRepository.findAllById(nodeIds);
        
        // 4. 获取机构信息
        List<String> instIds = nodes.stream()
            .map(NodeDO::getInstId)
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
        List<InstDO> insts = instRepository.findByInstIdIn(instIds);
        Map<String, InstDO> instMap = insts.stream()
            .collect(Collectors.toMap(InstDO::getInstId, inst -> inst));
        
        // 5. 获取投票信息
        Set<MessageJobDetailVO.PartyVoteInfoVO> partyVoteInfos = new HashSet<>();
        List<CommonProjectApprovalConfigDO> approvalConfigs = commonProjectApprovalConfigRepository.findByJobId(jobId);
        if (!approvalConfigs.isEmpty()) {
            String voteId = approvalConfigs.get(0).getVoteId();
            Optional<VoteRequestDO> voteRequestOpt = voteRequestRepository.findById(voteId);
            if (voteRequestOpt.isPresent()) {
                Set<VoteRequestDO.PartyVoteInfo> partyVoteInfoSet = voteRequestOpt.get().getPartyVoteInfos();
                if (partyVoteInfoSet != null) {
                    partyVoteInfos = partyVoteInfoSet.stream()
                        .map(info -> {
                            InstDO inst = instMap.get(info.getPartyId());
                            String partyName = inst != null ? inst.getName() : info.getPartyId();
                            return MessageJobDetailVO.PartyVoteInfoVO.builder()
                                .partyId(info.getPartyId())
                                .partyName(partyName)
                                .action(info.getAction())
                                .reason(info.getReason())
                                .build();
                        })
                        .collect(Collectors.toSet());
                }
            }
        }
        
        // 6. 获取接收方列表
        List<String> receiverParties = new ArrayList<>();
        try {
            if (!StringUtils.isEmpty(config.getReceiverParties())) {
                receiverParties = objectMapper.readValue(config.getReceiverParties(), 
                    new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
            }
        } catch (Exception e) {
            LOGGER.warn("解析接收方列表失败: {}", e.getMessage());
        }
        
        // 7. 获取源项目名称
        String sourceProjectName = "";
        if (!StringUtils.isEmpty(config.getSourceProjectId())) {
            Optional<ProjectDO> projectOpt = projectRepository.findById(config.getSourceProjectId());
            if (projectOpt.isPresent()) {
                sourceProjectName = projectOpt.get().getName();
            }
        }
        
        // 8. 构建领域数据ID
        String domainDataId = DatatableConstants.FI_RESULT_TABLE_PREFIX + jobId + DatatableConstants.FI_RESULT_TABLE_SUFFIX;
        
        // 9. 获取数据表名称
        List<String> datatableIds = Arrays.asList(config.getInitiatorTableId(), config.getPartnerTableId());
        Map<String, String> datatableNameMap = getDatatableNameMap(datatableIds);
        String initiatorDatatableName = getDatatableName(config.getInitiatorTableId(), datatableNameMap);
        String partnerDatatableName = getDatatableName(config.getPartnerTableId(), datatableNameMap);
        
        // 10. 构建并返回结果
        return MessageJobDetailVO.builder()
            .jobId(jobId)
            .jobName(fiJob.getName())
            .description(fiJob.getDescription())
            .status(fiJob.getStatus())
            .createTime(fiJob.getGmtCreate() != null ? fiJob.getGmtCreate().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) : null)
            .startTime(fiJob.getStartTime() != null ? fiJob.getStartTime().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) : null)
            .finishedTime(fiJob.getFinishedTime() != null ? fiJob.getFinishedTime().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) : null)
            .error(fiJob.getErrMsg())
            .insts(buildInstVOs(insts))
            .nodes(buildNodeVOs(nodes))
            .receiverParties(receiverParties)
            .partyVoteInfos(partyVoteInfos)
            .initiator(initiatorNodeId)
            .partner(partnerNodeId)
            .initiatorDatatableName(initiatorDatatableName)
            .partnerDatatableName(partnerDatatableName)
            .domainDataId(domainDataId)
            .sourceProjectId(config.getSourceProjectId())
            .sourceProjectName(sourceProjectName)
            .modelId(config.getModelId())
            .initiatorTableId(config.getInitiatorTableId())
            .partnerTableId(config.getPartnerTableId())
            .resultColumns(config.getResultColumns())
            .initiatorKeyColumns(config.getInitiatorKeyColumns())
            .partnerKeyColumns(config.getPartnerKeyColumns())
            .partyConfig(config.getPartyConfig())
            .servingId(jobId)
            .projectId(config.getSourceProjectId())
            .build();
    }

    /**
     * 构建机构VO列表
     */
    private List<MessageJobDetailVO.InstVO> buildInstVOs(List<InstDO> insts) {
        if (CollectionUtils.isEmpty(insts)) {
            return null;
        }
        return insts.stream()
            .map(inst -> MessageJobDetailVO.InstVO.builder()
                .instId(inst.getInstId())
                .instName(inst.getName())
                .build())
            .collect(Collectors.toList());
    }

    /**
     * 构建节点VO列表
     */
    private List<MessageJobDetailVO.NodeVO> buildNodeVOs(List<NodeDO> nodes) {
        if (CollectionUtils.isEmpty(nodes)) {
            return null;
        }
        return nodes.stream()
            .map(node -> MessageJobDetailVO.NodeVO.builder()
                .nodeId(node.getNodeId())
                .nodeName(node.getName())
                .nodeType(node.getType())
                .datatables(null)
                .build())
            .collect(Collectors.toList());
    }

    private MessageVO convert2VO(VoteInviteDO inviteDO) {
        Optional<VoteRequestDO> voteRequestDOOptional = voteRequestRepository.findByVoteID(inviteDO.getUpk().getVoteID());
        if (voteRequestDOOptional.isEmpty()) {
            LOGGER.error("Cannot find vote request  by voteID {}", inviteDO.getUpk().getVoteID());
            return null;
        }
        String initiator = voteRequestDOOptional.get().getInitiator();
        String initiatorNodeName;
        if (envService.getPlatformType().equals(PlatformTypeEnum.AUTONOMY)) {
            initiatorNodeName = instRepository.findByInstId(initiator).getName();
        } else {
            initiatorNodeName = nodeRepository.findByNodeId(initiator).getName();
        }
        
        AbstractVoteTypeMessage voteTypeMessage = voteTypeHandlerMap.get(VoteTypeEnum.valueOf(inviteDO.getType())).getMessageListNecessaryInfo(inviteDO.getUpk().getVoteID());
        
        // 检查任务是否存在（仅对COMMON_JOB_CREATE类型）
        Boolean isJobExists = null;
        if ("COMMON_JOB_CREATE".equals(inviteDO.getType()) && voteTypeMessage instanceof CommonJobListMessage) {
            CommonJobListMessage commonJobMessage = (CommonJobListMessage) voteTypeMessage;
            isJobExists = checkJobExists(commonJobMessage.getProjectId(), commonJobMessage.getJobId());
        }
        
        return MessageVO.builder()
                .createTime(DateTimes.toRfc3339(inviteDO.getGmtCreate()))
                .voteID(inviteDO.getUpk().getVoteID())
                .type(inviteDO.getType())
                .messageName(inviteDO.getDesc())
                .status(inviteDO.getAction())
                .initiatingTypeMessage(ReceiverMessage.builder().participantID(inviteDO.getUpk().getVotePartitionID()).reason(inviteDO.getReason()).initiatorNodeID(initiator).initiatorNodeName(initiatorNodeName).build())
                .voteTypeMessage(voteTypeMessage)
                .isJobExists(isJobExists)
                .build();
    }

    private MessageVO convert2VO(VoteRequestDO requestDO) {
        String voteID = requestDO.getVoteID();
        List<? extends PartyVoteStatus> partyVoteStatuses = voteTypeHandlerMap.get(VoteTypeEnum.valueOf(requestDO.getType())).getPartyStatusByVoteID(voteID);
        InitiatorMessage initiatorMessage = InitiatorMessage.builder()
                .partyVoteStatuses(partyVoteStatuses)
                .build();
                
        AbstractVoteTypeMessage voteTypeMessage = voteTypeHandlerMap.get(VoteTypeEnum.valueOf(requestDO.getType())).getMessageListNecessaryInfo(requestDO.getVoteID());
        
        // 检查任务是否存在（仅对COMMON_JOB_CREATE类型）
        Boolean isJobExists = null;
        if ("COMMON_JOB_CREATE".equals(requestDO.getType()) && voteTypeMessage instanceof CommonJobListMessage) {
            CommonJobListMessage commonJobMessage = (CommonJobListMessage) voteTypeMessage;
            isJobExists = checkJobExists(commonJobMessage.getProjectId(), commonJobMessage.getJobId());
        }
        
        return MessageVO.builder()
                .createTime(DateTimes.toRfc3339(requestDO.getGmtCreate()))
                .voteID(voteID)
                .type(requestDO.getType())
                .messageName(requestDO.getDesc())
                .status(VoteStatusEnum.parse(requestDO.getStatus()))
                .initiatingTypeMessage(initiatorMessage)
                .voteTypeMessage(voteTypeMessage)
                .isJobExists(isJobExists)
                .build();
    }

    /**
     * 检查任务是否存在
     * 
     * @param projectId 项目ID（PSI或FI）
     * @param jobId 任务ID
     * @return true: 任务存在, false: 任务已被删除或不存在
     */
    private Boolean checkJobExists(String projectId, String jobId) {
        if (StringUtils.isEmpty(projectId) || StringUtils.isEmpty(jobId)) {
            return false;
        }
        
        try {
            if ("PSI".equals(projectId)) {
                // 检查PSI任务是否存在
                Optional<PsiProjectJobDO> psiJobOpt = psiProjectJobRepository.findById(
                    new PsiProjectJobDO.UPK(jobId, DatatableConstants.PSI_PROJECT_ID)
                );
                return psiJobOpt.isPresent() && !psiJobOpt.get().getIsDeleted();
            } else if ("FI".equals(projectId)) {
                // 检查FI任务是否存在  
                Optional<FiProjectJobDO> fiJobOpt = fiProjectJobRepository.findById(
                    new FiProjectJobDO.UPK(jobId, DatatableConstants.FI_PROJECT_ID)
                );
                return fiJobOpt.isPresent() && !fiJobOpt.get().getIsDeleted();
            } else {
                LOGGER.warn("不支持的项目类型: {}", projectId);
                return false;
            }
        } catch (Exception e) {
            LOGGER.error("检查任务是否存在时发生异常: projectId={}, jobId={}", projectId, jobId, e);
            return false;
        }
    }

    private void checkVoteRoute(VoteInviteDO voteInviteDO) {
        if (envService.isAutonomy()) {
            String initiator = voteInviteDO.getInitiator();
            List<NodeDO> byInstId = nodeRepository.findByInstId(initiator);
            if (CollectionUtils.isEmpty(byInstId)) {
                throw SecretpadException.of(VoteErrorCode.VOTE_INITIATOR_INST_NOT_FOUND, "initiator inst not found");
            }
            String dstMasterNodeId = byInstId.get(0).getMasterNodeId();
            String myMasterNodeId = envService.getPlatformNodeId();
            if (!nodeRouteManager.checkNodeRouteReady(myMasterNodeId, dstMasterNodeId, myMasterNodeId)) {
                throw SecretpadException.of(VoteErrorCode.VOTE_MASTER_ROUTE_NOT_READY, myMasterNodeId + "->" + dstMasterNodeId);
            }
        }
    }

    /**
     * 获取数据表名称映射
     * 参考FiProjectJobServiceImpl中的getDatatableNameMap方法实现
     * 
     * @param datatableIds 数据表ID列表
     * @return 数据表ID到名称的映射 (格式: nodeId:datatableId -> name)
     */
    private Map<String, String> getDatatableNameMap(List<String> datatableIds) {
        if (CollectionUtils.isEmpty(datatableIds)) {
            return new HashMap<>();
        }
        
        // 构建需要查询的NodeDatatableId列表，过滤空值
        Set<DatatableDTO.NodeDatatableId> nodeDatatableIdsToFetch = datatableIds.stream()
            .filter(StringUtils::isNotEmpty)
            .map(datatableId -> DatatableDTO.NodeDatatableId.from(localNodeId, datatableId))
            .collect(Collectors.toSet());
        
        return nodeDatatableIdsToFetch.isEmpty() 
            ? new HashMap<>() 
            : abstractDatatableManager.getDatatableNameMap(
                new ArrayList<>(nodeDatatableIdsToFetch),
                (currentNodeId, extra) -> currentNodeId
            );
    }

    /**
     * 根据数据表ID获取数据表名称
     * 
     * @param datatableId 数据表ID
     * @param datatableNameMap 数据表名称映射
     * @return 数据表名称，如果找不到则返回ID作为备选
     */
    private String getDatatableName(String datatableId, Map<String, String> datatableNameMap) {
        if (StringUtils.isEmpty(datatableId)) {
            return "";
        }
        
        String key = localNodeId + ":" + datatableId;
        String name = datatableNameMap.get(key);
        
        if (StringUtils.isEmpty(name)) {
            LOGGER.debug("未找到数据表名称，使用ID作为备选: datatableId={}", datatableId);
            return datatableId; // 如果找不到名称，返回ID作为备选
        }
        
        return name;
    }

}
