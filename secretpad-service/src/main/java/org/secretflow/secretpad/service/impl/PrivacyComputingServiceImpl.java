package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.util.UserContext;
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
import org.secretflow.secretpad.service.model.privacy.PrivacyComputingTaskDetailRequest;
import org.secretflow.secretpad.service.model.privacy.PrivacyComputingTaskDetailVO;
import org.secretflow.secretpad.service.model.privacy.PrivacyComputingTaskListRequest;
import org.secretflow.secretpad.service.model.privacy.PrivacyComputingTaskListVO;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.manager.integration.datatable.AbstractDatatableManager;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.common.util.DateTimes;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Privacy computing service implementation
 * Provides unified task management for PSI and FI jobs
 *
 * @author yangfangfan
 * @date 2025/01/15
 */@Slf4j
@Service
public class PrivacyComputingServiceImpl implements PrivacyComputingService {

    // 常量定义
    private static final String PSI_TASK_TYPE = "PSI";
    private static final String FI_TASK_TYPE = "FI";
    private static final String PARTIES_FIELD = "parties";
    private static final String DATATABLE_ID_FIELD = "datatableId";
    private static final String DATATABLES_FIELD = "datatables";
    private static final String NODE_ID_FIELD = "nodeId";
    private static final String NODE_NAME_FIELD = "nodeName";
    private static final String DATATABLE_NAME_FIELD = "datatableName";
    private static final String INST_ID_FIELD = "instId";
    private static final String INST_NAME_FIELD = "instName";
    private static final String FEATURES_FIELD = "features";
    private static final String KEYS_FIELD = "keys";
    private static final String RESULT_COLUMNS_FIELD = "resultColumns";
    private static final String MODEL_ID_FIELD = "modelId";
    private static final String EMPTY_STRING = "";
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    
    // TaskDetailBuilder字段常量
    private static final String JOB_ID_FIELD = "jobId";
    private static final String JOB_NAME_FIELD = "jobName";
    private static final String DESCRIPTION_FIELD = "description";
    private static final String STATUS_FIELD = "status";
    private static final String CREATE_TIME_FIELD = "createTime";
    private static final String START_TIME_FIELD = "startTime";
    private static final String FINISHED_TIME_FIELD = "finishedTime";
    private static final String ERROR_FIELD = "error";
    private static final String NODE_DEF_FIELD = "nodeDef";
    private static final String NODES_FIELD = "nodes";
    private static final String INSTS_FIELD = "insts";
    private static final String RECEIVER_PARTIES_FIELD = "receiverParties";
    private static final String PARTY_VOTE_INFOS_FIELD = "partyVoteInfos";
    private static final String DOMAIN_DATA_ID_FIELD = "domainDataId";
    private static final String VOTE_ID_FIELD = "voteId";
    private static final String SOURCE_PROJECT_ID_FIELD = "sourceProjectId";
    private static final String SOURCE_PROJECT_NAME_FIELD = "sourceProjectName";
    private static final String MODEL_NAME_FIELD = "modelName";
    private static final String MODEL_STATS_FIELD = "modelStats";
    private static final String SERVING_ID_FIELD = "servingId";
    private static final String SERVING_INPUT_CONFIG_FIELD = "servingInputConfig";
    private static final String PROJECT_ID_FIELD = "projectId";
    private static final String PARTY_ENDPOINTS_FIELD = "partyEndpoints";
    private static final String PARTY_CONFIG_FIELD = "partyConfig";
    private static final String MODEL_INFO_FIELD = "modelInfo";
    private static final String SERVING_INFO_FIELD = "servingInfo";
    private static final String DATATABLE_NAME_MAP_FIELD = "datatableNameMap";
    private static final String INITIATOR_DT_NAME_FIELD = "initiatorDtName";
    private static final String PARTNER_DT_NAME_FIELD = "partnerDtName";
    
    // Domain data ID prefixes and suffixes
    private static final String PSI_DOMAIN_DATA_PREFIX = "psi-";
    private static final String FI_DOMAIN_DATA_PREFIX = "fi-result-";
    private static final String DOMAIN_DATA_SUFFIX = "-output";
    private static final String RESULT_OUTPUT_SUFFIX = "-result-output";
    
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
     * PSI节点机构信息内部类
     */
    private static class PsiNodeInstInfo {
        private List<Map<String, Object>> nodeVOs;
        private List<Map<String, Object>> instVOs;
        private String initiator;
        private String initiatorName;
        private List<String> receiverParties;
        
        // getters and setters
        public List<Map<String, Object>> getNodeVOs() { return nodeVOs; }
        public void setNodeVOs(List<Map<String, Object>> nodeVOs) { this.nodeVOs = nodeVOs; }
        public List<Map<String, Object>> getInstVOs() { return instVOs; }
        public void setInstVOs(List<Map<String, Object>> instVOs) { this.instVOs = instVOs; }
        public String getInitiator() { return initiator; }
        public void setInitiator(String initiator) { this.initiator = initiator; }
        public String getInitiatorName() { return initiatorName; }
        public void setInitiatorName(String initiatorName) { this.initiatorName = initiatorName; }
        public List<String> getReceiverParties() { return receiverParties; }
        public void setReceiverParties(List<String> receiverParties) { this.receiverParties = receiverParties; }
    }
    
    /**
     * PSI数据表信息内部类
     */
    private static class PsiDatatableInfo {
        private String initiatorDtName;
        private String partnerDtName;
        private List<Map<String, Object>> parties;
        
        // getters and setters
        public String getInitiatorDtName() { return initiatorDtName; }
        public void setInitiatorDtName(String initiatorDtName) { this.initiatorDtName = initiatorDtName; }
        public String getPartnerDtName() { return partnerDtName; }
        public void setPartnerDtName(String partnerDtName) { this.partnerDtName = partnerDtName; }
        public List<Map<String, Object>> getParties() { return parties; }
        public void setParties(List<Map<String, Object>> parties) { this.parties = parties; }
    }
    
    /**
     * PSI投票信息内部类
     */
    private static class PsiVoteInfo {
        private Set<Map<String, Object>> partyVoteInfos;
        private String voteId;
        
        // getters and setters
        public Set<Map<String, Object>> getPartyVoteInfos() { return partyVoteInfos; }
        public void setPartyVoteInfos(Set<Map<String, Object>> partyVoteInfos) { this.partyVoteInfos = partyVoteInfos; }
        public String getVoteId() { return voteId; }
        public void setVoteId(String voteId) { this.voteId = voteId; }
    }
    
    /**
     * 构建PSI节点机构信息
     */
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
        
        // Use common method to build node and institution information
        CommonNodeInstInfo commonInfo = buildCommonNodeInstInfo(nodeIds, initiatorNodeId);
        
        // Build PSI-specific node VOs with additional fields
        List<Map<String, Object>> nodeVOs = new ArrayList<>();
        for (Map<String, Object> nodeVO : commonInfo.getNodeVOs()) {
            Map<String, Object> psiNodeVO = new HashMap<>(nodeVO);
            // Add PSI-specific fields
            psiNodeVO.put("nodeType", null); // Will be set from actual node data if needed
            psiNodeVO.put("datatables", null);
            nodeVOs.add(psiNodeVO);
        }
        
        // Get receiver parties from job
        List<String> receiverParties = new ArrayList<>();
        if (psiJob.getReceiverParties() != null) {
            receiverParties = Arrays.asList(psiJob.getReceiverParties().split(","));
        }
        
        // Get initiator institution ID
        String initiator = null;
        try {
            List<NodeDO> nodes = nodeRepository.findAllById(nodeIds);
            for (NodeDO node : nodes) {
                if (node.getNodeId().equals(initiatorNodeId)) {
                    initiator = node.getInstId();
                    break;
                }
            }
        } catch (Exception e) {
            log.error("Failed to get initiator institution ID for PSI job: {}, error: {}", 
                    psiJob.getUpk().getJobId(), e.getMessage(), e);
        }
        
        PsiNodeInstInfo nodeInstInfo = new PsiNodeInstInfo();
        nodeInstInfo.setNodeVOs(nodeVOs);
        nodeInstInfo.setInstVOs(commonInfo.getInstVOs());
        nodeInstInfo.setInitiator(initiator);
        nodeInstInfo.setInitiatorName(commonInfo.getInitiatorName());
        nodeInstInfo.setReceiverParties(receiverParties);
        
        return nodeInstInfo;
    }
    
    /**
     * 构建PSI数据表信息
     */
    private PsiDatatableInfo buildPsiDatatableInfo(PsiProjectJobDO psiJob) {
        String initiatorNodeId = psiJob.getInitiatorNodeId();
        String partnerNodeId = psiJob.getPartnerNodeId();
        
        // 使用通用方法构建parties信息
        PartiesInfo partiesInfo = buildPartiesInfo(psiJob.getParties(), psiJob.getUpk().getJobId(), PSI_TASK_TYPE);
        
        // 保持向后兼容性 - 根据节点ID分配initiatorDtName和partnerDtName
        String initiatorDtName = EMPTY_STRING;
        String partnerDtName = EMPTY_STRING;
        
        for (Map<String, Object> party : partiesInfo.getParties()) {
            String nodeId = (String) party.get(NODE_ID_FIELD);
            String datatableName = (String) party.get("datatableName");
            
            if (nodeId.equals(initiatorNodeId)) {
                initiatorDtName = datatableName;
            } else if (nodeId.equals(partnerNodeId)) {
                partnerDtName = datatableName;
            }
        }
        
        PsiDatatableInfo datatableInfo = new PsiDatatableInfo();
        datatableInfo.setInitiatorDtName(initiatorDtName);
        datatableInfo.setPartnerDtName(partnerDtName);
        datatableInfo.setParties(partiesInfo.getParties());
        
        return datatableInfo;
    }
    
    /**
     * 构建PSI投票信息
     */
    private PsiVoteInfo buildPsiVoteInfo(String jobId) {
        Set<Map<String, Object>> partyVoteInfos = new HashSet<>();
        String voteId = null;
        
        try {
            List<CommonProjectApprovalConfigDO> approvalConfigs = commonProjectApprovalConfigRepository.findByJobId(jobId);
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
                        partyVoteInfos.add(voteInfo);
                    }
                }
            }
        } catch (Exception e) {
            log.error("获取PSI任务投票信息失败: jobId={}, error={}", jobId, e.getMessage(), e);
        }
        
        PsiVoteInfo voteInfo = new PsiVoteInfo();
        voteInfo.setPartyVoteInfos(partyVoteInfos);
        voteInfo.setVoteId(voteId);
        
        return voteInfo;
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
     * FI节点机构信息内部类
     */
    private static class FiNodeInstInfo {
        private List<Map<String, Object>> nodeVOs;
        private List<Map<String, Object>> instVOs;
        private String initiatorNodeId;
        private String partnerNodeId;
        
        // getters and setters
        public List<Map<String, Object>> getNodeVOs() { return nodeVOs; }
        public void setNodeVOs(List<Map<String, Object>> nodeVOs) { this.nodeVOs = nodeVOs; }
        public List<Map<String, Object>> getInstVOs() { return instVOs; }
        public void setInstVOs(List<Map<String, Object>> instVOs) { this.instVOs = instVOs; }
        public String getInitiatorNodeId() { return initiatorNodeId; }
        public void setInitiatorNodeId(String initiatorNodeId) { this.initiatorNodeId = initiatorNodeId; }
        public String getPartnerNodeId() { return partnerNodeId; }
        public void setPartnerNodeId(String partnerNodeId) { this.partnerNodeId = partnerNodeId; }
    }
    
    /**
     * FI数据表信息内部类
     */
    private static class FiDatatableInfo {
        private Map<String, String> datatableNameMap;
        private String initiatorTableId;
        private String partnerTableId;
        private String initiatorKeyColumns;
        private String partnerKeyColumns;
        private List<Map<String, Object>> parties;
        private String initiatorDtName;
        private String partnerDtName;
        
        // getters and setters
        public Map<String, String> getDatatableNameMap() { return datatableNameMap; }
        public void setDatatableNameMap(Map<String, String> datatableNameMap) { this.datatableNameMap = datatableNameMap; }
        public String getInitiatorTableId() { return initiatorTableId; }
        public void setInitiatorTableId(String initiatorTableId) { this.initiatorTableId = initiatorTableId; }
        public String getPartnerTableId() { return partnerTableId; }
        public void setPartnerTableId(String partnerTableId) { this.partnerTableId = partnerTableId; }
        public String getInitiatorKeyColumns() { return initiatorKeyColumns; }
        public void setInitiatorKeyColumns(String initiatorKeyColumns) { this.initiatorKeyColumns = initiatorKeyColumns; }
        public String getPartnerKeyColumns() { return partnerKeyColumns; }
        public void setPartnerKeyColumns(String partnerKeyColumns) { this.partnerKeyColumns = partnerKeyColumns; }
        public List<Map<String, Object>> getParties() { return parties; }
        public void setParties(List<Map<String, Object>> parties) { this.parties = parties; }
        public String getInitiatorDtName() { return initiatorDtName; }
        public void setInitiatorDtName(String initiatorDtName) { this.initiatorDtName = initiatorDtName; }
        public String getPartnerDtName() { return partnerDtName; }
        public void setPartnerDtName(String partnerDtName) { this.partnerDtName = partnerDtName; }
    }
    
    /**
     * FI模型服务信息内部类
     */
    private static class FiModelServingInfo {
        private Map<String, String> modelInfoMap;
        private Map<String, String> servingInfoMap;
        
        // getters and setters
        public Map<String, String> getModelInfoMap() { return modelInfoMap; }
        public void setModelInfoMap(Map<String, String> modelInfoMap) { this.modelInfoMap = modelInfoMap; }
        public Map<String, String> getServingInfoMap() { return servingInfoMap; }
        public void setServingInfoMap(Map<String, String> servingInfoMap) { this.servingInfoMap = servingInfoMap; }
    }
    
    /**
     * 通用的Parties信息封装类
     */
    private static class PartiesInfo {
        private List<Map<String, Object>> parties;
        private Map<String, String> datatableNameMap;
        
        public PartiesInfo() {
            this.parties = new ArrayList<>();
            this.datatableNameMap = new HashMap<>();
        }
        
        public List<Map<String, Object>> getParties() { return parties; }
        public void setParties(List<Map<String, Object>> parties) { this.parties = parties; }
        public Map<String, String> getDatatableNameMap() { return datatableNameMap; }
        public void setDatatableNameMap(Map<String, String> datatableNameMap) { this.datatableNameMap = datatableNameMap; }
    }
    
    /**
     * 通用的parties信息构建方法
     * @param partiesJson parties的JSON字符串
     * @param jobId 任务ID，用于日志记录
     * @param taskType 任务类型（PSI或FI），用于日志记录
     * @return PartiesInfo对象，包含parties列表和数据表名称映射
     */
    /**
     * Build parties information from JSON string for both PSI and FI tasks
     * 
     * @param partiesJson JSON string containing parties configuration
     * @param jobId job identifier for logging
     * @param taskType task type (PSI or FI) for logging
     * @return parties information with node and datatable details
     */
    private PartiesInfo buildPartiesInfo(String partiesJson, String jobId, String taskType) {
        PartiesInfo partiesInfo = new PartiesInfo();
        
        if (StringUtils.isBlank(partiesJson)) {
            return partiesInfo;
        }
        
        try {
            Map<String, Object> partiesMap = parsePartiesJson(partiesJson);
            List<DatatableDTO.NodeDatatableId> nodeDatatableIds = extractNodeDatatableIds(partiesMap);
            
            // Build datatable name mapping
            Map<String, String> datatableNameMap = buildDatatableNameMap(nodeDatatableIds);
            partiesInfo.setDatatableNameMap(datatableNameMap);
            
            // Build node and institution mappings
            List<String> nodeIds = new ArrayList<>(partiesMap.keySet()); 
            Map<String, NodeDO> nodeMap = buildNodeMap(nodeIds);
            Map<String, InstDO> instMap = buildInstMap(nodeMap.values());
            
            // Build parties list
            List<Map<String, Object>> parties = buildPartiesList(partiesMap, datatableNameMap, nodeMap, instMap);
            partiesInfo.setParties(parties);
            
        } catch (JsonProcessingException e) {
            log.error("Failed to parse {} task parties JSON: jobId={}, error={}", taskType, jobId, e.getMessage(), e);
        } catch (Exception e) {
            log.error("Failed to build {} task parties info: jobId={}, error={}", taskType, jobId, e.getMessage(), e);
        }
        
        return partiesInfo;
    }
    
    /**
     * Parse parties JSON string to map, supporting both PSI and FI formats
     * PSI format: {"nodeId": "datatableId"}
     * FI format: [{"nodeId": "node1", "tableId": "table1", ...}, ...]
     * 
     * @param partiesJson JSON string to parse
     * @return parsed parties map
     * @throws JsonProcessingException if JSON parsing fails
     */
    private Map<String, Object> parsePartiesJson(String partiesJson) throws JsonProcessingException {
        JsonNode jsonNode = objectMapper.readTree(partiesJson);
        
        if (jsonNode.isArray()) {
            // FI format: convert array to map
            Map<String, Object> partiesMap = new HashMap<>();
            for (JsonNode partyNode : jsonNode) {
                if (partyNode.has("nodeId") && partyNode.has("tableId")) {
                    String nodeId = partyNode.get("nodeId").asText();
                    String tableId = partyNode.get("tableId").asText();
                    partiesMap.put(nodeId, tableId);
                }
            }
            return partiesMap;
        } else if (jsonNode.isObject()) {
            // PSI format: direct map parsing
            return objectMapper.readValue(partiesJson, new TypeReference<Map<String, Object>>() {});
        } else {
            throw new JsonProcessingException("Invalid parties JSON format: expected array or object") {};
        }
    }
    
    /**
     * Extract node datatable IDs from parties map
     * Supports both PSI and FI formats:
     * - PSI format: {"nodeId": "datatableId"}
     * - FI format: {"nodeId": "tableId"} (converted from array format)
     * 
     * @param partiesMap parties configuration map
     * @return list of node datatable IDs
     */
    private List<DatatableDTO.NodeDatatableId> extractNodeDatatableIds(Map<String, Object> partiesMap) {
        List<DatatableDTO.NodeDatatableId> nodeDatatableIds = new ArrayList<>();
        
        for (Map.Entry<String, Object> entry : partiesMap.entrySet()) {
            String nodeId = entry.getKey();
            Object nodeData = entry.getValue();
            
            if (nodeData instanceof String) {
                // Both PSI and FI formats: {"nodeId": "datatableId/tableId"}
                String datatableId = (String) nodeData;
                nodeDatatableIds.add(DatatableDTO.NodeDatatableId.from(nodeId, datatableId));
            } else if (nodeData instanceof Map) {
                // Legacy FI format: {"nodeId": {"datatables": [...]}}
                extractFiDatatableIds(nodeId, (Map<String, Object>) nodeData, nodeDatatableIds);
            }
        }
        
        return nodeDatatableIds;
    }
    
    /**
     * Extract datatable IDs from FI format node data
     * 
     * @param nodeId node identifier
     * @param nodeDataMap node data map
     * @param nodeDatatableIds list to add extracted IDs
     */
    private void extractFiDatatableIds(String nodeId, Map<String, Object> nodeDataMap, 
                                      List<DatatableDTO.NodeDatatableId> nodeDatatableIds) {
        if (nodeDataMap.containsKey(DATATABLES_FIELD) && nodeDataMap.get(DATATABLES_FIELD) instanceof List) {
            List<Map<String, Object>> datatables = (List<Map<String, Object>>) nodeDataMap.get(DATATABLES_FIELD);
            for (Map<String, Object> datatable : datatables) {
                if (datatable.containsKey(DATATABLE_ID_FIELD)) {
                    String datatableId = (String) datatable.get(DATATABLE_ID_FIELD);
                    nodeDatatableIds.add(DatatableDTO.NodeDatatableId.from(nodeId, datatableId));
                }
            }
        }
    }
    
    /**
     * Build datatable name mapping
     * 
     * @param nodeDatatableIds list of node datatable IDs
     * @return datatable name mapping
     */
    private Map<String, String> buildDatatableNameMap(List<DatatableDTO.NodeDatatableId> nodeDatatableIds) {
        if (nodeDatatableIds.isEmpty()) {
            return new HashMap<>();
        }
        return datatableManager.getDatatableNameMap(nodeDatatableIds, (currentNodeId, extra) -> currentNodeId);
    }
    
    /**
     * Build node mapping from node IDs
     * 
     * @param nodeIds list of node IDs
     * @return node mapping
     */
    private Map<String, NodeDO> buildNodeMap(List<String> nodeIds) {
        List<NodeDO> nodes = nodeRepository.findAllById(nodeIds);
        return nodes.stream().collect(Collectors.toMap(NodeDO::getNodeId, node -> node));
    }
    
    /**
     * Build institution mapping from nodes
     * 
     * @param nodes collection of nodes
     * @return institution mapping
     */
    private Map<String, InstDO> buildInstMap(Collection<NodeDO> nodes) {
        List<String> instIds = nodes.stream()
            .map(NodeDO::getInstId)
            .filter(Objects::nonNull)
            .collect(Collectors.toList());
        
        if (instIds.isEmpty()) {
            return new HashMap<>();
        }
        
        List<InstDO> insts = instRepository.findByInstIdIn(instIds);
        return insts.stream().collect(Collectors.toMap(InstDO::getInstId, inst -> inst));
    }
    
    /**
     * Build parties list from configuration
     * 
     * @param partiesMap parties configuration map
     * @param datatableNameMap datatable name mapping
     * @param nodeMap node mapping
     * @param instMap institution mapping
     * @return list of party information maps
     */
    private List<Map<String, Object>> buildPartiesList(Map<String, Object> partiesMap, 
                                                       Map<String, String> datatableNameMap,
                                                       Map<String, NodeDO> nodeMap, 
                                                       Map<String, InstDO> instMap) {
        List<Map<String, Object>> parties = new ArrayList<>();
        
        for (Map.Entry<String, Object> entry : partiesMap.entrySet()) {
            String nodeId = entry.getKey();
            Object nodeData = entry.getValue();
            
            if (nodeData instanceof String) {
                // PSI format processing
                processPsiParty(nodeId, (String) nodeData, datatableNameMap, nodeMap, instMap, parties);
            } else if (nodeData instanceof Map) {
                // FI format processing
                processFiParty(nodeId, (Map<String, Object>) nodeData, datatableNameMap, nodeMap, instMap, parties);
            }
        }
        
        return parties;
    }
    
    /**
     * Process PSI format party data
     * 
     * @param nodeId node identifier
     * @param datatableId datatable identifier
     * @param datatableNameMap datatable name mapping
     * @param nodeMap node mapping
     * @param instMap institution mapping
     * @param parties list to add party information
     */
    private void processPsiParty(String nodeId, String datatableId, Map<String, String> datatableNameMap,
                                Map<String, NodeDO> nodeMap, Map<String, InstDO> instMap, 
                                List<Map<String, Object>> parties) {
        String datatableKey = nodeId + ":" + datatableId;
        String datatableName = datatableNameMap.getOrDefault(datatableKey, datatableId);
        NodeDO node = nodeMap.get(nodeId);
        if (node != null) {
            Map<String, Object> party = createPartyInfo(nodeId, node, datatableId, datatableName, instMap);
            parties.add(party);
        }
    }
    
    /**
     * Process FI format party data
     * 
     * @param nodeId node identifier
     * @param nodeDataMap node data map
     * @param datatableNameMap datatable name mapping
     * @param nodeMap node mapping
     * @param instMap institution mapping
     * @param parties list to add party information
     */
    private void processFiParty(String nodeId, Map<String, Object> nodeDataMap, Map<String, String> datatableNameMap,
                               Map<String, NodeDO> nodeMap, Map<String, InstDO> instMap, 
                               List<Map<String, Object>> parties) {
        if (!nodeDataMap.containsKey(DATATABLES_FIELD) || !(nodeDataMap.get(DATATABLES_FIELD) instanceof List)) {
            return;
        }
        
        List<Map<String, Object>> datatables = (List<Map<String, Object>>) nodeDataMap.get(DATATABLES_FIELD);
        NodeDO node = nodeMap.get(nodeId);
        
        if (node == null) {
            return;
        }
        
        for (Map<String, Object> datatable : datatables) {
            if (datatable.containsKey(DATATABLE_ID_FIELD)) {
                String datatableId = (String) datatable.get(DATATABLE_ID_FIELD);
                String datatableKey = nodeId + ":" + datatableId;
                String datatableName = datatableNameMap.getOrDefault(datatableKey, datatableId);
                
                Map<String, Object> party = createPartyInfo(nodeId, node, datatableId, datatableName, instMap);
                
                // Add FI-specific features and keys information
                addFiSpecificFields(datatable, party);
                
                parties.add(party);
            }
        }
    }
    
    /**
     * Add FI-specific fields to party information
     * 
     * @param datatable datatable configuration
     * @param party party information map to update
     */
    private void addFiSpecificFields(Map<String, Object> datatable, Map<String, Object> party) {
        if (datatable.containsKey(FEATURES_FIELD)) {
            party.put(FEATURES_FIELD, datatable.get(FEATURES_FIELD));
        }
        if (datatable.containsKey(KEYS_FIELD)) {
            party.put(KEYS_FIELD, datatable.get(KEYS_FIELD));
        }
    }
    
    /**
     * 创建单个party信息
     */
    private Map<String, Object> createPartyInfo(String nodeId, NodeDO node, String datatableId, 
                                                String datatableName, Map<String, InstDO> instMap) {
        Map<String, Object> party = new HashMap<>();
        party.put(NODE_ID_FIELD, nodeId);
        party.put(NODE_NAME_FIELD, node.getName());
        party.put(DATATABLE_ID_FIELD, datatableId);
        party.put(DATATABLE_NAME_FIELD, datatableName);
        
        // 添加机构信息
        if (node.getInstId() != null) {
            InstDO inst = instMap.get(node.getInstId());
            if (inst != null) {
                party.put(INST_ID_FIELD, inst.getInstId());
                party.put(INST_NAME_FIELD, inst.getName());
            }
        }
        
        return party;
    }
    
    /**
     * 构建FI节点机构信息
     */
    private FiNodeInstInfo buildFiNodeInstInfo(FiProjectJobDO fiJob) {
        String initiatorNodeId = fiJob.getInitiatorNodeIdFromParties();
        String partnerNodeId = fiJob.getPartnerNodeIdFromParties();
        List<String> nodeIds = Arrays.asList(initiatorNodeId, partnerNodeId);
        
        // Use common method to build node and institution information
        CommonNodeInstInfo commonInfo = buildCommonNodeInstInfo(nodeIds, initiatorNodeId);
        
        FiNodeInstInfo nodeInstInfo = new FiNodeInstInfo();
        nodeInstInfo.setNodeVOs(commonInfo.getNodeVOs());
        nodeInstInfo.setInstVOs(commonInfo.getInstVOs());
        nodeInstInfo.setInitiatorNodeId(initiatorNodeId);
        nodeInstInfo.setPartnerNodeId(partnerNodeId);
        
        return nodeInstInfo;
    }
    
    /**
     * 构建FI数据表信息
     */
    private FiDatatableInfo buildFiDatatableInfo(FiProjectJobDO fiJob) {
        String initiatorTableId = fiJob.getInitiatorTableIdFromParties();
        String partnerTableId = fiJob.getPartnerTableIdFromParties();
        String initiatorKeyColumns = String.join(",", fiJob.getInitiatorKeyColumnsFromParties());
        String partnerKeyColumns = String.join(",", fiJob.getPartnerKeyColumnsFromParties());
        String initiatorDtName = EMPTY_STRING;
        String partnerDtName = EMPTY_STRING;
        
        // 使用通用方法构建parties信息
        PartiesInfo partiesInfo = buildPartiesInfo(fiJob.getParties(), fiJob.getUpk().getJobId(), FI_TASK_TYPE);
        
        // 保持向后兼容性 - 按添加顺序分配
        for (Map<String, Object> party : partiesInfo.getParties()) {
            String datatableName = (String) party.get("datatableName");
            if (initiatorDtName.equals(EMPTY_STRING)) {
                initiatorDtName = datatableName;
            } else if (partnerDtName.equals(EMPTY_STRING)) {
                partnerDtName = datatableName;
            }
        }
        
        FiDatatableInfo datatableInfo = new FiDatatableInfo();
        datatableInfo.setDatatableNameMap(partiesInfo.getDatatableNameMap());
        datatableInfo.setInitiatorTableId(initiatorTableId);
        datatableInfo.setPartnerTableId(partnerTableId);
        datatableInfo.setInitiatorKeyColumns(initiatorKeyColumns);
        datatableInfo.setPartnerKeyColumns(partnerKeyColumns);
        datatableInfo.setParties(partiesInfo.getParties());
        datatableInfo.setInitiatorDtName(initiatorDtName);
        datatableInfo.setPartnerDtName(partnerDtName);
        
        return datatableInfo;
    }
    
    /**
     * 构建FI模型服务信息
     */
    private FiModelServingInfo buildFiModelServingInfo(FiProjectJobDO fiJob, String jobId) {
        // 获取模型信息映射
        Map<String, String> modelInfoMap = new HashMap<>();
        if (StringUtils.isNotBlank(fiJob.getModelId())) {
            Optional<ProjectModelPackDO> modelPackOpt = projectModelPackRepository.findByModelId(fiJob.getModelId());
            if (modelPackOpt.isPresent()) {
                ProjectModelPackDO modelPack = modelPackOpt.get();
                modelInfoMap.put(modelPack.getModelId(), modelPack.getModelName());
            }
        }
        
        // 获取服务信息映射
        Map<String, String> servingInfoMap = new HashMap<>();
        if (StringUtils.isNotBlank(fiJob.getJobId())) {
            // 在FI任务中，jobId通常作为servingId使用
            servingInfoMap.put(fiJob.getJobId(), "Serving-" + fiJob.getJobId());
        }
        
        FiModelServingInfo modelServingInfo = new FiModelServingInfo();
        modelServingInfo.setModelInfoMap(modelInfoMap);
        modelServingInfo.setServingInfoMap(servingInfoMap);
        
        return modelServingInfo;
    }
    
    /**
     * 构建FI接收方信息
     */
    private List<String> buildFiReceiverParties(FiProjectJobDO fiJob) {
        List<String> receiverParties = new ArrayList<>();
        if (fiJob.getReceiverParties() != null) {
            try {
                receiverParties = objectMapper.readValue(fiJob.getReceiverParties(), new TypeReference<List<String>>() {});
            } catch (JsonProcessingException e) {
                log.error("解析FI任务接收方列表JSON失败: jobId={}, error={}", fiJob.getUpk().getJobId(), e.getMessage(), e);
                receiverParties = Arrays.asList(fiJob.getReceiverParties().split(","));
            } catch (Exception e) {
                log.error("处理FI任务接收方列表失败: jobId={}, error={}", fiJob.getUpk().getJobId(), e.getMessage(), e);
                receiverParties = new ArrayList<>();
            }
        }
        return receiverParties;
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
     * Common node and institution information container
     */
    private static class CommonNodeInstInfo {
        private List<Map<String, Object>> nodeVOs;
        private List<Map<String, Object>> instVOs;
        private String initiatorNodeId;
        private String initiatorName;
        
        public CommonNodeInstInfo() {
            this.nodeVOs = new ArrayList<>();
            this.instVOs = new ArrayList<>();
        }
        
        // Getters and setters
        public List<Map<String, Object>> getNodeVOs() { return nodeVOs; }
        public void setNodeVOs(List<Map<String, Object>> nodeVOs) { this.nodeVOs = nodeVOs; }
        public List<Map<String, Object>> getInstVOs() { return instVOs; }
        public void setInstVOs(List<Map<String, Object>> instVOs) { this.instVOs = instVOs; }
        public String getInitiatorNodeId() { return initiatorNodeId; }
        public void setInitiatorNodeId(String initiatorNodeId) { this.initiatorNodeId = initiatorNodeId; }
        public String getInitiatorName() { return initiatorName; }
        public void setInitiatorName(String initiatorName) { this.initiatorName = initiatorName; }
    }
    
    /**
     * Build common node and institution information
     * 
     * @param parties parties JSON string
     * @return common node and institution information
     */
    /**
     * Build common node and institution information from node IDs
     * 
     * @param nodeIds list of node IDs
     * @param initiatorNodeId the initiator node ID
     * @return common node and institution information
     */
    private CommonNodeInstInfo buildCommonNodeInstInfo(List<String> nodeIds, String initiatorNodeId) {
        CommonNodeInstInfo commonInfo = new CommonNodeInstInfo();
        
        if (nodeIds == null || nodeIds.isEmpty()) {
            return commonInfo;
        }
        
        try {
            // Query node information
            List<NodeDO> nodes = nodeRepository.findByNodeIdIn(nodeIds);
            Map<String, NodeDO> nodeMap = nodes.stream()
                    .collect(Collectors.toMap(NodeDO::getNodeId, node -> node));
            
            // Collect institution IDs from nodes
            Set<String> instIds = new HashSet<>();
            for (NodeDO node : nodes) {
                if (StringUtils.isNotBlank(node.getInstId())) {
                    instIds.add(node.getInstId());
                }
            }
            
            // Query institution information
            List<InstDO> insts = instRepository.findByInstIdIn(new ArrayList<>(instIds));
            Map<String, InstDO> instMap = insts.stream()
                    .collect(Collectors.toMap(InstDO::getInstId, inst -> inst));
            
            // Build node VOs
            List<Map<String, Object>> nodeVOs = new ArrayList<>();
            for (String nodeId : nodeIds) {
                NodeDO node = nodeMap.get(nodeId);
                if (node != null) {
                    Map<String, Object> nodeVO = new HashMap<>();
                    nodeVO.put(NODE_ID_FIELD, node.getNodeId());
                    nodeVO.put(NODE_NAME_FIELD, node.getName());
                    nodeVO.put(INST_ID_FIELD, node.getInstId());
                    nodeVOs.add(nodeVO);
                }
            }
            
            // Build institution VOs
            List<Map<String, Object>> instVOs = new ArrayList<>();
            for (String instId : instIds) {
                InstDO inst = instMap.get(instId);
                if (inst != null) {
                    Map<String, Object> instVO = new HashMap<>();
                    instVO.put(INST_ID_FIELD, inst.getInstId());
                    instVO.put(INST_NAME_FIELD, inst.getName());
                    instVOs.add(instVO);
                }
            }
            
            // Set initiator information
            commonInfo.setInitiatorNodeId(initiatorNodeId);
            if (StringUtils.isNotBlank(initiatorNodeId)) {
                NodeDO initiatorNode = nodeMap.get(initiatorNodeId);
                if (initiatorNode != null) {
                    // For PSI, use institution name as initiator name
                    String instId = initiatorNode.getInstId();
                    InstDO initiatorInst = instMap.get(instId);
                    if (initiatorInst != null) {
                        commonInfo.setInitiatorName(initiatorInst.getName());
                    } else {
                        commonInfo.setInitiatorName(initiatorNode.getName());
                    }
                }
            }
            
            commonInfo.setNodeVOs(nodeVOs);
            commonInfo.setInstVOs(instVOs);
            
        } catch (Exception e) {
            log.error("Failed to build common node inst info from nodeIds: {}, error: {}", nodeIds, e.getMessage(), e);
        }
        
        return commonInfo;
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
                .resultColumns(fiJob.getResultColumns())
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
}