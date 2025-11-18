package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.common.util.DateTimes;
import org.secretflow.secretpad.persistence.entity.CommonProjectApprovalConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.InstDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.ProjectDO;
import org.secretflow.secretpad.persistence.entity.ProjectModelPackDO;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.VoteRequestDO;
import org.secretflow.secretpad.persistence.entity.ProjectModelServingDO;
import org.secretflow.secretpad.persistence.repository.CommonProjectApprovalConfigRepository;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.InstRepository;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.ProjectModelPackRepository;
import org.secretflow.secretpad.persistence.repository.ProjectRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.VoteRequestRepository;
import org.secretflow.secretpad.persistence.repository.ProjectModelServiceRepository;
import org.secretflow.secretpad.service.PrivacyComputingService;
import org.secretflow.secretpad.service.constant.PrivacyComputingConstants;
import org.secretflow.secretpad.service.helper.NodeInstHelper;
import org.secretflow.secretpad.service.helper.PartiesInfoBuilder;
import org.secretflow.secretpad.service.model.privacy.PrivacyComputingTaskDetailRequest;
import org.secretflow.secretpad.service.model.privacy.PrivacyComputingTaskDetailVO;
import org.secretflow.secretpad.service.model.privacy.PrivacyComputingTaskListRequest;
import org.secretflow.secretpad.service.model.privacy.PrivacyComputingTaskListVO;
import org.secretflow.secretpad.service.model.privacy.info.*;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.manager.integration.datatable.AbstractDatatableManager;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.common.util.DateTimes;


import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;

import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

import static org.secretflow.secretpad.service.constant.PrivacyComputingConstants.*;

/**
 * Privacy computing service implementation
 * Provides unified task management for PSI and FI jobs
 *
 * @author yangfangfan
 * @date 2025/01/15
 */@Slf4j
@Service
public class PrivacyComputingServiceImpl implements PrivacyComputingService {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    
    /**
     * 任务详情构建器，用于优雅地构建任务详情Map
     */
    private static class TaskDetailBuilder {
        private final Map<String, Object> taskDetail = new HashMap<>();
        
        public TaskDetailBuilder jobId(String jobId) {
            taskDetail.put(JOB_ID_FIELD, jobId);
            return this;
        }
        
        public TaskDetailBuilder jobName(String jobName) {
            taskDetail.put(JOB_NAME_FIELD, jobName);
            return this;
        }
        
        public TaskDetailBuilder description(String description) {
            taskDetail.put(DESCRIPTION_FIELD, description);
            return this;
        }
        
        public TaskDetailBuilder status(String status) {
            taskDetail.put(STATUS_FIELD, status);
            return this;
        }
        
        public TaskDetailBuilder createTime(java.time.LocalDateTime createTime) {
            taskDetail.put(CREATE_TIME_FIELD, createTime != null ? createTime.format(DATE_TIME_FORMATTER) : null);
            return this;
        }
        
        public TaskDetailBuilder startTime(java.time.LocalDateTime startTime) {
            taskDetail.put(START_TIME_FIELD, startTime != null ? startTime.format(DATE_TIME_FORMATTER) : null);
            return this;
        }
        
        public TaskDetailBuilder finishedTime(java.time.LocalDateTime finishedTime) {
            taskDetail.put(FINISHED_TIME_FIELD, finishedTime != null ? finishedTime.format(DATE_TIME_FORMATTER) : null);
            return this;
        }
        
        public TaskDetailBuilder error(String error) {
            taskDetail.put(ERROR_FIELD, error);
            return this;
        }
        
        public TaskDetailBuilder nodeDef(String nodeDef) {
            taskDetail.put(NODE_DEF_FIELD, nodeDef);
            return this;
        }
        
        public TaskDetailBuilder nodes(List<Map<String, Object>> nodes) {
            taskDetail.put(NODES_FIELD, nodes);
            return this;
        }
        
        public TaskDetailBuilder insts(List<Map<String, Object>> insts) {
            taskDetail.put(INSTS_FIELD, insts);
            return this;
        }
        
        public TaskDetailBuilder receiverParties(List<String> receiverParties) {
            taskDetail.put(RECEIVER_PARTIES_FIELD, receiverParties);
            return this;
        }
        
        public TaskDetailBuilder partyVoteInfos(Set<Map<String, Object>> partyVoteInfos) {
            taskDetail.put(PARTY_VOTE_INFOS_FIELD, partyVoteInfos);
            return this;
        }
        
        public TaskDetailBuilder domainDataId(String domainDataId) {
            taskDetail.put(DOMAIN_DATA_ID_FIELD, domainDataId);
            return this;
        }
        
        public TaskDetailBuilder voteId(String voteId) {
            taskDetail.put(VOTE_ID_FIELD, voteId);
            return this;
        }
        
        public TaskDetailBuilder sourceProjectId(String sourceProjectId) {
            taskDetail.put(SOURCE_PROJECT_ID_FIELD, sourceProjectId);
            return this;
        }
        
        public TaskDetailBuilder sourceProjectName(String sourceProjectName) {
            taskDetail.put(SOURCE_PROJECT_NAME_FIELD, sourceProjectName);
            return this;
        }
        
        public TaskDetailBuilder modelId(String modelId) {
            taskDetail.put(MODEL_ID_FIELD, modelId);
            return this;
        }
        
        public TaskDetailBuilder resultColumns(String resultColumns) {
            taskDetail.put(RESULT_COLUMNS_FIELD, resultColumns);
            return this;
        }
        
        public TaskDetailBuilder partyConfig(String partyConfig) {
            taskDetail.put(PARTY_CONFIG_FIELD, partyConfig);
            return this;
        }
        
        public TaskDetailBuilder modelName(String modelName) {
            taskDetail.put(MODEL_NAME_FIELD, modelName);
            return this;
        }
        
        public TaskDetailBuilder modelStats(int modelStats) {
            taskDetail.put(MODEL_STATS_FIELD, modelStats);
            return this;
        }
        
        public TaskDetailBuilder servingId(String servingId) {
            taskDetail.put(SERVING_ID_FIELD, servingId);
            return this;
        }
        
        public TaskDetailBuilder servingInputConfig(String servingInputConfig) {
            taskDetail.put(SERVING_INPUT_CONFIG_FIELD, servingInputConfig);
            return this;
        }
        
        public TaskDetailBuilder projectId(String projectId) {
            taskDetail.put(PROJECT_ID_FIELD, projectId);
            return this;
        }
        
        public TaskDetailBuilder partyEndpoints(List<?> partyEndpoints) {
            taskDetail.put(PARTY_ENDPOINTS_FIELD, partyEndpoints);
            return this;
        }
        
        public TaskDetailBuilder datatables(Map<String, String> datatables) {
            taskDetail.put(DATATABLES_FIELD, datatables);
            return this;
        }
        
        public TaskDetailBuilder modelInfo(Map<String, String> modelInfo) {
            taskDetail.put(MODEL_INFO_FIELD, modelInfo);
            return this;
        }
        
        public TaskDetailBuilder servingInfo(Map<String, String> servingInfo) {
            taskDetail.put(SERVING_INFO_FIELD, servingInfo);
            return this;
        }
        
        public TaskDetailBuilder parties(List<Map<String, Object>> parties) {
            taskDetail.put(PARTIES_FIELD, parties);
            return this;
        }

        public TaskDetailBuilder initiatorName(String initiatorName) {
            taskDetail.put(INITIATOR_NAME_FIELD, initiatorName);
            return this;
        }
        
        public Map<String, Object> build() {
            return taskDetail;
        }
    }
    
    @Autowired
    private PsiProjectJobRepository psiProjectJobRepository;
    
    @Autowired
    private FiProjectJobRepository fiProjectJobRepository;
    
    @Autowired
    private NodeRepository nodeRepository;
    
    @Autowired
    private InstRepository instRepository;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    @Autowired
    private PsiJobService psiJobService;
    
    @Autowired
    private FiProjectJobService fiProjectJobService;
    
    @Autowired
    private AbstractDatatableManager datatableManager;
    
    @Autowired
    private CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository;
    
    @Autowired
    private VoteRequestRepository voteRequestRepository;
    
    @Autowired
    private ProjectRepository projectRepository;
    
    @Autowired
    private ProjectModelPackRepository projectModelPackRepository;
    
    @Autowired
    private ProjectModelServiceRepository projectModelServiceRepository;
    
    @Autowired
    private NodeInstHelper nodeInstHelper;
    
    @Autowired
    private PartiesInfoBuilder partiesInfoBuilder;
    
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    /**
     * List privacy computing tasks with filtering and pagination
     *
     * @param request task list request containing filters and pagination parameters
     * @return task list with pagination information
     */
    @Override
    public PrivacyComputingTaskListVO listTasks(PrivacyComputingTaskListRequest request) {
        UserContextDTO user = UserContext.getUser();
        String projectId = request.getProjectId();
        
        List<PrivacyComputingTaskListVO.TaskItemVO> allTasks = new ArrayList<>();
        
        // 根据projectId获取PSI任务
        if (StringUtils.isBlank(request.getTaskType()) || PSI_TASK_TYPE.equals(request.getTaskType())) {
            List<PsiProjectJobDO> psiJobs = psiProjectJobRepository.findByProjectId(projectId);
            // 过滤未删除的任务
            psiJobs = psiJobs.stream()
                    .filter(job -> !job.getIsDeleted())
                    .collect(Collectors.toList());
            allTasks.addAll(convertPsiJobsToTaskItems(psiJobs, user));
        }
        
        // 根据projectId获取FI任务
        if (StringUtils.isBlank(request.getTaskType()) || FI_TASK_TYPE.equals(request.getTaskType())) {
            List<FiProjectJobDO> fiJobs = fiProjectJobRepository.findByProjectId(projectId);
            // 过滤未删除的任务
            fiJobs = fiJobs.stream()
                    .filter(job -> !job.getIsDeleted())
                    .collect(Collectors.toList());
            allTasks.addAll(convertFiJobsToTaskItems(fiJobs, user));
        }
        
        // 过滤和排序
        List<PrivacyComputingTaskListVO.TaskItemVO> filteredTasks = allTasks.stream()
                .filter(task -> {
                    // 按任务名称过滤
                    if (StringUtils.isNotBlank(request.getTaskName())) {
                        return task.getTaskName() != null && 
                               task.getTaskName().toLowerCase().contains(request.getTaskName().toLowerCase());
                    }
                    return true;
                })
                .filter(task -> {
                    // 按状态过滤
                    if (StringUtils.isNotBlank(request.getStatus())) {
                        return request.getStatus().equals(task.getStatus());
                    }
                    return true;
                })
                // 按创建时间倒序排序（最新的在前）
                .sorted(Comparator.comparing(PrivacyComputingTaskListVO.TaskItemVO::getCreateTime).reversed())
                .collect(Collectors.toList());
        
        // 分页处理
        int page = request.getPage();
        int pageSize = request.getPageSize();
        int startIndex = (page - 1) * pageSize;
        int endIndex = Math.min(startIndex + pageSize, filteredTasks.size());
        
        List<PrivacyComputingTaskListVO.TaskItemVO> pagedTasks = startIndex < filteredTasks.size() 
            ? filteredTasks.subList(startIndex, endIndex) 
            : Collections.emptyList();
        
        return PrivacyComputingTaskListVO.builder()
                .tasks(pagedTasks)
                .total(filteredTasks.size())
                .build();
    }
    
    /**
     * Get privacy computing task detail by job ID and task type
     *
     * @param request task detail request containing job ID and task type
     * @return task detail information based on task type (PSI or FI)
     */
    @Override
    public PrivacyComputingTaskDetailVO getTaskDetail(PrivacyComputingTaskDetailRequest request) {
        String jobId = request.getJobId();
        String taskType = request.getTaskType();
        Object taskDetail = null;
        
        try {
            if (PSI_TASK_TYPE.equals(taskType)) {
                taskDetail = getPsiTaskDetail(jobId);
            } else if (FI_TASK_TYPE.equals(taskType)) {
                taskDetail = getFiTaskDetail(jobId);
            }
        } catch (Exception e) {
            log.warn("Failed to get task detail for jobId: {}, taskType: {}, error: {}", 
                    jobId, taskType, e.getMessage());
            // Return null taskDetail if job not found or error occurs
        }
        
        return PrivacyComputingTaskDetailVO.builder()
                .jobId(jobId)
                .taskType(taskType)
                .taskDetail(taskDetail)
                .build();
    }
    
    /**
     * Convert PSI jobs to unified task items
     *
     * @param psiJobs list of PSI project job entities
     * @param user current user context for permission filtering
     * @return list of unified task item view objects
     */
    private List<PrivacyComputingTaskListVO.TaskItemVO> convertPsiJobsToTaskItems(
            List<PsiProjectJobDO> psiJobs, UserContextDTO user) {
        return psiJobs.stream()
                .filter(job -> filterByUserPermission(job.getNodeIds(), user))
                .map(job -> {
                    String ownerName = getOwnerName(job.getOwnerId());
                    return PrivacyComputingTaskListVO.TaskItemVO.builder()
                            .jobId(job.getUpk().getJobId())
                            .taskName(job.getName())
                            .taskType(PSI_TASK_TYPE)
                            .ownerId(job.getOwnerId())
                            .ownerName(ownerName)
                            .status(job.getStatus())
                            .createTime(DateTimes.toRfc3339(job.getGmtCreate()))
                            .description(job.getDescription())
                            .build();
                })
                .collect(Collectors.toList());
    }
    
    /**
     * Convert FI jobs to unified task items
     *
     * @param fiJobs list of FI project job entities
     * @param user current user context for permission filtering
     * @return list of unified task item view objects
     */
    private List<PrivacyComputingTaskListVO.TaskItemVO> convertFiJobsToTaskItems(
            List<FiProjectJobDO> fiJobs, UserContextDTO user) {
        return fiJobs.stream()
                .filter(job -> filterByUserPermission(job.getNodeIdsFromParties(), user))
                .map(job -> {
                    String ownerName = getOwnerName(job.getOwnerId());
                    return PrivacyComputingTaskListVO.TaskItemVO.builder()
                            .jobId(job.getUpk().getJobId())
                            .taskName(job.getName())
                            .taskType(FI_TASK_TYPE)
                            .ownerId(job.getOwnerId())
                            .ownerName(ownerName)
                            .status(job.getStatus())
                            .createTime(DateTimes.toRfc3339(job.getGmtCreate()))
                            .description(job.getDescription())
                            .build();
                })
                .collect(Collectors.toList());
    }
    
    /**
     * Filter tasks based on user permissions
     *
     * @param nodeIds list of node IDs associated with the task
     * @param user current user context for permission checking
     * @return true if user has permission to view the task, false otherwise
     */
    private boolean filterByUserPermission(List<String> nodeIds, UserContextDTO user) {
        if (nodeIds == null || nodeIds.isEmpty()) {
            return false;
        }
        
        if (UserOwnerTypeEnum.EDGE.equals(user.getOwnerType())) {
            return nodeIds.contains(user.getOwnerId());
        }
        
        return true;
    }
    
    /**
     * Get owner name by owner ID (node or institution)
     *
     * @param ownerId owner identifier (node ID or institution ID)
     * @return owner display name, returns owner ID if name not found
     */
    private String getOwnerName(String ownerId) {
        if (StringUtils.isBlank(ownerId)) {
            return "";
        }
        
        NodeDO node = nodeRepository.findByNodeId(ownerId);
        if (node != null) {
            return node.getName();
        }
        
        InstDO inst = instRepository.findByInstId(ownerId);
        if (inst != null) {
            return inst.getName();
        }
        
        return ownerId;
    }
    
    /**
     * Get PSI task detail by job ID
     *
     * @param jobId PSI job identifier
     * @return PSI task detail or null if not found
     */
    private Object getPsiTaskDetail(String jobId) {
        if (StringUtils.isBlank(jobId)) {
            log.error("PSI任务ID不能为空");
            throw new IllegalArgumentException("任务ID不能为空");
        }
        
        Optional<PsiProjectJobDO> jobOpt = psiProjectJobRepository.findByJobId(jobId);
        if (jobOpt.isEmpty() || jobOpt.get().getIsDeleted()) {
            log.warn("PSI任务不存在或已删除: jobId={}", jobId);
            return null;
        }
        
        PsiProjectJobDO psiJob = jobOpt.get();
        
        // 获取节点和机构信息
        PsiNodeInstInfo nodeInstInfo = buildPsiNodeInstInfo(psiJob);
        
        // 获取数据表信息
        PsiDatatableInfo datatableInfo = buildPsiDatatableInfo(psiJob);
        
        // 获取投票信息
        PsiVoteInfo voteInfo = buildPsiVoteInfo(jobId);
        
        // 构建任务详情
        return buildPsiTaskDetailMap(psiJob, jobId, nodeInstInfo, datatableInfo, voteInfo);
    }
    
    
    /**
     * Build PSI node and institution information from PSI job
     * 
     * @param psiJob PSI project job data object
     * @return PSI node and institution information
     */
    private PsiNodeInstInfo buildPsiNodeInstInfo(PsiProjectJobDO psiJob) {
        String initiatorNodeId = psiJob.getInitiatorNodeId();
        String partnerNodeId = psiJob.getPartnerNodeId();
        List<String> nodeIds = Arrays.asList(initiatorNodeId, partnerNodeId);
        String jobId = psiJob.getUpk().getJobId();
        
        // Build common node and institution information
        CommonNodeInstInfo commonInfo = nodeInstHelper.buildCommonNodeInstInfo(nodeIds, initiatorNodeId);
        
        // Build PSI-specific node VOs with additional fields
        List<Map<String, Object>> nodeVOs = new ArrayList<>();
        for (Map<String, Object> nodeVO : commonInfo.getNodeVOs()) {
            Map<String, Object> psiNodeVO = new HashMap<>(nodeVO);
            psiNodeVO.put("nodeType", null);
            psiNodeVO.put("datatables", null);
            nodeVOs.add(psiNodeVO);
        }
        
        // Parse receiver party IDs from job entity and convert to node names
        List<String> receiverPartyIds = psiJob.getReceiverPartyIds();
        List<String> receiverParties = new ArrayList<>();
        
        if (!receiverPartyIds.isEmpty()) {
            try {
                Map<String, NodeDO> receiverNodeMap = nodeInstHelper.queryNodeMap(receiverPartyIds);
                if (!receiverNodeMap.isEmpty()) {
                    receiverParties = nodeInstHelper.convertNodeIdsToNames(receiverPartyIds, receiverNodeMap);
                } else {
                    log.warn("未找到PSI任务接收方节点信息: jobId={}, nodeIds={}", jobId, receiverPartyIds);
                    receiverParties = receiverPartyIds; // Fallback to node IDs
                }
            } catch (Exception e) {
                log.error("查询PSI任务接收方节点名称失败: jobId={}, nodeIds={}, error={}", 
                    jobId, receiverPartyIds, e.getMessage(), e);
                receiverParties = receiverPartyIds; // Fallback to node IDs
            }
        }
        
        // Get initiator institution ID
        String initiator = EMPTY_STRING;
        Map<String, NodeDO> nodeMap = nodeInstHelper.queryNodeMap(nodeIds);
        NodeDO initiatorNode = nodeMap.get(initiatorNodeId);
        if (initiatorNode != null) {
            initiator = initiatorNode.getInstId();
        }
        
        // Resolve initiator name
        String initiatorName = nodeInstHelper.resolveInitiatorName(jobId, nodeMap);
        
        return PsiNodeInstInfo.builder()
            .nodeVOs(nodeVOs)
            .instVOs(commonInfo.getInstVOs())
            .initiator(initiator)
            .initiatorName(initiatorName)
            .receiverParties(receiverParties)
            .build();
    }
    
    /**
     * Build PSI datatable information
     */
    private PsiDatatableInfo buildPsiDatatableInfo(PsiProjectJobDO psiJob) {
        String initiatorNodeId = psiJob.getInitiatorNodeId();
        String partnerNodeId = psiJob.getPartnerNodeId();
        
        // Build parties info using helper
        PartiesInfo partiesInfo = partiesInfoBuilder.buildPartiesInfo(
            psiJob.getParties(), psiJob.getUpk().getJobId(), PSI_TASK_TYPE);
        
        // Extract datatable names for initiator and partner
        String initiatorDtName = EMPTY_STRING;
        String partnerDtName = EMPTY_STRING;
        
        for (Map<String, Object> party : partiesInfo.getParties()) {
            String nodeId = (String) party.get(NODE_ID_FIELD);
            String datatableName = (String) party.get(DATATABLE_NAME_FIELD);
            
            if (nodeId.equals(initiatorNodeId)) {
                initiatorDtName = datatableName;
            } else if (nodeId.equals(partnerNodeId)) {
                partnerDtName = datatableName;
            }
        }
        
        return PsiDatatableInfo.builder()
            .initiatorDtName(initiatorDtName)
            .partnerDtName(partnerDtName)
            .parties(partiesInfo.getParties())
            .build();
    }
    
    /**
     * Build PSI vote information
     */
    private PsiVoteInfo buildPsiVoteInfo(String jobId) {
        Set<Map<String, Object>> partyVoteInfos = new HashSet<>();
        String voteId = null;
        
        try {
            List<CommonProjectApprovalConfigDO> approvalConfigs = 
                commonProjectApprovalConfigRepository.findByJobId(jobId);
            
            if (!approvalConfigs.isEmpty()) {
                CommonProjectApprovalConfigDO config = approvalConfigs.get(0);
                voteId = config.getVoteId();
                
                if (StringUtils.isNotBlank(voteId)) {
                    Optional<VoteRequestDO> voteRequestOpt = voteRequestRepository.findById(voteId);
                    if (voteRequestOpt.isPresent()) {
                        VoteRequestDO voteRequest = voteRequestOpt.get();
                        Map<String, Object> voteInfo = new HashMap<>();
                        voteInfo.put("action", voteRequest.getType());
                        voteInfo.put("partyId", voteRequest.getInitiator());
                        voteInfo.put("reason", voteRequest.getDesc());
                        voteInfo.put("initiator", voteRequest.getInitiator());
                        partyVoteInfos.add(voteInfo);
                    }
                }
            }
        } catch (Exception e) {
            log.error("获取PSI任务投票信息失败: jobId={}, error={}", jobId, e.getMessage(), e);
        }
        
        return PsiVoteInfo.builder()
            .partyVoteInfos(partyVoteInfos)
            .voteId(voteId)
            .build();
    }
    
    /**
     * 构建PSI任务详情Map
     */
    private Map<String, Object> buildPsiTaskDetailMap(PsiProjectJobDO psiJob, String jobId, 
            PsiNodeInstInfo nodeInstInfo, PsiDatatableInfo datatableInfo, PsiVoteInfo voteInfo) {
        String domainDataID = PSI_DOMAIN_DATA_PREFIX + psiJob.getInitiatorNodeId() + "-" + jobId + RESULT_OUTPUT_SUFFIX;
        
        return new TaskDetailBuilder()
                .jobId(jobId)
                .jobName(psiJob.getName())
                .description(psiJob.getDescription())
                .status(psiJob.getStatus())
                .createTime(psiJob.getGmtCreate())
                .startTime(psiJob.getStartTime())
                .finishedTime(psiJob.getFinishedTime())
                .nodeDef(psiJob.getNodeDef())
                .nodes(nodeInstInfo.getNodeVOs())
                .insts(nodeInstInfo.getInstVOs())
                .receiverParties(nodeInstInfo.getReceiverParties())
                .partyVoteInfos(voteInfo.getPartyVoteInfos())
                .error(psiJob.getErrMsg())
                .domainDataId(domainDataID)
                .voteId(voteInfo.getVoteId())
                .parties(datatableInfo.getParties())
                .initiatorName(nodeInstInfo.getInitiatorName())
                .build();
    }
    
    /**
     * Get FI task detail by job ID
     *
     * @param jobId FI job identifier
     * @return FI task detail or null if not found
     */
    private Object getFiTaskDetail(String jobId) {
        if (StringUtils.isBlank(jobId)) {
            log.error("FI任务ID不能为空");
            throw new IllegalArgumentException("任务ID不能为空");
        }
        
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (jobOpt.isEmpty() || jobOpt.get().getIsDeleted()) {
            log.warn("FI任务不存在或已删除: jobId={}", jobId);
            return null;
        }
        
        FiProjectJobDO fiJob = jobOpt.get();
        
        // 获取节点和机构信息
        FiNodeInstInfo nodeInstInfo = buildFiNodeInstInfo(fiJob);
        
        // 获取数据表信息
        FiDatatableInfo datatableInfo = buildFiDatatableInfo(fiJob);
        
        // 获取模型和服务信息
        FiModelServingInfo modelServingInfo = buildFiModelServingInfo(fiJob, jobId);
        
        // 获取接收方信息
        List<String> receiverParties = buildFiReceiverParties(fiJob);
        
        // 构建任务详情
        return buildFiTaskDetailMap(fiJob, jobId, nodeInstInfo, datatableInfo, modelServingInfo, receiverParties);
    }
    
    
    /**
     * Build FI node and institution information
     */
    private FiNodeInstInfo buildFiNodeInstInfo(FiProjectJobDO fiJob) {
        String initiatorNodeId = fiJob.getInitiatorNodeIdFromParties();
        String partnerNodeId = fiJob.getPartnerNodeIdFromParties();
        List<String> nodeIds = Arrays.asList(initiatorNodeId, partnerNodeId);
        String jobId = fiJob.getUpk().getJobId();
        
        // Build common node and institution information
        CommonNodeInstInfo commonInfo = nodeInstHelper.buildCommonNodeInstInfo(nodeIds, initiatorNodeId);
        
        // Resolve initiator name using node map
        Map<String, NodeDO> nodeMap = nodeInstHelper.queryNodeMap(nodeIds);
        String initiatorName = nodeInstHelper.resolveInitiatorName(jobId, nodeMap);
        
        return FiNodeInstInfo.builder()
            .nodeVOs(commonInfo.getNodeVOs())
            .instVOs(commonInfo.getInstVOs())
            .initiatorNodeId(initiatorNodeId)
            .partnerNodeId(partnerNodeId)
            .initiatorName(initiatorName)
            .build();
    }
    
    /**
     * Build FI datatable information
     */
    private FiDatatableInfo buildFiDatatableInfo(FiProjectJobDO fiJob) {
        String initiatorTableId = fiJob.getInitiatorTableIdFromParties();
        String partnerTableId = fiJob.getPartnerTableIdFromParties();
        String initiatorKeyColumns = String.join(",", fiJob.getInitiatorNodeIdFromParties());
        String partnerKeyColumns = String.join(",", fiJob.getPartnerKeyColumnsFromParties());
        
        // Build parties info using helper
        PartiesInfo partiesInfo = partiesInfoBuilder.buildPartiesInfo(
            fiJob.getParties(), fiJob.getUpk().getJobId(), FI_TASK_TYPE);
        
        // Extract datatable names by order (for backward compatibility)
        String initiatorDtName = EMPTY_STRING;
        String partnerDtName = EMPTY_STRING;
        
        for (Map<String, Object> party : partiesInfo.getParties()) {
            String datatableName = (String) party.get(DATATABLE_NAME_FIELD);
            if (initiatorDtName.equals(EMPTY_STRING)) {
                initiatorDtName = datatableName;
            } else if (partnerDtName.equals(EMPTY_STRING)) {
                partnerDtName = datatableName;
            }
        }
        
        return FiDatatableInfo.builder()
            .datatableNameMap(partiesInfo.getDatatableNameMap())
            .initiatorTableId(initiatorTableId)
            .partnerTableId(partnerTableId)
            .initiatorKeyColumns(initiatorKeyColumns)
            .partnerKeyColumns(partnerKeyColumns)
            .parties(partiesInfo.getParties())
            .initiatorDtName(initiatorDtName)
            .partnerDtName(partnerDtName)
            .build();
    }
    
    /**
     * Build FI model serving information
     */
    private FiModelServingInfo buildFiModelServingInfo(FiProjectJobDO fiJob, String jobId) {
        // Build model info map
        Map<String, String> modelInfoMap = new HashMap<>();
        if (StringUtils.isNotBlank(fiJob.getModelId())) {
            Optional<ProjectModelPackDO> modelPackOpt = 
                projectModelPackRepository.findByModelId(fiJob.getModelId());
            if (modelPackOpt.isPresent()) {
                ProjectModelPackDO modelPack = modelPackOpt.get();
                modelInfoMap.put(modelPack.getModelId(), modelPack.getModelName());
            }
        }
        
        // Build serving info map
        Map<String, String> servingInfoMap = new HashMap<>();
        if (StringUtils.isNotBlank(fiJob.getJobId())) {
            servingInfoMap.put(fiJob.getJobId(), "Serving-" + fiJob.getJobId());
        }
        
        return FiModelServingInfo.builder()
            .modelInfoMap(modelInfoMap)
            .servingInfoMap(servingInfoMap)
            .build();
    }
    
    /**
     * Build FI receiver parties (returns node name list)
     */
    private List<String> buildFiReceiverParties(FiProjectJobDO fiJob) {
        String jobId = fiJob.getUpk().getJobId();
        // Parse receiver party IDs from job entity
        List<String> receiverPartyIds = fiJob.getReceiverPartyIds();
        
        if (receiverPartyIds.isEmpty()) {
            return new ArrayList<>();
        }
        
        try {
            // Query node map
            Map<String, NodeDO> nodeMap = nodeInstHelper.queryNodeMap(receiverPartyIds);
            
            if (nodeMap.isEmpty()) {
                log.warn("未找到FI任务接收方节点信息: jobId={}, nodeIds={}", jobId, receiverPartyIds);
                return receiverPartyIds; // Fallback to node IDs
            }
            
            // Convert IDs to names
            return nodeInstHelper.convertNodeIdsToNames(receiverPartyIds, nodeMap);
        } catch (Exception e) {
            log.error("查询FI任务接收方节点名称失败: jobId={}, nodeIds={}, error={}", 
                jobId, receiverPartyIds, e.getMessage(), e);
            return receiverPartyIds; // Fallback to node IDs
        }
    }
    
    /**
     * Get source project name by project ID
     * 
     * @param sourceProjectId source project ID
     * @return source project name or empty string if not found
     */
    private String getSourceProjectName(String sourceProjectId) {
        if (StringUtils.isBlank(sourceProjectId)) {
            return EMPTY_STRING;
        }
        
        try {
            Optional<ProjectDO> projectOpt = projectRepository.findById(sourceProjectId);
            return projectOpt.map(ProjectDO::getName).orElse(EMPTY_STRING);
        } catch (Exception e) {
            log.warn("Failed to get source project name for projectId: {}, error: {}", sourceProjectId, e.getMessage());
            return EMPTY_STRING;
        }
    }
    
    
    /**
     * 构建FI任务详情Map
     */
    private Map<String, Object> buildFiTaskDetailMap(FiProjectJobDO fiJob, String jobId, 
            FiNodeInstInfo nodeInstInfo, FiDatatableInfo datatableInfo, 
            FiModelServingInfo modelServingInfo, List<String> receiverParties) {
        // 获取源项目名称
        String sourceProjectName = getSourceProjectName(fiJob.getSourceProjectId());

        // 构建domainDataId
        String domainDataId = FI_DOMAIN_DATA_PREFIX + jobId + DOMAIN_DATA_SUFFIX;
        
        // 获取 servingInputConfig
        String servingInputConfig = EMPTY_STRING;
        Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(jobId);
        if (servingOpt.isPresent()) {
            servingInputConfig = formatJsonString(servingOpt.get().getServingInputConfig());
        }
        
        // Remove surrounding quotes from resultColumns if present
        String resultColumns = removeQuotes(fiJob.getResultColumns());
        
        return new TaskDetailBuilder()
                .jobId(jobId)
                .jobName(fiJob.getName())
                .description(fiJob.getDescription())
                .status(fiJob.getStatus())
                .createTime(fiJob.getGmtCreate())
                .startTime(fiJob.getStartTime())
                .finishedTime(fiJob.getFinishedTime())
                .error(fiJob.getErrMsg())
                .sourceProjectId(fiJob.getSourceProjectId())
                .sourceProjectName(sourceProjectName)
                .modelId(fiJob.getModelId())
                .resultColumns(resultColumns)
                .partyConfig(fiJob.getPartyConfigs())
                .modelName(EMPTY_STRING)
                .modelStats(0)
                .servingId(jobId)
                .servingInputConfig(servingInputConfig)
                .projectId(fiJob.getProjectId())
                .domainDataId(domainDataId)
                .partyEndpoints(new ArrayList<>())
                .receiverParties(receiverParties)
                .nodes(nodeInstInfo.getNodeVOs())
                .insts(nodeInstInfo.getInstVOs())
                .partyVoteInfos(new HashSet<>())
                .datatables(datatableInfo.getDatatableNameMap())
                .modelInfo(modelServingInfo.getModelInfoMap())
                .servingInfo(modelServingInfo.getServingInfoMap())
                .parties(datatableInfo.getParties())
                .initiatorName(nodeInstInfo.getInitiatorName())
                .build();
    }

    private Map<String, ProjectModelServingDO> getServingInfoMap(List<FiProjectJobDO> jobs) {

        Set<String> servingIdsToFetch = new HashSet<>();
        
        for (FiProjectJobDO job : jobs) {
            servingIdsToFetch.add(job.getUpk().getJobId());
        }
        
        Map<String, ProjectModelServingDO> servingMap = new HashMap<>();
        if (!servingIdsToFetch.isEmpty()) {
            for (String servingId : servingIdsToFetch) {
                projectModelServiceRepository.findById(servingId)
                    .ifPresent(serving -> servingMap.put(servingId, serving));
            }
        }
        
        return servingMap;
    }

    /**
     * Format JSON string by removing newlines and extra spaces
     * 
     * @param jsonStr original JSON string
     * @return formatted JSON string
     */
    private static String formatJsonString(String jsonStr) {
        if (StringUtils.isEmpty(jsonStr)) {
            return "";
        }
        String result = jsonStr.replace("\n", "");
        result = result.replaceAll("\\s+(?=([^\"]*\"[^\"]*\")*[^\"]*$)", " ");
        result = result.replaceAll(":\\s+", ":");
        result = result.replaceAll(",\\s+", ",");
        result = result.replaceAll("\\{\\s+", "{").replaceAll("\\s+\\}", "}");
        result = result.replaceAll("\\[\\s+", "[").replaceAll("\\s+\\]", "]");
        
        return result;
    }
    
    /**
     * Remove surrounding quotes from a string
     * Removes leading and trailing double quotes if present
     * 
     * @param str original string
     * @return string without surrounding quotes
     */
    private static String removeQuotes(String str) {
        if (StringUtils.isEmpty(str)) {
            return str;
        }
        
        String trimmed = str.trim();
        // Remove leading and trailing quotes
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        
        return str;
    }
}