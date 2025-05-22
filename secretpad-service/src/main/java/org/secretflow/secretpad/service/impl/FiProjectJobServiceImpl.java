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
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.model.fi.*;
import org.secretflow.secretpad.service.model.data.DownloadInfo;
import org.secretflow.secretpad.service.util.NodeRouteValidationUtils;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.manager.integration.datatable.DatatableManager;
import org.secretflow.v1alpha1.kusciaapi.Domaindata;
import org.secretflow.v1alpha1.common.Common;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.springframework.context.i18n.LocaleContextHolder;
import jakarta.annotation.Resource;
import org.secretflow.secretpad.service.log.AdminLogParams;
import org.secretflow.secretpad.service.log.AdminLogParams.OperationType;
import org.secretflow.secretpad.service.log.AdminLogParams.Module;
import org.secretflow.secretpad.service.JobLogService;
import org.secretflow.secretpad.service.model.common.JobDetailLogVO;
import org.secretflow.secretpad.service.model.common.GetJobDetailLogRequest;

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
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.stream.Collectors;
import java.util.function.Function;
import java.time.LocalDateTime;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * 联合预测任务服务实现
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Service
public class FiProjectJobServiceImpl implements FiProjectJobService {

    private static final Logger LOGGER = LoggerFactory.getLogger(FiProjectJobServiceImpl.class);

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectModelPackRepository projectModelPackRepository;

    @Autowired
    private FiProjectJobRepository fiProjectJobRepository;
    
    @Autowired
    private FiJobConfigRepository fiJobConfigRepository;
    
    @Autowired
    private ProjectJobLogService projectJobLogService;
    
    @Autowired
    private NodeRouteValidationUtils nodeRouteValidationUtils;
    
    @Autowired
    private FiDatatableRepository fiDatatableRepository;
    
    @Autowired
    private DatatableManager datatableManager;
    
    @Autowired
    private EnvService envService;

    @Autowired
    private KusciaGrpcClientAdapter kusciaGrpcClientAdapter;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private ProjectModelServiceRepository projectModelServiceRepository;
    
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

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

     // 任务不存在的错误码
    private static final int JOB_NOT_FOUND_CODE = 11202;

    /**
     * 创建联合预测任务
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreateFiProjectJobVO createJob(CreateFiProjectJobRequest request) {
        // 1. 检查节点和路由健康状态
        nodeRouteValidationUtils.verifyNodeAndRouteHealthy(
            request.getInitiatorNodeId(), request.getPartnerNodeId());

        // 2. 检查来源项目是否存在
        projectRepository.findById(request.getSourceProjectId())
                .orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, 
                        "模型来源项目不存在: " + request.getSourceProjectId()));
                
        // 3. 检查模型包是否存在
        projectModelPackRepository.findByModelId(request.getModelId())
                .orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_MODEL_NOT_EXISTS, 
                        "模型不存在，模型ID: " + request.getModelId()));

        // 4. 检查任务名称是否重复
        if (fiProjectJobRepository.existsByUpk_ProjectIdAndName(request.getProjectId(), request.getName())) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NAME_DUPLICATE, 
                    "已存在同名的联合预测任务: " + request.getName());
        }

        // 5. 生成任务ID
        String jobId = UUIDUtils.random(8);

        // 6. 验证必须提供键列
        if (request.getInitiatorKeyColumns() == null || request.getInitiatorKeyColumns().isEmpty()) {
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "发起方键列不能为空");
        }
    
        if (request.getPartnerKeyColumns() == null || request.getPartnerKeyColumns().isEmpty()) {
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "参与方键列不能为空");
        }
        
        // 7. 检查数据表权限和有效性
        checkDataTable(jobId, request.getInitiatorNodeId(), request.getInitiatorTableId(), 
                request.getPartnerNodeId(), request.getPartnerTableId());

        try {
            // 8. 构建UPK
            FiProjectJobDO.UPK upk = new FiProjectJobDO.UPK(jobId, DatatableConstants.FI_PROJECT_ID);
            
            // 9. 创建任务记录
            FiProjectJobDO job = FiProjectJobDO.builder()
                    .upk(upk)
                    .name(request.getName())
                    .description(StringUtils.defaultString(request.getDescription(), ""))
                    .status(CommonJobStatusEnum.PENDING_APPROVAL.name())
                    .build();
        
            // 10. 转换接收方列表为JSON字符串
            String receiverPartiesJson = objectMapper.writeValueAsString(request.getReceiverParties());
        
            // 11. 将键列转换为JSON
            String initiatorKeyColumnsJson;
            String partnerKeyColumnsJson;
            try {
                initiatorKeyColumnsJson = objectMapper.writeValueAsString(request.getInitiatorKeyColumns());
                partnerKeyColumnsJson = objectMapper.writeValueAsString(request.getPartnerKeyColumns());
            } catch (JsonProcessingException e) {
                throw SecretpadException.of(JobErrorCode.INVALID_PARAM, "键列参数格式错误");
            }
            
            // 将参与方配置转换为JSON
            String partyConfigJson;
            if (request.getPartyConfigs() == null || request.getPartyConfigs().isEmpty()) {
                throw SecretpadException.of(JobErrorCode.INVALID_PARAM, "参与方配置不能为空");
            }
            try {
                partyConfigJson = objectMapper.writeValueAsString(request.getPartyConfigs());
            } catch (JsonProcessingException e) {
                LOGGER.error("参与方配置序列化失败: {}", e.getMessage());
                throw SecretpadException.of(JobErrorCode.INVALID_PARAM, "参与方配置格式错误: " + e.getMessage());
            }
            
            // 12. 创建任务配置
            FiJobConfigDO jobConfig = FiJobConfigDO.Factory.newConfig(
                jobId,
                request.getInitiatorNodeId(),
                request.getPartnerNodeId(),
                request.getSourceProjectId(),
                request.getModelId(),
                request.getInitiatorTableId(),
                request.getPartnerTableId(),
                receiverPartiesJson,
                request.getResultColumns(),
                initiatorKeyColumnsJson,
                partnerKeyColumnsJson,
                partyConfigJson
            );
            
            // 13. 保存任务
            fiProjectJobRepository.save(job);
            fiJobConfigRepository.save(jobConfig);

            // 14. 创建操作日志
            projectJobLogService.addJobLog(
                ProjectJobLogService.LogLevel.INFO,
                jobId, 
                DatatableConstants.FI_PROJECT_ID,
                String.format("创建联合预测任务，任务名称：%s", request.getName())
            );

            // 记录管理日志
            externalLogService.adminLog(
                "FI任务创建",
                "fi_job.create", 
                AdminLogParams.success(AdminLogParams.OperationType.CREATE, AdminLogParams.Module.FI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobName", request.getName()),
                jobId
            );

            LOGGER.info("联合预测任务创建成功: {}", jobId);
            
            // 15. 返回创建结果
            return CreateFiProjectJobVO.builder()
                    .jobId(jobId)
                    .name(request.getName())
                    .status(CommonJobStatusEnum.PENDING_APPROVAL.name())
                    .build();
        } catch (Exception e) {
            LOGGER.error("创建联合预测任务失败: ", e);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_CREATE_ERROR, "创建联合预测任务失败: " + e.getMessage());
        }
    }
    

    /**
     * 检查数据表权限和有效性
     */
    private void checkDataTable(final String jobId, final String initiatorNodeId, final String initiatorTableId, 
                               final String partnerNodeId, final String partnerTableId) {
        // 1. 检查参与方数据表是否存在
        Optional<FiDatatableDO> partnerTableOpt = fiDatatableRepository.findAllByDatatableIdAndNodeId(partnerTableId, partnerNodeId)
            .stream().findFirst();
        if (partnerTableOpt.isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.FI_DATATABLE_NOT_EXISTS, 
                "参与方数据表不存在: " + partnerNodeId + ", 表ID: " + partnerTableId);
        }
        
        // 2. 检查参与方是否授权数据给发起方
        Optional<FiDatatableDO> authTableOpt = fiDatatableRepository.findByDatatableIdAndNodeIdAndGrantNodeId(
                partnerTableId, partnerNodeId, initiatorNodeId);
        if (authTableOpt.isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.DATATABLE_NOT_AUTHORIZED, 
                "参与方未授权数据表给发起方: 参与方=" + partnerNodeId + ", 发起方=" + initiatorNodeId);
        }
        
        // 3. 检查发起方数据表是否存在
        Optional<FiDatatableDO> initiatorTableOpt = fiDatatableRepository.findAllByDatatableIdAndNodeId(initiatorTableId, initiatorNodeId)
            .stream().findFirst();
        if (initiatorTableOpt.isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.FI_DATATABLE_NOT_EXISTS, 
                "发起方数据表不存在: " + initiatorNodeId + ", 表ID: " + initiatorTableId);
        }
        
        // 4. 检查同一数据表是否被用于两个节点（这通常不合法）
        if (initiatorTableId.equals(partnerTableId) && initiatorNodeId.equals(partnerNodeId)) {
            throw SecretpadException.of(DatatableErrorCode.INVALID_DATA_TABLE_CONFIG, 
                "发起方和参与方不能使用同一个数据表");
        }
        
        LOGGER.info("联合预测任务数据表授权检查通过: jobId={}, initiatorNodeId={}, initiatorTableId={}, partnerNodeId={}, partnerTableId={}", 
                jobId, initiatorNodeId, initiatorTableId, partnerNodeId, partnerTableId);
    }

    @Override
    public List<FiListDatatableVO> listFiProjectDatatables(final FiProjectJobDatatablesRequest request) {
        final String queryNodeId = request.getNodeId();
        final String localNodeId = envService.getPlatformNodeId();
        
        List<FiDatatableDO> fiDatatables;
        
        // 根据查询的节点ID进行不同的查询逻辑
        if (localNodeId.equals(queryNodeId)) {
            // 场景1: 查询本地节点授权给其他节点的数据表
            fiDatatables = fiDatatableRepository.findByNodeId(queryNodeId);
        } else {
            // 场景2: 查询其他节点授权给本地节点的数据表
            fiDatatables = fiDatatableRepository.findByNodeIdAndGrantNodeId(queryNodeId, localNodeId);
        }
        
        if (CollectionUtils.isEmpty(fiDatatables)) {
            return Collections.emptyList();
        }
        
        // 收集所有需要查询详情的数据表ID
        final List<DatatableDTO.NodeDatatableId> modifiedNodeDatatableIds = new ArrayList<>();
        final Map<String, String> originalNodeIdMap = new HashMap<>(); // 保存表ID到原始节点ID的映射
        
        for (final FiDatatableDO fiDt : fiDatatables) {
            final String datatableId = fiDt.getUpk().getDatatableId();
            originalNodeIdMap.put(datatableId, fiDt.getNodeId()); // 保存原始节点ID
            
            // 创建新的NodeDatatableId，但使用本地节点ID替代原始节点ID
            modifiedNodeDatatableIds.add(
                DatatableDTO.NodeDatatableId.from(localNodeId, datatableId)
            );
        }
        
        // 直接调用底层方法获取原始的Domain数据，而不是使用Map转换
        final List<Domaindata.DomainData> domainDataList = datatableManager.findByIdsBase(
                modifiedNodeDatatableIds, 
                (currentNodeId, extra) -> currentNodeId // 使用传入的节点ID
        );
        
        if (CollectionUtils.isEmpty(domainDataList)) {
            LOGGER.warn("没有找到任何数据表详情数据");
            return Collections.emptyList();
        }
        
        // 直接从domainDataList构建结果，不使用Map转换
        final List<FiListDatatableVO> result = new ArrayList<>();
        final Map<String, Domaindata.DomainData> datatableIdToDomainData = new HashMap<>();
        
        // 构建表ID到DomainData的映射
        for (final Domaindata.DomainData domainData : domainDataList) {
            datatableIdToDomainData.put(domainData.getDomaindataId(), domainData);
        }
        
        // 遍历原始FI授权数据，构建结果
        for (final FiDatatableDO fiDt : fiDatatables) {
            final String datatableId = fiDt.getUpk().getDatatableId();
            final Domaindata.DomainData domainData = datatableIdToDomainData.get(datatableId);
            
            if (domainData == null) {
                LOGGER.warn("无法获取数据表详情: nodeId={}, datatableId={}", fiDt.getNodeId(), datatableId);
                continue;
            }
            
            // 从DomainData直接构建结果
            final FiListDatatableVO vo = FiListDatatableVO.builder()
                    .datatableId(datatableId)
                    .nodeId(fiDt.getNodeId())  // 使用原始节点ID
                    .grantNodeId(fiDt.getGrantNodeId())
                    .datatableName(domainData.getName())
                    .status(domainData.getStatus())
                    .type(domainData.getType())
                    .datasourceId(domainData.getDatasourceId())
                    .datasourceName(getDatasourceName(domainData))
                    .datasourceType(getDatasourceType(domainData))
                    .schema(buildSchemaColumns(domainData.getColumnsList()))
                    .build();
            
            result.add(vo);
        }
        
        return result;
    }
    
    // 从DomainData的属性中获取数据源名称
    private String getDatasourceName(final Domaindata.DomainData domainData) {
        final Map<String, String> attributes = domainData.getAttributesMap();
        if (attributes.containsKey(DatatableConstants.DATASOURCE_NAME_KEY)) {
            return attributes.get(DatatableConstants.DATASOURCE_NAME_KEY);
        }
        return domainData.getDatasourceId(); // 默认返回数据源ID
    }

    // 从DomainData的属性中获取数据源类型
    private String getDatasourceType(final Domaindata.DomainData domainData) {
        final Map<String, String> attributes = domainData.getAttributesMap();
        if (attributes.containsKey(DatatableConstants.DATASOURCE_TYPE_KEY)) {
            return attributes.get(DatatableConstants.DATASOURCE_TYPE_KEY);
        }
        return DatatableConstants.DEFAULT_DATASOURCE_TYPE; // 默认返回LOCAL类型
    }

    /**
     * 构建数据表列结构
     * @param columns 列定义列表
     * @return 表列结构列表
     */
    private List<DatatableDTO.TableColumnDTO> buildSchemaColumns(final List<Common.DataColumn> columns) {
        if (CollectionUtils.isEmpty(columns)) {
            return Collections.emptyList();
        }
        
        final List<DatatableDTO.TableColumnDTO> schema = new ArrayList<>();
        for (final Common.DataColumn col : columns) {
            final DatatableDTO.TableColumnDTO columnDTO = DatatableDTO.TableColumnDTO.builder()
                .colName(col.getName())
                .colType(col.getType())
                .colComment(col.getComment())
                .build();
            schema.add(columnDTO);
        }
        
        return schema;
    }

    @Override
    public FiJobListVO listFiJobs(final FiJobListRequest request) {
        // 获取当前用户信息
        final UserContextDTO user = UserContext.getUser();
        
        // 1. 获取所有未删除的任务
        final List<FiProjectJobDO> allJobDOs = fiProjectJobRepository.findAllByIsDeletedFalse();

        // 2. 获取所有任务对应的 Config DOs
        final List<String> allJobIds = allJobDOs.stream()
                .map(job -> job.getUpk().getJobId())
                .distinct() // 去重
                .collect(Collectors.toList());
        Map<String, FiJobConfigDO> configMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(allJobIds)) {
            final List<FiJobConfigDO> allConfigs = fiJobConfigRepository.findByJobIdIn(allJobIds);
            configMap = allConfigs.stream()
                    .filter(config -> !config.getIsDeleted()) // 只保留未删除的配置
                    .collect(Collectors.toMap(config -> config.getUpk().getJobId(), Function.identity(), (c1, c2) -> c1));
        }

        // 3. 根据用户类型、请求参数和 Config 信息过滤任务
        final Map<String, FiJobConfigDO> finalConfigMap = configMap; // final for lambda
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
                    
                    // 3. 获取任务配置信息，用于过滤发起方/参与方
                    final FiJobConfigDO config = finalConfigMap.get(job.getUpk().getJobId());
                    if (config == null) {
                        return false;
                    }
                    
                    final String initiatorNodeId = config.getInitiatorNodeId();
                    final String partnerNodeId = config.getPartnerNodeId();
                    
                    // 4. 发起方/参与方过滤
                    if (request.getInitiator() == 1 && request.getPartner() == 0) {
                        // 只显示我发起的任务
                        return localNodeId.equals(initiatorNodeId);
                    } else if (request.getInitiator() == 0 && request.getPartner() == 1) {
                        // 只显示我受邀的任务
                        return localNodeId.equals(partnerNodeId);
                    } else {
                        // 如果是边缘节点用户，只显示与该节点相关的任务
                        if (UserOwnerTypeEnum.EDGE.equals(user.getOwnerType())) {
                            return localNodeId.equals(initiatorNodeId) || localNodeId.equals(partnerNodeId);
                        }
                        // 否则显示所有任务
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
        final Map<String, String> datatableNameMap = getDatatableNameMap(pagedJobs, finalConfigMap);
            
        // 获取所有需要的模型包信息
        final Map<String, ProjectModelPackDO> modelPackMap = getModelInfoMap(pagedJobs, finalConfigMap);
        
        // 获取所有服务信息
        final Map<String, ProjectModelServingDO> servingMap = getServingInfoMap(pagedJobs);
        
        // 转换为VO
        final List<FiJobListVO.FiJobItemVO> fiJobItemVOs = pagedJobs.stream()
                .map(job -> convertToJobItemVO(job, finalConfigMap, datatableNameMap, modelPackMap, servingMap))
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
        final Optional<FiJobConfigDO> configOptional = fiJobConfigRepository.findByJobId(jobId);
        if (configOptional.isEmpty()) {
            throw SecretpadException.of(JobErrorCode.JOB_CONFIG_NOT_FOUND, "任务配置不存在: " + jobId);
        }
        
        if (!configOptional.get().getInitiatorNodeId().equals(nodeId)) {
            throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, "只有任务发起方才能删除任务");
        }

        try {
            // 1. 调用Kuscia API删除任务
            deleteKusciaJob(jobId);
            
            // 2. 更新任务删除状态
            jobDO.setIsDeleted(true);
            jobDO.setGmtModified(LocalDateTime.now());
            fiProjectJobRepository.save(jobDO);

            // 3. 更新任务配置删除状态
            final FiJobConfigDO configDO = configOptional.get();
            configDO.setIsDeleted(true);
            configDO.setGmtModified(LocalDateTime.now());
            fiJobConfigRepository.save(configDO);
            
            // 4. 删除ProjectModelServingDO数据
            projectModelServiceRepository.findById(jobId).ifPresent(serving -> {
                serving.setIsDeleted(true);
                serving.setGmtModified(LocalDateTime.now());
                projectModelServiceRepository.save(serving);
            });
            
            // 5. 删除相关任务日志
            projectJobLogService.deleteJobLogs(jobId);
            
            // 6. 记录管理日志
            externalLogService.adminLog(
                "FI任务删除",
                "fi_job.delete", 
                AdminLogParams.success(AdminLogParams.OperationType.DELETE, AdminLogParams.Module.FI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobName", jobDO.getName()),
                jobId
            );
            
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

        // 获取任务配置
        final Optional<FiJobConfigDO> configOptional = fiJobConfigRepository.findByJobId(jobId);
        if (configOptional.isEmpty()) {
            throw SecretpadException.of(JobErrorCode.JOB_CONFIG_NOT_FOUND, "任务配置不存在: " + jobId);
        }
        final FiJobConfigDO config = configOptional.get();

        // 检查权限
        checkCancelPermission(nodeId, config);
        
        // 检查任务状态
        checkJobStatus(job);
        
        try {
            // 如需要，取消Kuscia任务
            cancelKusciaJobIfNeeded(job);
            
            // 更新任务状态为已取消
            updateJobStatusToCanceled(job);
            
            // 记录管理日志
            externalLogService.adminLog(
                "FI任务取消",
                "fi_job.cancel", 
                AdminLogParams.success(AdminLogParams.OperationType.CANCEL, AdminLogParams.Module.FI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobName", job.getName()),
                jobId
            );
            
            LOGGER.info("联合预测任务[{}]已成功取消", jobId);
            projectJobLogService.addJobLog(
                ProjectJobLogService.LogLevel.INFO, 
                jobId, 
                DatatableConstants.FI_PROJECT_ID, 
                "联合预测任务已成功取消"
            );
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

        externalLogService.adminLog(
                "FI任务下载",
                "fi_job.download", 
                AdminLogParams.success(AdminLogParams.OperationType.DOWNLOAD, AdminLogParams.Module.FI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobName", job.getName())
                    .addRequestParam("filePath", filePath.toString()),
                jobId
            );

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
    private Map<String, String> getDatatableNameMap(List<FiProjectJobDO> jobs, Map<String, FiJobConfigDO> configMap) {
        // 收集需要查询的数据表ID
        Set<DatatableDTO.NodeDatatableId> nodeDatatableIdsToFetch = new HashSet<>();
        
        for (FiProjectJobDO job : jobs) {
            FiJobConfigDO config = configMap.get(job.getUpk().getJobId());
            if (config != null) {
                if (!StringUtils.isEmpty(config.getInitiatorTableId())) {
                    nodeDatatableIdsToFetch.add(DatatableDTO.NodeDatatableId.from(localNodeId, config.getInitiatorTableId()));
                }
                if (!StringUtils.isEmpty(config.getPartnerTableId())) {
                    nodeDatatableIdsToFetch.add(DatatableDTO.NodeDatatableId.from(localNodeId, config.getPartnerTableId()));
                }
            }
        }
        
        // 批量获取数据表信息
        Map<String, String> datatableNameMap = new HashMap<>();
        if (!nodeDatatableIdsToFetch.isEmpty()) {
            try {
                final List<Domaindata.DomainData> domainDataList = datatableManager.findByIdsBase(
                        new ArrayList<>(nodeDatatableIdsToFetch),
                        (currentNodeId, extra) -> currentNodeId
                );
                
                if (!CollectionUtils.isEmpty(domainDataList)) {
                    for (final Domaindata.DomainData domainData : domainDataList) {
                        final String key = domainData.getDomainId() + ":" + domainData.getDomaindataId();
                        datatableNameMap.put(key, domainData.getName());
                        LOGGER.debug("Fetched datatable name: key={}, name={}", key, domainData.getName());
                    }
                }
            } catch (Exception e) {
                LOGGER.error("批量获取数据表名称失败", e);
            }
        }
        
        return datatableNameMap;
    }
    
    /**
     * 获取模型信息映射
     */
    private Map<String, ProjectModelPackDO> getModelInfoMap(List<FiProjectJobDO> jobs, Map<String, FiJobConfigDO> configMap) {
        // 收集需要查询的模型ID
        Set<String> modelIdsToFetch = new HashSet<>();
        
        for (FiProjectJobDO job : jobs) {
            FiJobConfigDO config = configMap.get(job.getUpk().getJobId());
            if (config != null && !StringUtils.isEmpty(config.getModelId())) {
                modelIdsToFetch.add(config.getModelId());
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
     * 获取服务信息映射
     */
    private Map<String, ProjectModelServingDO> getServingInfoMap(List<FiProjectJobDO> jobs) {
        // 收集需要查询的服务ID (就是任务ID)
        Set<String> servingIdsToFetch = new HashSet<>();
        
        for (FiProjectJobDO job : jobs) {
            servingIdsToFetch.add(job.getUpk().getJobId());
        }
        
        // 批量获取服务信息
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
        // 去除所有换行符
        String result = jsonStr.replace("\n", "");
        // 去除多余空格，保留JSON格式必要的空格
        result = result.replaceAll("\\s+(?=([^\"]*\"[^\"]*\")*[^\"]*$)", " ");
        // 去除冒号后的空格
        result = result.replaceAll(":\\s+", ":");
        // 去除逗号后的空格
        result = result.replaceAll(",\\s+", ",");
        // 去除括号两边的空格
        result = result.replaceAll("\\{\\s+", "{").replaceAll("\\s+\\}", "}");
        result = result.replaceAll("\\[\\s+", "[").replaceAll("\\s+\\]", "]");
        
        return result;
    }

    /**
     * 将任务实体转换为VO
     */
    private FiJobListVO.FiJobItemVO convertToJobItemVO(
            FiProjectJobDO job, 
            Map<String, FiJobConfigDO> configMap, 
            Map<String, String> datatableNameMap,
            Map<String, ProjectModelPackDO> modelPackMap,
            Map<String, ProjectModelServingDO> servingMap) {
        
        if (job == null) {
            return null;
        }
        
        final String jobId = job.getUpk().getJobId();
        final FiJobConfigDO config = configMap.get(jobId);
        
        if (config == null) {
            return null;
        }
        
        // 获取数据表名称
        final String initiatorNodeId = config.getInitiatorNodeId();
        final String partnerNodeId = config.getPartnerNodeId();
        final String initiatorTableId = config.getInitiatorTableId();
        final String partnerTableId = config.getPartnerTableId();
        
        String initiatorDatatableName = datatableNameMap.getOrDefault(
                initiatorNodeId + ":" + initiatorTableId, 
                initiatorTableId
        );
        String partnerDatatableName = datatableNameMap.getOrDefault(
                partnerNodeId + ":" + partnerTableId, 
                partnerTableId
        );
        
        // 获取模型信息
        String modelName = "";
        Integer modelStats = 0;
        final ProjectModelPackDO modelPack = modelPackMap.get(config.getModelId());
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
            if (!StringUtils.isEmpty(config.getReceiverParties())) {
                receiverParties = objectMapper.readValue(config.getReceiverParties(), new TypeReference<List<String>>() {});
            }
        } catch (JsonProcessingException e) {
            LOGGER.error("解析接收方列表失败: {}", e.getMessage());
        }
        
        // 获取相关节点信息
        List<FiJobListVO.NodeVO> nodes = getNodeVOs(initiatorNodeId, partnerNodeId);
        
        // 获取相关机构信息
        List<FiJobListVO.InstVO> insts = getInstVOs(initiatorNodeId, partnerNodeId);
        
        // 获取投票信息
        Set<FiJobListVO.PartyVoteInfoVO> partyVoteInfos = getVoteInfo(jobId);
        
        // 获取源项目名称
        final String[] sourceProjectNameArr = {""};
        if (!StringUtils.isEmpty(config.getSourceProjectId())) {
            projectRepository.findById(config.getSourceProjectId())
                .ifPresent(project -> sourceProjectNameArr[0] = project.getName());
        }
        final String sourceProjectName = sourceProjectNameArr[0];
        
        // 构建domainDataId
        String domainDataId = DatatableConstants.FI_RESULT_TABLE_PREFIX + jobId + DatatableConstants.FI_RESULT_TABLE_SUFFIX;
        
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
                .sourceProjectId(config.getSourceProjectId())
                .sourceProjectName(sourceProjectName)
                .modelId(config.getModelId())
                .initiatorTableId(config.getInitiatorTableId())
                .partnerTableId(config.getPartnerTableId())
                .resultColumns(config.getResultColumns())
                .initiatorKeyColumns(config.getInitiatorKeyColumns())
                .partnerKeyColumns(config.getPartnerKeyColumns())
                .partyConfig(config.getPartyConfig())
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
     * @param config 任务配置
     */
    private void checkCancelPermission(final String requestNodeId, final FiJobConfigDO config) {
        final String initiatorNodeId = config.getInitiatorNodeId();
        
        if (!requestNodeId.equals(initiatorNodeId)) {
            LOGGER.warn("节点[{}]无权取消任务[{}]，只有发起方[{}]才能取消", 
                    requestNodeId, config.getJobId(), initiatorNodeId);
            throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, "只有任务发起方才能取消任务");
        }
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
} 