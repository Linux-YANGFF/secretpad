package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.common.errorcode.*;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.UUIDUtils;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.model.ResultKind;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.common.util.DeploymentModeUtils;
import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.service.model.fi.*;
import org.secretflow.secretpad.service.model.data.DownloadInfo;
import org.secretflow.secretpad.service.util.NodeRouteValidationUtils;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.manager.integration.datatable.DatatableManager;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.secretflow.v1alpha1.kusciaapi.Serving;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.secretpad.service.log.ExternalLogService;
import jakarta.annotation.Resource;
import org.secretflow.secretpad.service.JobLogService;
import org.secretflow.secretpad.service.model.common.JobDetailLogVO;
import org.secretflow.secretpad.service.model.common.GetJobDetailLogRequest;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.fi.FiJobExecutor;
import org.secretflow.secretpad.service.model.fi.StopFiJobRequest;
import org.secretflow.secretpad.service.model.fi.RestartFiJobRequest;
import org.springframework.context.ApplicationEventPublisher;
import org.secretflow.secretpad.service.FiServingService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.stream.Collectors;
import java.time.LocalDateTime;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * FI联合预测任务服务实现类
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Service
public class FiProjectJobServiceImpl implements FiProjectJobService {

    private static final Logger LOGGER = LoggerFactory.getLogger(FiProjectJobServiceImpl.class);
    
    /** 任务不存在的错误码 */
    private static final int JOB_NOT_FOUND_CODE = 11202;
    
    /** 日期时间格式化器 */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    
    /** Idempotency protection for job creation operations */
    private final ConcurrentHashMap<String, AtomicBoolean> creatingJobs = new ConcurrentHashMap<>();

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectModelPackRepository projectModelPackRepository;

    @Autowired
    private FiProjectJobRepository fiProjectJobRepository;
    
    @Autowired
    private ProjectResultRepository projectResultRepository;
    
    // FiJobConfigRepository removed - using merged FiProjectJobDO instead
    
    @Autowired
    private ProjectJobLogService projectJobLogService;
    
    @Autowired
    private NodeRouteValidationUtils nodeRouteValidationUtils;
    
    @Autowired
    private ProjectDatatableRepository projectDatatableRepository;
    
    @Autowired
    private DatatableManager datatableManager;
    
    @Autowired
    private EnvService envService;

    @Autowired
    private FiJobExecutor fiJobExecutor;

    @Autowired
    private KusciaGrpcClientAdapter kusciaGrpcClientAdapter;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    @Autowired
    private ProjectModelServiceRepository projectModelServiceRepository;
    
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private NodeRepository nodeRepository;
    
    @Autowired
    private InstRepository instRepository;
    
    @Autowired
    private CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository;

    @Autowired
    private VoteRequestRepository voteRequestRepository;

    @Autowired
    private JobLogService jobLogService;

    @Value("${secretpad.data.dir-path:/app/data/}")
    private String storeDir;

    @Resource
    private ExternalLogService externalLogService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private FiServingService fiServingService;

    // New architecture components for enhanced stop functionality
    // CentralizedModeCoordinator removed - using database sync for status updates
    
    @Autowired(required = false)
    private org.secretflow.secretpad.service.fi.serving.ServingLifecycleService servingLifecycleService;
    
    @Autowired(required = false)
    private org.secretflow.secretpad.service.fi.kuscia.KusciaJobManager kusciaJobManager;
    
    @Autowired(required = false)
    private org.secretflow.secretpad.service.fi.lock.JobLockService jobLockService;

    /**
     * 创建FI联合预测任务
     * 
     * @param request 创建任务请求参数
     * @return 创建任务响应结果
     * @throws SecretpadException 当任务创建失败时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreateFiProjectJobVO createJob(CreateFiProjectJobRequest request) {
        // Generate unique key for idempotency protection
        String idempotencyKey = generateJobIdempotencyKey(request);
        
        // Check if job creation is already in progress
        AtomicBoolean isCreating = creatingJobs.computeIfAbsent(idempotencyKey, k -> new AtomicBoolean(false));
        if (!isCreating.compareAndSet(false, true)) {
            LOGGER.warn("Job creation already in progress for key: {}", idempotencyKey);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_CREATE_ERROR, "Job creation already in progress");
        }
        
        try {
            // Validate job creation requirements
            validateJobCreationRequirements(request);
            
            String jobId = UUIDUtils.random(8);
            Map<String, String> partiesMap = request.getParties().stream()
                    .collect(Collectors.toMap(
                        CreateFiProjectJobRequest.Party::getNodeId,
                        CreateFiProjectJobRequest.Party::getTableId
                    ));
            
            checkDataTable(request.getProjectId(), partiesMap);
            LOGGER.info("Starting to create FI job: projectId={}, name={}, jobId={}", 
                    request.getProjectId(), request.getName(), jobId);

            createAndSaveFiJob(jobId, request);
            projectJobLogService.addJobLog(
                ProjectJobLogService.LogLevel.INFO,
                jobId, 
                DatatableConstants.FI_PROJECT_ID,
                String.format("Created FI job, job name: %s", request.getName())
            );

            LOGGER.info("FI job created successfully: {}", jobId);
            return CreateFiProjectJobVO.builder()
                    .jobId(jobId)
                    .name(request.getName())
                    .status(CommonJobStatusEnum.PENDING_APPROVAL.name())
                    .build();
        } catch (Exception e) {
            LOGGER.error("Failed to create FI job: ", e);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_CREATE_ERROR, "Failed to create FI job: " + e.getMessage());
        } finally {
            // Clean up idempotency protection
            creatingJobs.remove(idempotencyKey);
        }
    }
    
    /**
     * Validate all job creation requirements in one method
     */
    private void validateJobCreationRequirements(CreateFiProjectJobRequest request) {
        // Check job existence
        if (fiProjectJobRepository.existsByUpk_ProjectIdAndName(request.getProjectId(), request.getName())) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NAME_DUPLICATE, 
                    "FI job with same name already exists: " + request.getName());
        }
        
        // Validate parties configuration
        if (request.getParties() == null || request.getParties().isEmpty()) {
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "Parties configuration cannot be empty");
        }
        
        if (request.getParties().size() < 2) {
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "Insufficient number of parties");
        }
        
        // Validate key columns for all parties
        request.getParties().forEach(party -> {
            if (party.getKeyColumns() == null || party.getKeyColumns().isEmpty()) {
                throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, 
                    "Key columns cannot be empty for party: " + party.getNodeId());
            }
        });
        
        // Validate JSON serialization
        try {
            objectMapper.writeValueAsString(request.getParties());
        } catch (Exception e) {
            LOGGER.error("Failed to serialize parties to JSON: {}", request.getParties(), e);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "Invalid parties format");
        }
        
        // Validate nodes, project, and model
        Set<String> nodeIds = request.getParties().stream()
                .map(CreateFiProjectJobRequest.Party::getNodeId)
                .collect(Collectors.toSet());
        
        nodeRouteValidationUtils.verifyNodeAndRouteHealthy(nodeIds);
        
        projectRepository.findById(request.getSourceProjectId())
                .orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, 
                        "Source project not found: " + request.getSourceProjectId()));

        projectModelPackRepository.findByModelId(request.getModelId())
                .orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_MODEL_NOT_EXISTS, 
                        "Model not found, model ID: " + request.getModelId()));
    }
    
    private String generateJobIdempotencyKey(CreateFiProjectJobRequest request) {
        return String.format("%s:%s", request.getProjectId(), request.getName());
    }
    
    /**
     * 创建FI任务实体对象
     * 
     * @param jobId 任务ID
     * @param request 创建任务请求
     * @return FI任务实体对象
     */
    private FiProjectJobDO createAndSaveFiJob(String jobId, CreateFiProjectJobRequest request) {
        try {
            final String partiesJson = objectMapper.writeValueAsString(request.getParties());
            final String receiverPartiesJson = objectMapper.writeValueAsString(request.getReceiverParties());
            final String resultColumnsJson = objectMapper.writeValueAsString(request.getResultColumns());
            final String partyConfigsJson = objectMapper.writeValueAsString(request.getPartyConfigs());
            FiProjectJobDO fiJob = FiProjectJobDO.builder()
                    .upk(new FiProjectJobDO.UPK(jobId, request.getProjectId()))
                    .name(request.getName())
                    .description(request.getDescription())
                    .status(CommonJobStatusEnum.PENDING_APPROVAL.name())
                    .parties(partiesJson)
                    .partyConfigs(partyConfigsJson)
                    .receiverParties(receiverPartiesJson)
                    .sourceProjectId(request.getSourceProjectId())
                    .modelId(request.getModelId())
                    .resultColumns(resultColumnsJson)
                    .ownerId(request.getOwnerId())
                    .build();
            
            fiProjectJobRepository.save(fiJob);
            LOGGER.debug("FI任务已保存: jobId={}, platformType={}", 
                    fiJob.getUpk().getJobId(), envService.getPlatformType());
            
            return fiJob;
        } catch (final Exception e) {
            LOGGER.error("Failed to create and save FI job: jobId={}", jobId, e);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_CREATE_ERROR, e.getMessage());
        }
    }
    
    /**
     * 检查数据表权限和有效性
     */
    private void checkDataTable(final String projectId, final Map<String, String> parties) {
        // 检查每个参与方的数据表是否在项目中授权
        for (Map.Entry<String, String> party : parties.entrySet()) {
            final String nodeId = party.getKey();
            final String tableId = party.getValue();
            
            List<ProjectDatatableDO> tables = projectDatatableRepository.findByDatableId(projectId, tableId);
            if (tables.isEmpty()) {
                throw SecretpadException.of(DatatableErrorCode.DATATABLE_NOT_AUTHORIZED, 
                String.format("数据表未在项目中授权: 项目=%s, 节点=%s, 数据表=%s", projectId, nodeId, tableId));
            }
        }
        
        // 检查是否有重复的数据表ID
        final Set<String> tableIds = new HashSet<>(parties.values());
        if (tableIds.size() < parties.size()) {
            throw SecretpadException.of(DatatableErrorCode.INVALID_DATA_TABLE_CONFIG, 
                "不能使用重复的数据表");
        }
    }

    @Override
    public FiJobListVO listFiJobs(final FiJobListRequest request) {
        // 获取当前用户信息
        final UserContextDTO user = UserContext.getUser();
        
        // 1. 获取所有未删除的任务
        final List<FiProjectJobDO> allJobDOs = fiProjectJobRepository.findAllByIsDeletedFalse();

        // 2. 根据用户类型、请求参数过滤任务
        final List<FiProjectJobDO> filteredJobs = allJobDOs.stream()
                .filter(job -> {
                    // 1. 任务名称过滤
                    if (StringUtils.isNotBlank(request.getTaskName())) {
                        if (job.getName() == null || !job.getName().toLowerCase().contains(request.getTaskName().toLowerCase())) {
                            return false;
                        }
                    }
                    
                    // 2. 状态过滤
                    if (StringUtils.isNotBlank(request.getStatus())) {
                        if (job.getStatus() == null || !job.getStatus().equals(request.getStatus())) {
                            return false;
                        }
                    }
                    
                    // 3. 使用任务中的parties信息进行过滤
                    if (StringUtils.isBlank(job.getParties())) {
                        return false;
                    }
                    
                    final List<String> nodeIds = job.getNodeIdsFromParties();
                    if (nodeIds.isEmpty()) {
                        return false;
                    }
                    
                    final String initiatorNodeId = job.getInitiatorNodeIdFromParties();
                    final String partnerNodeId = job.getPartnerNodeIdFromParties();
                    
                    // 4. Filter by initiator/partner role
                    if (request.getInitiator() == 1 && request.getPartner() == 0) {
                        // Show only tasks I initiated
                        return localNodeId.equals(initiatorNodeId);
                    } else if (request.getInitiator() == 0 && request.getPartner() == 1) {
                        // Show only tasks I was invited to
                        return partnerNodeId != null && localNodeId.equals(partnerNodeId);
                    } else {
                        // For edge node users, show only tasks related to this node
                        if (UserOwnerTypeEnum.EDGE.equals(user.getOwnerType())) {
                            return nodeIds.contains(localNodeId);
                        }
                        // Otherwise show all tasks
                        return true;
                    }
                })
                .collect(Collectors.toList());
        
        // 排序 - 按创建时间倒序
        filteredJobs.sort(Comparator.comparing(FiProjectJobDO::getGmtCreate).reversed());
        
        // 分页
        final int page = request.getPage();
        final int pageSize = request.getPageSize();
        final int startIndex = (page - 1) * pageSize;
        final int endIndex = Math.min(startIndex + pageSize, filteredJobs.size());
        
        final List<FiProjectJobDO> pagedJobs = startIndex < filteredJobs.size() 
            ? filteredJobs.subList(startIndex, endIndex) 
            : Collections.emptyList();
            
        // 获取数据表名称映射
        final Map<String, String> datatableNameMap = getDatatableNameMap(pagedJobs);
            
        // 获取所有需要的模型包信息
        final Map<String, ProjectModelPackDO> modelPackMap = getModelInfoMap(pagedJobs);
        
        // 获取所有服务信息
        final Map<String, ProjectModelServingDO> servingMap = getServingInfoMap(pagedJobs);
        
        // 转换为VO
        final List<FiJobListVO.FiJobItemVO> fiJobItemVOs = pagedJobs.stream()
                .map(job -> convertToJobItemVO(job, datatableNameMap, modelPackMap, servingMap))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        
        return FiJobListVO.builder()
                .fiJobs(fiJobItemVOs)
                .total(filteredJobs.size())
                .build();
    }

    @Override
    public FiJobStatusVO getFiJobStatus(FiJobStatusRequest request) {
        final List<String> jobIds = request.getJobIds();
        final List<FiJobStatusVO.TaskStatus> taskStatusList = new ArrayList<>();
        
        for (final String jobId : jobIds) {
            // 从数据库获取任务信息
            final Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findById(
                new FiProjectJobDO.UPK(jobId, DatatableConstants.FI_PROJECT_ID)
            );

            final String domainDataID = DatatableConstants.FI_RESULT_TABLE_PREFIX + jobId + DatatableConstants.FI_RESULT_TABLE_SUFFIX;

            if (jobOptional.isPresent()) {
                final FiProjectJobDO jobDO = jobOptional.get();
                final String status = jobDO.getStatus();
                
                // 判断单个任务是否完成
                final boolean finished = CommonJobStatusEnum.SUCCEED.name().equals(status) || 
                                   CommonJobStatusEnum.FAILED.name().equals(status) ||
                                   CommonJobStatusEnum.STOPPED.name().equals(status) ||
                                   CommonJobStatusEnum.CANCELED.name().equals(status);
                
                // 构建任务状态
                final FiJobStatusVO.TaskStatus taskStatus = FiJobStatusVO.TaskStatus.builder()
                        .taskId(DatatableConstants.FI_TASK_DATATABLE_NAME + jobId)
                        .jobId(jobId)
                        .status(status)
                        .progress(null)
                        .finished(finished)
                        .domainDataID(domainDataID)
                        .build();
                
                taskStatusList.add(taskStatus);
            } else {
                LOGGER.warn("任务不存在: jobId={}", jobId);
                // 对于不存在的任务，创建一个状态为"NOT_FOUND"的任务状态
                final FiJobStatusVO.TaskStatus taskStatus = FiJobStatusVO.TaskStatus.builder()
                        .taskId("")
                        .jobId(jobId)
                        .status(CommonJobStatusEnum.NOT_FOUND.name())
                        .progress(null)
                        .finished(true)
                        .domainDataID(domainDataID)
                        .build();
                
                taskStatusList.add(taskStatus);
            }
        }
        
        return FiJobStatusVO.builder()
                .taskStatusList(taskStatusList)
                .build();
    }


    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteFiJob(final DeleteFiJobRequest request) {
        final String jobId = request.getJobId();
        final String nodeId = request.getNodeId();
        LOGGER.info("请求删除联合预测任务: jobId={}, nodeId={}", jobId, nodeId);

        // 获取任务信息
        final Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);

        if (jobOptional.isEmpty()) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId);
        }

        final FiProjectJobDO jobDO = jobOptional.get();

        // 检查是否是发起方
        final String initiatorNodeId = jobDO.getInitiatorNodeIdFromParties();
        if (!initiatorNodeId.equals(nodeId)) {
            throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, "只有任务发起方才能删除任务");
        }

        try {
            // 1. 调用Kuscia API删除任务
            deleteKusciaJob(jobId);
            
            // 2. 更新任务删除状态
            jobDO.setIsDeleted(true);
            jobDO.setGmtModified(LocalDateTime.now());
            fiProjectJobRepository.save(jobDO);

            // 3. 任务配置已合并到FiProjectJobDO中，无需单独处理
            
            // 4. 删除ProjectModelServingDO数据
            projectModelServiceRepository.findById(jobId).ifPresent(serving -> {
                serving.setIsDeleted(true);
                serving.setGmtModified(LocalDateTime.now());
                projectModelServiceRepository.save(serving);
            });
            
            // 5. 删除相关任务日志
            projectJobLogService.deleteJobLogs(jobId);
            
            LOGGER.info("删除联合预测任务成功: jobId={}, nodeId={}", jobId, nodeId);
            
        } catch (final Exception e) {
            LOGGER.error("删除联合预测任务失败: jobId={}, nodeId={}, error={}", jobId, nodeId, e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_DELETE_ERROR, "删除联合预测任务失败: " + e.getMessage());
        }
    }

    /**
     * 取消联合预测任务
     * @param request 包含jobId和nodeId的请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelFiJob(final CancelFiJobRequest request) {
        final String jobId = request.getJobId();
        final String nodeId = request.getNodeId();
        
        LOGGER.info("请求取消联合预测任务: jobId={}, nodeId={}", jobId, nodeId);

        // 获取任务信息
        final Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (jobOptional.isEmpty()) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId);
        }
        final FiProjectJobDO job = jobOptional.get();

        // 检查权限
        checkCancelPermission(nodeId, job);
        
        // 检查任务状态
        checkJobStatus(job);
        
        try {
            // 如需要，取消Kuscia任务
            cancelKusciaJobIfNeeded(job);
            updateJobStatusToCanceled(job);
            
            final String jobName = job.getName();
            
            LOGGER.info("联合预测任务[{}]已成功取消", jobId);
            projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, job.getUpk().getProjectId(), "任务已成功取消");
            
        } catch (final Exception e) {
            handleCancelException(jobId, e);
        }
    }

    /**
     * 获取联合预测任务日志
     */
    @Override
    public List<FiJobLogVO> getFiJobLogs(GetFiJobLogsRequest request) {
        final String jobId = request.getJobId();
        
        // 验证联合预测任务是否存在
        final Optional<FiProjectJobDO> fiJobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (fiJobOpt.isEmpty()) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "联合预测任务不存在: " + jobId);
        }
        
        // 获取任务日志
        final List<CommonProjectJobTaskLogDO> logs = projectJobLogService.getJobLogs(jobId);
        
        // 转换为前端VO对象 - 处理时间格式
        return logs.stream()
                .map(log -> {
                    // 将数据库时间转换为Date对象
                    Date logTime = null;
                    if (log.getLogTime() != null) {
                        logTime = Date.from(((LocalDateTime)log.getLogTime()).atZone(ZoneId.systemDefault()).toInstant());
                    } else {
                        logTime = new Date();
                    }

                    return FiJobLogVO.builder()
                            .logLevel(log.getLogLevel()) 
                            .logTime(logTime)
                            .logMessage(log.getLogMessage())
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Override
    public DownloadInfo downloadFiResult(final DownloadFiResultRequest request) {
        final String jobId = request.getJobId();
        final String nodeId = request.getNodeId();
        final String domainDataId = request.getDomainDataId();

        // 1. 参数校验
        if (StringUtils.isAnyBlank(jobId, nodeId, domainDataId)) {
            throw SecretpadException.of(DataErrorCode.ILLEGAL_PARAMS_ERROR, "jobId, nodeId, and domainDataId cannot be blank");
        }
        // 简单的文件名校验，防止路径遍历
        relativeUriValidCheck(domainDataId);

        // 2. 构造节点数据基础路径 (恢复之前的拼接方式)
        // 确保 storeDir 以 '/' 结尾，nodeId 不以 '/' 开头
        final String baseDataPath = storeDir.endsWith(DatatableConstants.FILE_SEPARATOR) ? storeDir : storeDir + DatatableConstants.FILE_SEPARATOR;
        final String cleanNodeId = nodeId.startsWith(DatatableConstants.FILE_SEPARATOR) ? nodeId.substring(1) : nodeId;
        final String nodeDataPath = baseDataPath + cleanNodeId;

        // 3. 确定下载类型并构造文件名
        String fileName = domainDataId;
        
        // 4. 构造完整的文件路径 (使用 Paths.get 进行拼接)
        final Path filePath = Paths.get(nodeDataPath, fileName);
        final File file = filePath.toFile();
        LOGGER.info("准备下载联合预测文件: {}", filePath.toString());

        // 5. 检查文件是否存在且不是目录
        if (!file.exists() || file.isDirectory()) {
            LOGGER.error("联合预测文件不存在或为目录: {}", filePath.toString());
            throw SecretpadException.of(DataErrorCode.FILE_NOT_EXISTS_ERROR, filePath.toString());
        }

        final FiProjectJobDO job = fiProjectJobRepository.findByJobId(jobId).orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId)); 

        // 6. 创建文件输入流并返回 DownloadInfo
        try {
            final InputStream inputStream = new FileInputStream(file);
            return DownloadInfo.builder()
                    .fileName(file.getName())
                    .fileLength((int) file.length())
                    .inputStream(inputStream)
                    .build();
        } catch (final IOException e) {
            LOGGER.error("读取联合预测文件IO异常: {}", filePath.toString(), e);
            throw SecretpadException.of(DataErrorCode.FILE_NOT_EXISTS_ERROR, e.getMessage());
        }
    }
    
    /**
     * 获取数据表名称映射
     */
    private Map<String, String> getDatatableNameMap(List<FiProjectJobDO> jobs) {
        // 收集需要查询的数据表ID
        Set<DatatableDTO.NodeDatatableId> nodeDatatableIdsToFetch = new HashSet<>();
        
        for (FiProjectJobDO job : jobs) {
            if (!StringUtils.isEmpty(job.getParties())) {
                try {
                    // Parse parties JSON to extract table IDs
                    List<Map<String, Object>> parties = objectMapper.readValue(job.getParties(), 
                        new TypeReference<List<Map<String, Object>>>() {});
                    
                    for (Map<String, Object> party : parties) {
                        String tableId = (String) party.get("tableId");
                        if (!StringUtils.isEmpty(tableId)) {
                            nodeDatatableIdsToFetch.add(DatatableDTO.NodeDatatableId.from(localNodeId, tableId));
                        }
                    }
                } catch (JsonProcessingException e) {
                    LOGGER.warn("Failed to parse parties JSON for job {}: {}", job.getUpk().getJobId(), e.getMessage());
                }
            }
        }
        
        // 使用通用方法批量获取数据表名称映射
        return nodeDatatableIdsToFetch.isEmpty() 
            ? new HashMap<>() 
            : datatableManager.getDatatableNameMap(
                new ArrayList<>(nodeDatatableIdsToFetch),
                (currentNodeId, extra) -> currentNodeId
            );
    }
    
    /**
     * 获取模型信息映射
     */
    private Map<String, ProjectModelPackDO> getModelInfoMap(List<FiProjectJobDO> jobs) {
        // 收集需要查询的模型ID
        Set<String> modelIdsToFetch = new HashSet<>();
        
        for (FiProjectJobDO job : jobs) {
            if (!StringUtils.isEmpty(job.getModelId())) {
                modelIdsToFetch.add(job.getModelId());
            }
        }
        
        // 批量获取模型包信息
        Map<String, ProjectModelPackDO> modelPackMap = new HashMap<>();
        if (!modelIdsToFetch.isEmpty()) {
            for (String modelId : modelIdsToFetch) {
                projectModelPackRepository.findByModelId(modelId)
                    .ifPresent(model -> modelPackMap.put(modelId, model));
            }
        }
        
        return modelPackMap;
    }

    /**
     * 获取任务详细日志
     */
    @Override
    public JobDetailLogVO getJobDetailLog(final GetJobDetailLogRequest request) {
        return jobLogService.getJobDetailLog(request);
    }

    /**
     * Handle status notification from edge node
     * 
     * @param request status notification request from edge node
     * @return status notification response
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FiJobStatusNotificationResponse handleStatusNotification(FiJobStatusNotificationRequest request) {
        String errorMessage = null;
        FiProjectJobDO job = null;
        
        // Main processing block with unified error handling
        processNotification: {
            try {
                LOGGER.info("Received status notification from edge node: jobId={}, nodeId={}, status={}", 
                        request.getJobId(), request.getNodeId(), request.getStatus());
                
                // Validate request parameters
                if (StringUtils.isBlank(request.getJobId())) {
                    errorMessage = "Job ID cannot be empty";
                    break processNotification;
                }
                
                if (StringUtils.isBlank(request.getNodeId())) {
                    errorMessage = "Node ID cannot be empty";
                    break processNotification;
                }
                
                if (StringUtils.isBlank(request.getStatus())) {
                    errorMessage = "Status cannot be empty";
                    break processNotification;
                }
                
                // Find the job by job ID
                Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(request.getJobId());
                if (!jobOptional.isPresent()) {
                    LOGGER.warn("Job not found for status notification: jobId={}", request.getJobId());
                    errorMessage = "Job not found: " + request.getJobId();
                    break processNotification;
                }
                
                job = jobOptional.get();
                
                // Validate that the notification is from a valid node in the job
                if (!isValidNodeForJob(job, request.getNodeId())) {
                    LOGGER.warn("Invalid node for job status notification: jobId={}, nodeId={}", 
                            request.getJobId(), request.getNodeId());
                    errorMessage = "Invalid node for this job";
                    break processNotification;
                }
                
                // Update job status based on the notification
                CommonJobStatusEnum newStatus = parseJobStatus(request.getStatus());
                if (newStatus == null) {
                    LOGGER.warn("Invalid status in notification: status={}", request.getStatus());
                    errorMessage = "Invalid status: " + request.getStatus();
                    break processNotification;
                }
                
                // Update job status if it's different from current status
                if (!newStatus.name().equals(job.getStatus())) {
                    String oldStatus = job.getStatus();
                    job.setStatus(newStatus.name());
                    job.setGmtModified(LocalDateTime.now());
                    
                    // Add error message if status is FAILED
                    if (CommonJobStatusEnum.FAILED.equals(newStatus) && StringUtils.isNotBlank(request.getErrorMessage())) {
                        job.setErrMsg(request.getErrorMessage());
                    }
                    
                    // Set finished time for terminal states
                    if (CommonJobStatusEnum.SUCCEED.equals(newStatus) || CommonJobStatusEnum.FAILED.equals(newStatus)) {
                        job.setFinishedTime(LocalDateTime.now());
                    }
                    
                    fiProjectJobRepository.save(job);
                    
                    LOGGER.info("Job status updated successfully: jobId={}, oldStatus={}, newStatus={}", 
                            request.getJobId(), oldStatus, newStatus.name());
                    
                    // Cleanup serving resources immediately for terminal states
                    if (CommonJobStatusEnum.SUCCEED.equals(newStatus) || CommonJobStatusEnum.FAILED.equals(newStatus)) {
                        cleanupServingResourcesImmediately(request.getJobId());
                    }
                }

                if (CommonJobStatusEnum.SUCCEED.equals(newStatus) && envService.isCenter()) {
                    String resultFileName = DatatableConstants.generateFiResultFileName(job.getJobId());
                    String initiatorNodeId = job.getInitiatorNodeIdFromParties();

                    if (initiatorNodeId == null) {
                        initiatorNodeId = request.getNodeId();
                    }
                    
                    ProjectResultDO projectResult = ProjectResultDO.builder()
                            .upk(new ProjectResultDO.UPK(job.getProjectId(), ResultKind.FedTable, 
                                    initiatorNodeId, DatatableConstants.generateFiResultFileName(job.getJobId())))
                            .jobId(job.getJobId())
                            .taskId(job.getJobId())
                            .build();
                    
                    projectResultRepository.save(projectResult);
                    
                    LOGGER.info("Project result saved successfully for CENTER mode: projectId={}, jobId={}, nodeId={}, fileName={}", 
                            job.getProjectId(), job.getJobId(), initiatorNodeId, resultFileName);
                }
                
                return FiJobStatusNotificationResponse.success();
                
            } catch (Exception e) {
                LOGGER.error("Failed to handle status notification: jobId={}, nodeId={}, error={}", 
                        request.getJobId(), request.getNodeId(), e.getMessage(), e);
                errorMessage = "Failed to process status notification: " + e.getMessage();
                break processNotification;
            }
        }
        
        return handleNotificationError(job, request, errorMessage);
    }
    
    /**
     * Handle notification error with unified logic
     * 
     * @param job the job object (may be null if job not found)
     * @param request the original request
     * @param errorMessage the error message
     * @return error response
     */
    private FiJobStatusNotificationResponse handleNotificationError(FiProjectJobDO job, 
            FiJobStatusNotificationRequest request, String errorMessage) {
        try {
            if (job != null) {
                // Only update status if it's not already FAILED to avoid unnecessary updates
                String oldStatus = job.getStatus();
                job.setStatus(CommonJobStatusEnum.FAILED.name());
                job.setGmtModified(LocalDateTime.now());
                
                // Set error message from request or use the processing error message
                String jobErrorMessage = StringUtils.isNotBlank(request.getErrorMessage()) 
                        ? request.getErrorMessage() 
                        : errorMessage;
                job.setErrMsg(jobErrorMessage);
                fiProjectJobRepository.save(job);
                
                LOGGER.warn("Job status set to FAILED due to notification error: jobId={}, oldStatus={}, errorMessage={}", 
                        job.getJobId(), oldStatus, errorMessage);
            }
        } catch (Exception e) {
            LOGGER.error("Failed to update job status to FAILED: jobId={}, error={}", 
                    job != null ? job.getJobId() : "unknown", e.getMessage(), e);
        }
        
        return FiJobStatusNotificationResponse.error(errorMessage);
    }
    
    /**
     * Cleanup serving resources immediately after job completion
     * This method is called when a job reaches terminal state (SUCCEED/FAILED)
     * to immediately release serving resources instead of waiting for the scheduled cleanup task.
     * 
     * @param servingId serving ID (same as job ID)
     */
    private void cleanupServingResourcesImmediately(String servingId) {
        try {
            LOGGER.info("Cleaning up serving resources after job completion: servingId={}", servingId);
            
            // Check if serving exists before cleanup
            Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(servingId);
            if (servingOpt.isEmpty()) {
                LOGGER.debug("Serving not found, skip cleanup: servingId={}", servingId);
                return;
            }
            
            // Delete serving through FiServingService (handles both Kuscia and DB cleanup)
            fiServingService.deleteServing(servingId);
            
            LOGGER.info("Serving cleanup completed successfully after job completion: servingId={}", servingId);
            
        } catch (Exception e) {
            // Log error but don't fail the notification handling
            // The scheduled cleanup task (ServingResourceCleanupTask) will handle it as a backup
            LOGGER.warn("Failed to cleanup serving immediately (will be cleaned by scheduled task): servingId={}, error={}", 
                    servingId, e.getMessage());
        }
    }

    @Override
    public void executeRemotePrediction(FiExecutePredictionRequest request) {
        try {
            LOGGER.info("Received prediction execution request: jobId={}, stage={}", 
                    request.getJobId(), request.getStage());
            
            // Validate request
            if (!"PREDICTION_EXECUTE".equals(request.getStage())) {
                throw SecretpadException.of(FiErrorCode.FI_JOB_PARAM_ERROR, 
                        "Invalid stage: " + request.getStage());
            }
            
            // Find the job
            Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(request.getJobId());
            if (jobOptional.isEmpty()) {
                throw SecretpadException.of(FiErrorCode.FI_JOB_NOT_FOUND, 
                        "Job not found: " + request.getJobId());
            }
            
            FiProjectJobDO job = jobOptional.get();
            
            // Validate job status
            if (!CommonJobStatusEnum.RUNNING.name().equals(job.getStatus())) {
                LOGGER.warn("Job is not in RUNNING status: jobId={}, status={}", 
                        request.getJobId(), job.getStatus());
                // Don't throw exception, just log warning as job might be in different stage
            }
            
            // Execute prediction stage directly
            LOGGER.info("Executing prediction for job: {}", request.getJobId());
            
            // Update job status to indicate prediction execution started
            job.setStatus(CommonJobStatusEnum.RUNNING.name());
            job.setGmtModified(LocalDateTime.now());
            fiProjectJobRepository.save(job);
            
            // Execute prediction stage directly
            fiJobExecutor.execute(request.getJobId(), FiJobExecutor.ExecuteStage.PREDICTION_EXECUTE);
            
            LOGGER.info("Prediction execution completed successfully: jobId={}", request.getJobId());
            
        } catch (SecretpadException e) {
            LOGGER.error("Failed to execute remote prediction: jobId={}, error={}", 
                    request.getJobId(), e.getMessage(), e);
            throw e;
        } catch (Exception e) {
            LOGGER.error("Failed to execute remote prediction: jobId={}, error={}", 
                    request.getJobId(), e.getMessage(), e);
            throw SecretpadException.of(FiErrorCode.FI_PREDICTION_EXECUTION_FAILED, 
                    "Failed to execute remote prediction: " + e.getMessage());
        }
    }
    
    /**
     * Check if the node is valid for the given job
     * 
     * @param job FI project job
     * @param nodeId node ID to validate
     * @return true if node is valid for the job
     */
    private boolean isValidNodeForJob(FiProjectJobDO job, String nodeId) {
        try {
            if (StringUtils.isBlank(job.getParties())) {
                return false;
            }
            
            // Parse parties as JSON array instead of Map
            List<Map<String, Object>> parties = objectMapper.readValue(job.getParties(), 
                    new TypeReference<List<Map<String, Object>>>() {});
            
            // Check if nodeId exists in any party
            for (Map<String, Object> party : parties) {
                String partyNodeId = (String) party.get("nodeId");
                if (nodeId.equals(partyNodeId)) {
                    return true;
                }
            }
            
            return false;
        } catch (JsonProcessingException e) {
            LOGGER.error("Failed to parse parties JSON for job: jobId={}, error={}", 
                    job.getJobId(), e.getMessage());
            return false;
        }
    }
    
    /**
     * Parse job status string to CommonJobStatusEnum
     * 
     * @param statusString status string from notification
     * @return CommonJobStatusEnum or null if invalid
     */
    private CommonJobStatusEnum parseJobStatus(String statusString) {
        if (StringUtils.isBlank(statusString)) {
            LOGGER.warn("Invalid job status string: empty or null");
            return null;
        }
        
        try {
            // Handle legacy status mapping
            switch (statusString.toUpperCase()) {
                case "SUCCESS":
                    return CommonJobStatusEnum.SUCCEED;
                case "FAILED":
                    return CommonJobStatusEnum.FAILED;
                case "SUCCEED":
                    return CommonJobStatusEnum.SUCCEED;
                case "RUNNING":
                    return CommonJobStatusEnum.RUNNING;
                case "PENDING":
                    return CommonJobStatusEnum.PENDING_APPROVAL;
                default:
                    // Try direct enum parsing
                    return CommonJobStatusEnum.valueOf(statusString);
            }
        } catch (IllegalArgumentException e) {
            LOGGER.warn("Invalid job status string: {}", statusString);
            return null;
        }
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
     * 格式化JSON字符串，去除\n和多余空格
     * 
     * @param jsonStr 原始JSON字符串
     * @return 格式化后的JSON字符串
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

    private FiJobListVO.FiJobItemVO convertToJobItemVO(
            FiProjectJobDO job, 
            Map<String, String> datatableNameMap,
            Map<String, ProjectModelPackDO> modelPackMap,
            Map<String, ProjectModelServingDO> servingMap) {
        
        if (job == null) {
            return null;
        }
        
        final String jobId = job.getUpk().getJobId();
        
        String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        String partnerNodeId = job.getPartnerNodeIdFromParties();
        String initiatorTableId = job.getInitiatorTableIdFromParties();
        String partnerTableId = job.getPartnerTableIdFromParties();
        
        String initiatorDatatableName = datatableNameMap.getOrDefault(
                initiatorNodeId + ":" + initiatorTableId, initiatorTableId);
        String partnerDatatableName = datatableNameMap.getOrDefault(
                partnerNodeId + ":" + partnerTableId, partnerTableId);
        
        String modelName = "";
        Integer modelStats = 0;
        final ProjectModelPackDO modelPack = modelPackMap.get(job.getModelId());
        if (modelPack != null) {
            modelName = modelPack.getModelName();
            modelStats = modelPack.getModelStats();
        }
        
        // 获取服务信息
        String servingInputConfig = "";
        String projectId = "";
        List<Map<String, String>> partyEndpoints = new ArrayList<>();
        
        final ProjectModelServingDO serving = servingMap.get(jobId);
        if (serving != null) {
            servingInputConfig = formatJsonString(serving.getServingInputConfig());
            projectId = serving.getProjectId();
            
            if (serving.getPartyEndpoints() != null) {
                for (ProjectModelServingDO.PartyEndpoints endpoint : serving.getPartyEndpoints()) {
                    Map<String, String> endpointMap = new HashMap<>();
                    endpointMap.put("nodeId", endpoint.getNodeId());
                    endpointMap.put("endpoints", endpoint.getEndpoints());
                    partyEndpoints.add(endpointMap);
                }
            }
        }
        
        // 接收方列表
        List<String> receiverParties = new ArrayList<>();
        try {
            if (!StringUtils.isEmpty(job.getReceiverParties())) {
                receiverParties = objectMapper.readValue(job.getReceiverParties(), new TypeReference<List<String>>() {});
            }
        } catch (JsonProcessingException e) {
            LOGGER.error("解析接收方列表失败: {}", e.getMessage());
        }
        
        List<FiJobListVO.NodeVO> nodes = getNodeVOs(initiatorNodeId, partnerNodeId);
        List<FiJobListVO.InstVO> insts = getInstVOs(initiatorNodeId, partnerNodeId);

        Set<FiJobListVO.PartyVoteInfoVO> partyVoteInfos = getVoteInfo(jobId);

        final String[] sourceProjectNameArr = {""};
        if (!StringUtils.isEmpty(job.getSourceProjectId())) {
            projectRepository.findById(job.getSourceProjectId())
                .ifPresent(project -> sourceProjectNameArr[0] = project.getName());
        }
        final String sourceProjectName = sourceProjectNameArr[0];
        
        // 构建domainDataId
        String domainDataId = DatatableConstants.generateFiResultFileName(jobId);
        
        return FiJobListVO.FiJobItemVO.builder()
                .jobId(jobId)
                .jobName(job.getName())
                .description(job.getDescription())
                .status(job.getStatus())
                .createTime(job.getGmtCreate() != null ? job.getGmtCreate().format(DATE_TIME_FORMATTER) : "")
                .startTime(job.getStartTime() != null ? job.getStartTime().format(DATE_TIME_FORMATTER) : "")
                .finishedTime(job.getFinishedTime() != null ? job.getFinishedTime().format(DATE_TIME_FORMATTER) : "")
                .error(job.getErrMsg())
                .initiator(initiatorNodeId)
                .initiatorDatatableName(initiatorDatatableName)
                .partner(partnerNodeId)
                .partnerDatatableName(partnerDatatableName)
                .sourceProjectId(job.getSourceProjectId())
                .sourceProjectName(sourceProjectName)
                .modelId(job.getModelId())
                .resultColumns(job.getResultColumns())
                .partyConfig("")
                .modelName(modelName)
                .modelStats(modelStats)
                .servingId(jobId)
                .servingInputConfig(servingInputConfig)
                .projectId(projectId)
                .domainDataId(domainDataId)
                .partyEndpoints(partyEndpoints)
                .receiverParties(receiverParties)
                .nodes(nodes)
                .insts(insts)
                .partyVoteInfos(partyVoteInfos)
                .build();
    }
    
    /**
     * 获取节点信息列表
     */
    private List<FiJobListVO.NodeVO> getNodeVOs(String... nodeIds) {
        if (nodeIds == null || nodeIds.length == 0) {
            return Collections.emptyList();
        }
        
        List<FiJobListVO.NodeVO> result = new ArrayList<>();
        Set<String> uniqueNodeIds = new HashSet<>(Arrays.asList(nodeIds));
        
        // 查询所有相关节点信息
        for (String nodeId : uniqueNodeIds) {
            if (StringUtils.isEmpty(nodeId)) {
                continue;
            }
            
            final NodeDO nodeDO = nodeRepository.findByNodeId(nodeId);
            if (nodeDO != null) {
                FiJobListVO.NodeVO nodeVO = FiJobListVO.NodeVO.builder()
                        .nodeId(nodeDO.getNodeId())
                        .nodeName(nodeDO.getName())
                        .nodeType(nodeDO.getType())
                        .datatables(Collections.emptyList()) // 暂不填充数据表信息
                        .build();
                result.add(nodeVO);
            } else {
                // 节点不存在，但仍然需要添加基本信息
                FiJobListVO.NodeVO nodeVO = FiJobListVO.NodeVO.builder()
                        .nodeId(nodeId)
                        .nodeName(nodeId)
                        .nodeType(null)
                        .datatables(Collections.emptyList())
                        .build();
                result.add(nodeVO);
            }
        }
        
        return result;
    }
    
    /**
     * 获取机构信息列表
     */
    private List<FiJobListVO.InstVO> getInstVOs(String... nodeIds) {
        if (nodeIds == null || nodeIds.length == 0) {
            return Collections.emptyList();
        }
        
        List<FiJobListVO.InstVO> result = new ArrayList<>();
        Set<String> uniqueNodeIds = new HashSet<>(Arrays.asList(nodeIds));
        Map<String, String> nodeToInstMap = new HashMap<>();
        
        // 查询所有相关节点信息，获取机构ID
        for (String nodeId : uniqueNodeIds) {
            if (StringUtils.isEmpty(nodeId)) {
                continue;
            }
            
            final NodeDO nodeDO = nodeRepository.findByNodeId(nodeId);
            if (nodeDO != null && !StringUtils.isEmpty(nodeDO.getInstId())) {
                nodeToInstMap.put(nodeId, nodeDO.getInstId());
            }
        }
        
        // 查询所有相关机构信息
        Set<String> instIds = new HashSet<>(nodeToInstMap.values());
        for (String instId : instIds) {
            if (StringUtils.isEmpty(instId)) {
                continue;
            }
            
            // Check deployment mode and handle institution information accordingly
            if (PlatformTypeEnum.CENTER.name().equals(platformType) || PlatformTypeEnum.EDGE.name().equals(platformType)) {
                // For center/edge deployment, institution info is empty, use instId as name
                FiJobListVO.InstVO instVO = FiJobListVO.InstVO.builder()
                        .instId(instId)
                        .instName("")
                        .build();
                result.add(instVO);
                LOGGER.debug("Center/Edge deployment mode: using empty inst name for instId={}", instId);
            } else {
                // For P2P deployment, query institution info normally
                final InstDO instDO = instRepository.findByInstId(instId);
                if (instDO != null) {
                    FiJobListVO.InstVO instVO = FiJobListVO.InstVO.builder()
                            .instId(instDO.getInstId())
                            .instName(instDO.getName())
                            .build();
                    result.add(instVO);
                } else {
                    // 机构不存在，但仍然需要添加基本信息
                    FiJobListVO.InstVO instVO = FiJobListVO.InstVO.builder()
                            .instId(instId)
                            .instName(instId)
                            .build();
                    result.add(instVO);
                }
            }
        }
        
        return result;
    }
    
    /**
     * 获取投票信息
     */
    private Set<FiJobListVO.PartyVoteInfoVO> getVoteInfo(String jobId) {
        Set<FiJobListVO.PartyVoteInfoVO> result = new HashSet<>();
        try {
            String voteId = null;
            
            // 通过CommonProjectApprovalConfig查询投票ID
            final List<CommonProjectApprovalConfigDO> configList = commonProjectApprovalConfigRepository.findByJobId(jobId);
            if (configList.size() > 0) {
                voteId = configList.get(0).getVoteId();
                
                // 获取投票详情
                final Optional<VoteRequestDO> voteRequestOpt = voteRequestRepository.findById(voteId);
                if (voteRequestOpt.isPresent()) {
                    final VoteRequestDO voteRequestDO = voteRequestOpt.get();
                    final Set<VoteRequestDO.PartyVoteInfo> partyVoteInfoSet = voteRequestDO.getPartyVoteInfos();
                    
                    // 转换投票信息
                    if (partyVoteInfoSet != null) {
                        for (final VoteRequestDO.PartyVoteInfo info : partyVoteInfoSet) {
                            final List<InstDO> insts = instRepository.findByInstIdIn(Collections.singletonList(info.getPartyId()));
                            final Map<String, InstDO> instMap = insts.stream()
                                    .collect(Collectors.toMap(InstDO::getInstId, inst -> inst));
                            final String partyName = instMap.get(info.getPartyId()).getName();


                            FiJobListVO.PartyVoteInfoVO voteInfo = FiJobListVO.PartyVoteInfoVO.builder()
                                .partyId(info.getPartyId())
                                .partyName(partyName)
                                .action(info.getAction())
                                .reason(info.getReason())
                                .build();
                            result.add(voteInfo);
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.error("获取投票信息失败: {}", e.getMessage());
        }
        
        return result;
    }

    /**
     * 调用Kuscia API删除任务
     * @param jobId 任务ID
     */
    private void deleteKusciaJob(final String jobId) {
        try {
            Job.QueryJobRequest queryRequest = Job.QueryJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
                
            Job.QueryJobResponse queryResponse = kusciaGrpcClientAdapter.queryJob(queryRequest);
            if (queryResponse.getStatus().getCode() == JOB_NOT_FOUND_CODE) {
                return;
            }

            final Job.DeleteJobRequest deleteRequest = Job.DeleteJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
            
            final Job.DeleteJobResponse response = kusciaGrpcClientAdapter.deleteJob(deleteRequest);
            
            if (response.getStatus().getCode() != 0) {
                LOGGER.warn("Kuscia删除任务失败: jobId={}, code={}, message={}", 
                    jobId, response.getStatus().getCode(), response.getStatus().getMessage());
            } else {
                LOGGER.info("Kuscia成功删除任务: jobId={}", jobId);
            }
        } catch (final Exception e) {
            LOGGER.warn("调用Kuscia API异常: jobId={}, error={}", jobId, e.getMessage(), e);
        }
    }

    /**
     * 检查取消权限
     * @param requestNodeId 请求节点ID
     * @param job 任务信息
     */
    private void checkCancelPermission(final String requestNodeId, final FiProjectJobDO job) {
        final String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        
        // 根据部署模式判断权限
        if (!hasJobOperationPermission(requestNodeId, initiatorNodeId)) {
            LOGGER.warn("节点[{}]无权取消任务[{}]，发起方[{}]，平台类型[{}]", 
                    requestNodeId, job.getJobId(), initiatorNodeId, platformType);
            throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, "无权操作该任务");
        }
    }
    
    /**
     * 根据部署模式判断是否有任务操作权限
     * @param requestNodeId 请求节点ID
     * @param initiatorNodeId 发起方节点ID
     * @return 是否有权限
     */
    private boolean hasJobOperationPermission(final String requestNodeId, final String initiatorNodeId) {
        return DeploymentModeUtils.hasJobOperationPermission(PlatformTypeEnum.valueOf(platformType), requestNodeId, initiatorNodeId);
    }

    /**
     * 检查任务状态是否允许取消
     * @param job 任务对象
     */
    private void checkJobStatus(final FiProjectJobDO job) {
        final String currentStatus = job.getStatus();
        final String jobId = job.getUpk().getJobId();
        
        // 检查任务是否已处于终态
        if (CommonJobStatusEnum.SUCCEED.name().equals(currentStatus) || 
            CommonJobStatusEnum.FAILED.name().equals(currentStatus) || 
            CommonJobStatusEnum.CANCELED.name().equals(currentStatus) ||
            CommonJobStatusEnum.STOPPED.name().equals(currentStatus) ||
            CommonJobStatusEnum.REJECTED.name().equals(currentStatus)) {
            
            LOGGER.warn("任务[{}]已处于终态[{}]，无法取消", jobId, currentStatus);
            throw SecretpadException.of(JobErrorCode.JOB_STATUS_ERROR, 
                String.format("任务已处于[%s]状态，无法取消", currentStatus));
        }
        
        // 检查是否已经进入预测阶段
        if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(currentStatus)) {
            LOGGER.warn("任务[{}]已进入预测阶段，无法取消", jobId);
            throw SecretpadException.of(JobErrorCode.JOB_STATUS_ERROR, 
                "任务已进入预测阶段，无法取消");
        }
    }

    /**
     * 如果需要，取消Kuscia任务
     * @param job 任务对象
     */
    private void cancelKusciaJobIfNeeded(final FiProjectJobDO job) {
        final String currentStatus = job.getStatus();
        final String jobId = job.getUpk().getJobId();
        
        // 如果任务正在运行或已审批，需要调用Kuscia API取消底层任务
        if (CommonJobStatusEnum.RUNNING.name().equals(currentStatus) ||
            CommonJobStatusEnum.APPROVE.name().equals(currentStatus) ||
            CommonJobStatusEnum.CREATED.name().equals(currentStatus) ||
            CommonJobStatusEnum.PENDING.name().equals(currentStatus)) {
            
            LOGGER.info("任务[{}]状态为[{}]，开始调用Kuscia API取消任务", jobId, currentStatus);
            
            // 构建取消请求
            final Job.CancelJobRequest cancelRequest = Job.CancelJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
            
            // 调用Kuscia API取消任务
            final Job.CancelJobResponse response = kusciaGrpcClientAdapter.cancelJob(cancelRequest);
            
            // 检查取消结果
            if (response.getStatus().getCode() != 0) {
                // 任务不存在，可能是尚未提交到Kuscia，或已经被清理，直接跳过
                if (response.getStatus().getCode() == JOB_NOT_FOUND_CODE) {
                    LOGGER.warn("Kuscia任务[{}]不存在，跳过取消", jobId);
                    return;
                }
                
                LOGGER.error("Kuscia取消任务[{}]失败: code={}, message={}", 
                    jobId, response.getStatus().getCode(), response.getStatus().getMessage());
                
                // 严格保证一致性，如果Kuscia取消失败，直接抛出异常，中断后续操作
                throw SecretpadException.of(JobErrorCode.JOB_CANCEL_ERROR, 
                    "Kuscia取消任务失败: " + response.getStatus().getMessage() + 
                    "，状态保持不变，等待Kuscia状态同步更新");
            }
            
            LOGGER.info("Kuscia成功取消任务[{}]", jobId);
        }
    }

    /**
     * 更新任务状态为已取消
     * @param job 任务对象
     */
    private void updateJobStatusToCanceled(final FiProjectJobDO job) {
        job.setStatus(CommonJobStatusEnum.CANCELED.name());
        job.setGmtModified(LocalDateTime.now());
        fiProjectJobRepository.save(job);
    }

    /**
     * 根据部署模式获取初始任务状态
     * @return 初始任务状态
     */
    private String getInitialJobStatus() {
        return DeploymentModeUtils.getInitialJobStatus(PlatformTypeEnum.valueOf(platformType));
    }

    /**
     * 处理取消任务过程中的异常
     * @param jobId 任务ID
     * @param e 捕获的异常
     */
    private void handleCancelException(final String jobId, final Exception e) {
        LOGGER.error("取消联合预测任务[{}]失败", jobId, e);
        
        // 对于Kuscia API调用失败以外的其他异常，使用通用错误码
        if (!(e instanceof SecretpadException)) {
            throw SecretpadException.of(JobErrorCode.JOB_CANCEL_ERROR, "取消联合预测任务失败: " + e.getMessage());
        }
        
        throw (SecretpadException) e;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void stopFiJob(StopFiJobRequest request) {
        String jobId = request.getJobId();
        String nodeId = request.getNodeId();
        
        LOGGER.info("Received stop request for FI job: jobId={}, nodeId={}", jobId, nodeId);
        
        Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (!jobOptional.isPresent()) {
            throw SecretpadException.of(FiErrorCode.FI_JOB_NOT_FOUND, "Job not found: " + jobId);
        }
        
        FiProjectJobDO job = jobOptional.get();
        String currentStatus = job.getStatus();
        
        // Check node permission
        checkOperationPermission(nodeId, job);
        
        // Check if job is in terminal status (already stopped/completed/failed)
        if (isTerminalStatus(currentStatus)) {
            LOGGER.info("Job already in terminal state, no action needed: jobId={}, status={}", 
                    jobId, currentStatus);
            return;
        }
        
        // Check if job status is stoppable
        if (!isStoppableStatus(currentStatus)) {
            LOGGER.warn("Job status [{}] is not stoppable: jobId={}", currentStatus, jobId);
            throw SecretpadException.of(FiErrorCode.FI_JOB_STATUS_NOT_SUPPORT, 
                    "Job status [" + currentStatus + "] is not stoppable");
        }
        
        LOGGER.info("Processing stop request: jobId={}, currentStatus={}", jobId, currentStatus);
        
        // Use distributed lock to prevent concurrent stop operations
        if (jobLockService != null) {
            jobLockService.executeWithLock(jobId, () -> executeStopJob(jobId, job, currentStatus));
        } else {
            executeStopJob(jobId, job, currentStatus);
        }
    }
    
    /**
     * Execute the actual stop job logic with appropriate cleanup based on current status
     * This method is called within a distributed lock to ensure thread safety
     * 
     * @param jobId job ID
     * @param job job entity
     * @param currentStatus current job status
     */
    private void executeStopJob(String jobId, FiProjectJobDO job, String currentStatus) {
        try {
            LOGGER.info("Executing stop for job: jobId={}, status={}", jobId, currentStatus);
            
            // Simplified stop logic with only necessary statuses
            switch (currentStatus) {
                case "PENDING_APPROVAL":
                case "APPROVED":
                    // Job hasn't started execution, simple status update
                    handlePreExecutionJobStop(jobId, job);
                    break;
                    
                case "RUNNING":
                    // PSI stage is running, need to stop Kuscia job
                    handleRunningJobStop(jobId, job);
                    break;
                    
                case "FI_PSI_COMPLETED":
                    // PSI completed, may be preparing serving creation
                    handlePsiCompletedJobStop(jobId, job);
                    break;
                    
                case "FI_SERVING_READY":
                    // Serving ready, need to cleanup serving resources
                    handleServingReadyJobStop(jobId, job);
                    break;
                    
                case "PREDICTING":
                    // Prediction execution in progress
                    handlePredictingJobStop(jobId, job);
                    break;
                    
                default:
                    // For any other non-terminal status, perform general stop
                    LOGGER.warn("Unexpected status encountered during stop: jobId={}, status={}", 
                            jobId, currentStatus);
                    handleGeneralJobStop(jobId, job);
                    break;
            }
            
            LOGGER.info("Successfully stopped job: jobId={}, fromStatus={}", jobId, currentStatus);
            
        } catch (Exception e) {
            LOGGER.error("Failed to stop job: jobId={}, status={}, error={}", 
                    jobId, currentStatus, e.getMessage(), e);
            throw SecretpadException.of(FiErrorCode.FI_TASK_CANCELLED, e,
                    "Failed to stop job: " + e.getMessage());
        }
    }
    
    /**
     * Check if the requesting node has permission to stop the job
     * 
     * @param requestNodeId requesting node ID
     * @param job FI job data object
     */
    private void checkOperationPermission(final String requestNodeId, final FiProjectJobDO job) {
        final String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        
        // Check permission based on deployment mode
        if (!hasJobOperationPermission(requestNodeId, initiatorNodeId) && !requestNodeId.equals("kuscia-system")) {
            LOGGER.warn("Node [{}] has no permission to stop job [{}], initiator [{}], platform type [{}]", 
                    requestNodeId, job.getJobId(), initiatorNodeId, platformType);
            throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, "No permission to operate this job");
        }
    }
    
    
    /**
     * Check if the job status is stoppable
     * Enhanced to support stopping at any non-terminal stage
     * 
     * @param status job status
     * @return true if status is stoppable (any non-terminal status)
     */
    private boolean isStoppableStatus(String status) {
        // All non-terminal statuses are stoppable
        return !isTerminalStatus(status);
    }
    
    /**
     * Handle stopping a job that hasn't started execution yet (PENDING_APPROVAL, APPROVED)
     * Simply update the status to STOPPED
     * 
     * @param jobId job ID
     * @param job job data object
     */
    private void handlePreExecutionJobStop(String jobId, FiProjectJobDO job) {
        LOGGER.info("Stopping pre-execution job: jobId={}, status={}", jobId, job.getStatus());
        
        String oldStatus = job.getStatus();
        updateJobStatusToStopped(job);
        
        // Publish status change event
        FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
                job, oldStatus, CommonJobStatusEnum.STOPPED.name(), 
                "Job stopped before execution started");
        eventPublisher.publishEvent(event);
        
        LOGGER.info("Pre-execution job stopped successfully: jobId={}", jobId);
    }
    
    /**
     * Handle stopping a running job (PSI stage)
     * Stop the Kuscia PSI job and cleanup resources
     * 
     * @param jobId job ID
     * @param job job data object
     */
    private void handleRunningJobStop(String jobId, FiProjectJobDO job) {
        LOGGER.info("Stopping running job (PSI stage): jobId={}", jobId);
        
        // Stop Kuscia job if it's running
        stopKusciaJobSafely(jobId);
        
        // Perform general cleanup
        handleGeneralJobStop(jobId, job);
    }
    
    /**
     * Safely stop Kuscia job with error handling
     * 
     * @param jobId job ID
     */
    private void stopKusciaJobSafely(String jobId) {
        try {
            if (kusciaJobManager != null) {
                kusciaJobManager.stop(jobId);
                LOGGER.info("Kuscia job stopped via KusciaJobManager: jobId={}", jobId);
            } else {
                // Fallback to direct GRPC call
                Job.StopJobRequest stopRequest = Job.StopJobRequest.newBuilder()
                        .setJobId(jobId)
                        .build();
                kusciaGrpcClientAdapter.stopJob(stopRequest);
                LOGGER.info("Kuscia job stopped via GRPC: jobId={}", jobId);
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to stop Kuscia job (non-fatal): jobId={}, error={}", 
                    jobId, e.getMessage());
            // Don't throw exception - continue with other cleanup
        }
    }
    
    /**
     * Handle stopping a job that completed PSI phase
     * May need to cleanup serving resources if serving creation was initiated
     * 
     * @param jobId job ID
     * @param job job data object
     */
    private void handlePsiCompletedJobStop(String jobId, FiProjectJobDO job) {
        LOGGER.info("Stopping PSI completed job: jobId={}", jobId);
        
        // PSI phase completed, may be creating serving, need to cleanup serving resources
        cleanupServingResourcesWithLifecycleService(jobId);
        
        String oldStatus = job.getStatus();
        updateJobStatusToStopped(job);
        
        FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
                job, oldStatus, CommonJobStatusEnum.STOPPED.name(), 
                "Job stopped after PSI completion with serving cleanup");
        eventPublisher.publishEvent(event);
        
        LOGGER.info("PSI completed job stopped with cleanup: jobId={}", jobId);
    }
    
    /**
     * Handle stopping a job during serving creation
     * Stop serving creation process and cleanup resources
     * 
     * @param jobId job ID
     * @param job job data object
     */
    /**
     * Handle stopping a job when serving is ready
     * Stop prediction monitoring (if in centralized mode) and cleanup serving
     * 
     * @param jobId job ID
     * @param job job data object
     */
    private void handleServingReadyJobStop(String jobId, FiProjectJobDO job) {
        LOGGER.info("Stopping serving ready job: jobId={}", jobId);
        
        // Stop prediction monitoring if in centralized mode
        stopPredictionMonitoringSafely(jobId);
        
        // Cleanup serving resources
        cleanupServingResourcesWithLifecycleService(jobId);
        
        String oldStatus = job.getStatus();
        updateJobStatusToStopped(job);
        
        FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
                job, oldStatus, CommonJobStatusEnum.STOPPED.name(), 
                "Job stopped with serving cleanup and monitoring termination");
        eventPublisher.publishEvent(event);
        
        LOGGER.info("Serving ready job stopped with full cleanup: jobId={}", jobId);
    }
    
    /**
     * Handle stopping a job during prediction execution
     * Stop prediction monitoring and cleanup serving resources
     * 
     * @param jobId job ID
     * @param job job data object
     */
    private void handlePredictingJobStop(String jobId, FiProjectJobDO job) {
        LOGGER.info("Stopping predicting job: jobId={}", jobId);
        
        // Stop prediction monitoring
        stopPredictionMonitoringSafely(jobId);
        
        // Cleanup serving resources
        cleanupServingResourcesWithLifecycleService(jobId);
        
        String oldStatus = job.getStatus();
        updateJobStatusToStopped(job);
        
        FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
                job, oldStatus, CommonJobStatusEnum.STOPPED.name(), 
                "Job stopped during prediction with full cleanup");
        eventPublisher.publishEvent(event);
        
        LOGGER.info("Predicting job stopped with full cleanup: jobId={}", jobId);
    }
    
    /**
     * Safely stop prediction monitoring in centralized mode
     * 
     * @param jobId job ID
     */
    private void stopPredictionMonitoringSafely(String jobId) {
        // Prediction monitoring removed - status updates are now handled via database sync
        LOGGER.debug("Status updates will be synced via database for jobId: {}", jobId);
    }
    
    /**
     * Cleanup serving resources using the lifecycle service
     * This provides better integration with the new architecture
     * 
     * @param jobId job ID
     */
    private void cleanupServingResourcesWithLifecycleService(String jobId) {
        try {
            if (servingLifecycleService != null) {
                // Use new architecture service for serving cleanup
                servingLifecycleService.deleteServing(jobId);
                LOGGER.info("Serving resources cleaned up via lifecycle service: jobId={}", jobId);
            } else {
                // Fallback to legacy cleanup method
                LOGGER.debug("ServingLifecycleService not available, using legacy cleanup: jobId={}", 
                        jobId);
                cleanupServingResourcesIfExists(jobId);
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to cleanup serving resources (non-fatal): jobId={}, error={}", 
                    jobId, e.getMessage());
            // Don't throw exception - this is cleanup, not critical
        }
    }
    
    /**
     * Handle general job stop operations
     * Performs comprehensive cleanup for any stage
     * 
     * @param jobId job ID
     * @param job job data object
     */
    private void handleGeneralJobStop(String jobId, FiProjectJobDO job) {
        LOGGER.info("Performing general job stop: jobId={}, status={}", jobId, job.getStatus());
        
        // Stop prediction monitoring if active
        stopPredictionMonitoringSafely(jobId);
        
        // Update job status
        String oldStatus = job.getStatus();
        updateJobStatusToStopped(job);
        
        // Publish status change event
        FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
                job, oldStatus, CommonJobStatusEnum.STOPPED.name(), 
                "Job stopped by user request");
        eventPublisher.publishEvent(event);
        
        LOGGER.info("Job stopped successfully: jobId={}, fromStatus={}", jobId, oldStatus);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void restartFiJob(RestartFiJobRequest request) {
        String jobId = request.getJobId();
        String nodeId = request.getNodeId();
        
        Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
        if (!jobOptional.isPresent()) {
            throw SecretpadException.of(FiErrorCode.FI_JOB_NOT_FOUND, "Job not found: " + jobId);
        }
        
        FiProjectJobDO job = jobOptional.get();
        checkOperationPermission(nodeId, job);
        job.setStatus(CommonJobStatusEnum.RUNNING.name());
        job.setGmtModified(LocalDateTime.now());
        fiProjectJobRepository.save(job);
        fiJobExecutor.execute(job.getJobId(), FiJobExecutor.ExecuteStage.PSI);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void rerunFiJob(CreateFiProjectJobRequest request) {
        String nodeId = request.getOwnerId();
        
        Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByProjectIdAndName(
                request.getProjectId(), request.getName());
        if (!jobOptional.isPresent()) {
            throw SecretpadException.of(FiErrorCode.FI_JOB_NOT_FOUND, 
                    "Job not found: projectId=" + request.getProjectId() + ", name=" + request.getName());
        }
        
        FiProjectJobDO existingJob = jobOptional.get();
        checkOperationPermission(nodeId, existingJob);
        validateRerunParameters(request, existingJob);
        
        String jobId = existingJob.getJobId();
        deleteKusciaJob(jobId);
        deleteKusciaServingIfExists(jobId);
        projectJobLogService.deleteJobLogs(jobId);
        if (ObjectUtils.isNotEmpty(request.getRerunFlag())) {
            existingJob.setRerunFlag(request.getRerunFlag());
        }
        
        existingJob.setStatus(CommonJobStatusEnum.RUNNING.name());
        existingJob.setGmtModified(LocalDateTime.now());
        existingJob.setFinishedTime(null);
        fiProjectJobRepository.save(existingJob);
        
        fiJobExecutor.execute(jobId, FiJobExecutor.ExecuteStage.PSI);
    }

    private void validateRerunParameters(CreateFiProjectJobRequest request, FiProjectJobDO existingJob) {
        if (!request.getProjectId().equals(existingJob.getProjectId())) {
            throw SecretpadException.of(FiErrorCode.FI_JOB_PARAM_ERROR, "ProjectId mismatch");
        }
        if (!request.getOwnerId().equals(existingJob.getOwnerId()) && !request.getOwnerId().equals("kuscia-system")) {
            throw SecretpadException.of(FiErrorCode.FI_JOB_PARAM_ERROR, "OwnerId mismatch");
        }
        if (!request.getName().equals(existingJob.getName())) {
            throw SecretpadException.of(FiErrorCode.FI_JOB_PARAM_ERROR, "Job name mismatch");
        }
    }

    private void deleteKusciaServingIfExists(String jobId) {
        try {
            Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(jobId);
            if (servingOpt.isPresent()) {
                ProjectModelServingDO serving = servingOpt.get();
                try {
                    kusciaGrpcClientAdapter.deleteServing(Serving.DeleteServingRequest.newBuilder()
                            .setServingId(serving.getServingId())
                            .build());
                    projectModelServiceRepository.delete(serving);
                } catch (Exception e) {
                    LOGGER.warn("Failed to delete kuscia serving for job {}: {}", jobId, e.getMessage());
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Error during kuscia serving deletion for job {}: {}", jobId, e.getMessage());
        }
    }

    private boolean isTerminalStatus(String status) {
        return CommonJobStatusEnum.SUCCEED.name().equals(status) ||
               CommonJobStatusEnum.FAILED.name().equals(status) ||
               CommonJobStatusEnum.STOPPED.name().equals(status) ||
               CommonJobStatusEnum.CANCELED.name().equals(status);
    }

    /**
     * 检查相对URI的有效性
     */
    private void relativeUriValidCheck(final String relativeUri) {
        if (relativeUri == null || "".equals(relativeUri)) {
            throw SecretpadException.of(DataErrorCode.ILLEGAL_PARAMS_ERROR,
                    "relative uri is empty!"
            );
        }
        // 检查是否包含路径分隔符，防止传入类似 "subdir/../file" 的情况
        if (relativeUri.contains("/") || relativeUri.contains("\\")) {
             throw SecretpadException.of(
                    DataErrorCode.ILLEGAL_PARAMS_ERROR,
                    "relative uri " +
                            relativeUri +
                            " contains invalid path separator character"
            );
        }
        if (relativeUri.contains("..")) {
            throw SecretpadException.of(
                    DataErrorCode.ILLEGAL_PARAMS_ERROR,
                    "relative uri " +
                            relativeUri +
                            " contains invalid character .."
            );
        }
    }


    /**
     * Update job status to stopped
     * CRITICAL: Must set finishedTime to prevent job from being recovered/restarted
     * 
     * @param job job object
     */
    private void updateJobStatusToStopped(final FiProjectJobDO job) {
        job.setStatus(CommonJobStatusEnum.STOPPED.name());
        job.setFinishedTime(LocalDateTime.now());  // CRITICAL: Mark as finished
        job.setGmtModified(LocalDateTime.now());
        fiProjectJobRepository.save(job);
    }

    /**
     * Cleanup serving resources if they exist for the given job
     * @param jobId job ID
     */
    private void cleanupServingResourcesIfExists(String jobId) {
        try {
            // Check if serving exists for this job by using servingId (which is the same as jobId)
            Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(jobId);
            if (servingOpt.isPresent()) {
                ProjectModelServingDO serving = servingOpt.get();
                LOGGER.info("Found serving for job {}, attempting cleanup: servingId={}", jobId, serving.getServingId());
                
                try {
                    // Delete serving from database
                    projectModelServiceRepository.delete(serving);
                    LOGGER.info("Serving cleanup completed for job {}: servingId={}", jobId, serving.getServingId());
                } catch (Exception e) {
                    LOGGER.warn("Failed to cleanup serving for job {}: servingId={}, error={}", 
                            jobId, serving.getServingId(), e.getMessage());
                }
            } else {
                LOGGER.debug("No serving found for job {}, no cleanup needed", jobId);
            }
        } catch (Exception e) {
            LOGGER.warn("Error during serving cleanup check for job {}: {}", jobId, e.getMessage());
        }
    }
}