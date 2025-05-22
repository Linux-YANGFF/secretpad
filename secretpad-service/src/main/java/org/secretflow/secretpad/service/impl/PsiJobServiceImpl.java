package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.errorcode.PsiJobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.*;
import org.secretflow.secretpad.common.constant.KusciaDataSourceConstants;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.model.psi.*;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.util.NodeRouteValidationUtils;
import org.secretflow.secretpad.common.constant.PsiJobConstants;
import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.service.job.JobChain;
import org.secretflow.secretpad.service.job.chain.AbstractJobHandler;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.manager.integration.datatable.AbstractDatatableManager;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO.NodeDatatableId;
import org.secretflow.secretpad.service.job.JobContext;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.v1alpha1.kusciaapi.Domaindata;
import org.secretflow.v1alpha1.kusciaapi.Domaindata.DomainData; 
import org.secretflow.v1alpha1.common.Common;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.secretflow.secretpad.service.model.data.DownloadInfo;
import org.secretflow.secretpad.service.model.psi.DownloadPsiResultRequest;
import org.secretflow.secretpad.common.errorcode.DataErrorCode;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.springframework.context.i18n.LocaleContextHolder;
import jakarta.annotation.Resource;
import org.secretflow.secretpad.service.log.AdminLogParams;
import org.secretflow.secretpad.service.model.common.JobDetailLogVO;
import org.secretflow.secretpad.service.model.common.GetJobDetailLogRequest;
import org.secretflow.secretpad.service.JobLogService;

import java.io.*;
import java.util.*;
import java.util.stream.Collectors;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.function.Function;
import java.nio.file.Path;
import java.nio.file.Paths;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * PSI任务服务实现类
 *
 * @author yangfangfan
 * @date 2025/03/10
 */
@Service
public class PsiJobServiceImpl implements PsiJobService {

    /**
     * PSI任务信息类，包含任务和配置
     */
    private static class PsiJobInfo {
        private final PsiProjectJobDO job;
        private final PsiJobConfigDO config;
        
        // 添加构造函数
        public PsiJobInfo(final PsiProjectJobDO job, final PsiJobConfigDO config) {
            this.job = job;
            this.config = config;
        }
        
        // 添加 getter 方法
        public PsiProjectJobDO getJob() {
            return job;
        }
        
        public PsiJobConfigDO getConfig() {
            return config;
        }
    }
    private final static Logger LOGGER = LoggerFactory.getLogger(PsiJobServiceImpl.class);
    private static final String FILE_SEPETATOR = "/";
    private final PsiProjectJobRepository psiProjectJobRepository;
    private final PsiJobConfigRepository psiJobConfigRepository;
    private final PsiDatatableRepository psiDatatableRepository;
    private final NodeRepository nodeRepository;
    private final InstRepository instRepository;
    private final CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository;
    private final VoteRequestRepository voteRequestRepository;
    private final ObjectMapper objectMapper;
    private final ProjectJobLogService projectJobLogService;
    private final List<AbstractJobHandler> jobHandlers;
    private final AbstractDatatableManager datatableManager;
    private final EnvService envService;
    private final KusciaGrpcClientAdapter kusciaGrpcClientAdapter;
    private final ExternalLogService externalLogService;
    private final JobLogService jobLogService;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;

    @Autowired
    private NodeRouteValidationUtils nodeRouteValidationUtils;

    @Value("${secretpad.node-id:}")
    private String localNodeId;

    @Value("${secretpad.data.dir-path:/app/data/}")
    private String storeDir;

    // 构造函数注入，推荐方式
    @Autowired
    public PsiJobServiceImpl(final PsiProjectJobRepository psiProjectJobRepository,
                             final PsiJobConfigRepository psiJobConfigRepository,
                             final PsiDatatableRepository psiDatatableRepository,
                             final NodeRepository nodeRepository,
                             final InstRepository instRepository,
                             final CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository,
                             final VoteRequestRepository voteRequestRepository,
                             final ObjectMapper objectMapper,
                             final ProjectJobLogService projectJobLogService,
                             final List<AbstractJobHandler> jobHandlers,
                             final AbstractDatatableManager datatableManager,
                             final EnvService envService,
                             final KusciaGrpcClientAdapter kusciaGrpcClientAdapter,
                             final ExternalLogService externalLogService,
                             final JobLogService jobLogService) {
        this.psiProjectJobRepository = psiProjectJobRepository;
        this.psiJobConfigRepository = psiJobConfigRepository;
        this.psiDatatableRepository = psiDatatableRepository;
        this.nodeRepository = nodeRepository;
        this.instRepository = instRepository;
        this.commonProjectApprovalConfigRepository = commonProjectApprovalConfigRepository;
        this.voteRequestRepository = voteRequestRepository;
        this.objectMapper = objectMapper;
        this.projectJobLogService = projectJobLogService;
        this.jobHandlers = jobHandlers;
        this.datatableManager = datatableManager;
        this.envService = envService;
        this.kusciaGrpcClientAdapter = kusciaGrpcClientAdapter;
        this.externalLogService = externalLogService;
        this.jobLogService = jobLogService;
   }

   // 任务不存在的错误码
   private static final int JOB_NOT_FOUND_CODE = 11202;

    /**
     * 创建PSI任务
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreatePsiJobVO createPsiJob(final CreatePsiJobRequest request) {
        // 1、检查节点和路由健康状态
        nodeRouteValidationUtils.verifyNodeAndRouteHealthy(request.getInitiatorNodeId(), request.getPartnerNodeId());

        // 1.1、检查任务名称唯一性
        final String jobName = request.getName();
        final boolean exists = psiProjectJobRepository.existsByUpk_ProjectIdAndName(DatatableConstants.PSI_PROJECT_ID, jobName);
        if (exists) {
            LOGGER.warn("创建PSI任务失败：已存在同名任务 {}", jobName);
            throw SecretpadException.of(PsiJobErrorCode.DUPLICATE_JOB_NAME, "已存在同名的PSI任务: " + jobName);
        }
        // 2、生成任务ID
        final String jobId = UUIDUtils.random(8);
        
        // 3、检测数据表是否存在，检测任务参与方是否授权数据给任务发起方
        checkDataTable(jobId, request.getInitiatorNodeId(), request.getInitiatorDatatableId(), 
                request.getPartnerNodeId(), request.getPartnerDatatableId());

        // 验证PSI节点定义
        validatePsiNodeDef(request.getNodeInfo().getNodeDef());
        
        
        try {
            // 4、创建并保存PSI任务基本信息
            final PsiProjectJobDO psiJob = PsiProjectJobDO.builder()
                    .upk(new PsiProjectJobDO.UPK(jobId, DatatableConstants.PSI_PROJECT_ID))
                    .name(request.getName())
                    .description(request.getDescription())
                    .status(CommonJobStatusEnum.PENDING_APPROVAL.name())
                    .build();
            psiProjectJobRepository.save(psiJob);
            
            // 5、保存PSI任务配置
            savePsiJobConfig(jobId, request);
            
            // 6、返回创建结果
            final CreatePsiJobVO createPsiJobVO = CreatePsiJobVO.builder()
                    .jobId(jobId)
                    .name(request.getName())
                    .build();
            
            // 记录管理日志
            externalLogService.adminLog(
                "PSI任务创建",
                "psi_job.create", 
                AdminLogParams.success(AdminLogParams.OperationType.CREATE, AdminLogParams.Module.PSI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobId", jobId),
                jobId
            );

            LOGGER.info("PSI任务创建成功: {}", jobId);
            projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, DatatableConstants.PSI_PROJECT_ID, "PSI任务创建成功");
            return createPsiJobVO;
            
        } catch (final Exception e) {
            LOGGER.error("PSI任务创建失败", e);
            projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, jobId, DatatableConstants.PSI_PROJECT_ID, "PSI任务创建失败, error: " + e.getMessage());
            throw SecretpadException.of(PsiJobErrorCode.PSI_JOB_CREATE_ERROR, e.getMessage());
        }
    }

    @Override
    public StartCommonJobVO startPsiJob(final StartPsiJobRequest request) {
        LOGGER.info("开始执行PSI任务: {}", request.getJobId());
        
        try {
            // 构建并执行任务责任链
            final JobChain jobChain = new JobChain(jobHandlers);
            jobChain.proceed(request.getJobId());
            
            // 检查任务是否已完成
            if (JobContext.isAlreadyCompleted()) {
                final String taskId = DatatableConstants.PSI_TASK_DATATABLE_NAME + request.getJobId();
                return new StartCommonJobVO(request.getJobId(), taskId, JobContext.getCompletionMessage());
            }
            
            // 返回任务ID
            final String taskId = DatatableConstants.PSI_TASK_DATATABLE_NAME + request.getJobId();
            return new StartCommonJobVO(request.getJobId(), taskId);
            
        } catch (final Exception e) {
            LOGGER.error("启动PSI任务失败: {}", request.getJobId(), e);
            projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.ERROR, request.getJobId(), DatatableConstants.PSI_PROJECT_ID, "启动PSI任务失败, error: " + e.getMessage());
            throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, e.getMessage());
        } finally {
            // 确保上下文被清理
            JobContext.remove();
        }
    }

    @Override
    public PsiJobListVO listPsiJobs(final PsiJobListRequest request) {
        // 获取当前用户信息
        final UserContextDTO user = UserContext.getUser();
        // final String userId = user.getOwnerId();
        
        // 1. 获取所有未删除的任务 Job DOs
        final List<PsiProjectJobDO> allJobDOs = psiProjectJobRepository.findAllByIsDeletedFalse();

        // 2. 获取所有任务对应的 Config DOs
        final List<String> allJobIds = allJobDOs.stream()
                .map(job -> job.getUpk().getJobId())
                .distinct() // 去重
                .collect(Collectors.toList());
        Map<String, PsiJobConfigDO> configMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(allJobIds)) {
            final List<PsiJobConfigDO> allConfigs = psiJobConfigRepository.findByJobIdIn(allJobIds);
            configMap = allConfigs.stream()
                    .filter(config -> !config.getIsDeleted()) // 只保留未删除的配置
                    .collect(Collectors.toMap(config -> config.getUpk().getJobId(), Function.identity(), (c1, c2) -> c1));
        }

        // 3. 根据用户类型、请求参数和 Config 信息过滤任务
        final Map<String, PsiJobConfigDO> finalConfigMap = configMap; // final for lambda
        final List<PsiProjectJobDO> filteredJobs = allJobDOs.stream()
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
                    final Optional<PsiJobConfigDO> configOpt = psiJobConfigRepository.findByJobId(job.getUpk().getJobId());
                    if (configOpt.isEmpty() || configOpt.get().getIsDeleted()) {
                        return false;
                    }
                    
                    final PsiJobConfigDO config = configOpt.get();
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
        filteredJobs.sort(Comparator.comparing(PsiProjectJobDO::getGmtCreate).reversed());
        
        // 分页
        final int page = request.getPage();
        final int pageSize = request.getPageSize();
        final int startIndex = (page - 1) * pageSize;
        final int endIndex = Math.min(startIndex + pageSize, filteredJobs.size());
        
        final List<PsiProjectJobDO> pagedJobs = startIndex < filteredJobs.size() 
            ? filteredJobs.subList(startIndex, endIndex) 
            : Collections.emptyList();

        
        final Map<String, String> datatableNameMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(pagedJobs)) {
            // 6. 收集分页后任务需要查询名称的 NodeDatatableId
            final Set<NodeDatatableId> nodeDatatableIdsToFetch = new HashSet<>();
            for (final PsiProjectJobDO job : pagedJobs) {
                // 再次从 Map 获取 config
                final PsiJobConfigDO config = finalConfigMap.get(job.getUpk().getJobId());
                if (config != null) {
                    if (!StringUtils.isEmpty(config.getInitiatorDatatableId())) {
                        nodeDatatableIdsToFetch.add(NodeDatatableId.from(localNodeId, config.getInitiatorDatatableId()));
                    }
                    if (!StringUtils.isEmpty(config.getPartnerDatatableId())) {
                        nodeDatatableIdsToFetch.add(NodeDatatableId.from(localNodeId, config.getPartnerDatatableId()));
                    }
                }
            }

            // 7. 批量从 Kuscia 获取 DomainData
            if (!nodeDatatableIdsToFetch.isEmpty()) {
                try {
                    LOGGER.debug("Batch fetching datatable names for: {}", nodeDatatableIdsToFetch);
                    final List<DomainData> domainDataList = datatableManager.findByIdsBase(
                            new ArrayList<>(nodeDatatableIdsToFetch),
                            (currentNodeId, extra) -> currentNodeId // 传递节点ID给底层
                    );

                    // 8. 创建 nodeId:datatableId -> name 的映射
                    if (!CollectionUtils.isEmpty(domainDataList)) {
                        for (final DomainData domainData : domainDataList) {
                            // Kuscia 返回的 DomainData 可能没有直接的 nodeId，需要从请求或上下文获取
                            // 假设 DomainData 包含 domain_id (节点ID) 和 domaindata_id (表ID)
                            final String key = domainData.getDomainId() + ":" + domainData.getDomaindataId();
                            datatableNameMap.put(key, domainData.getName());
                            LOGGER.debug("Fetched datatable name: key={}, name={}", key, domainData.getName());
                        }
                    }
                    LOGGER.debug("Datatable name map populated: {}", datatableNameMap);
                } catch (final Exception e) {
                    // 记录异常，但不中断列表返回，名称字段会使用默认值
                    LOGGER.error("批量获取数据表名称失败", e);
                }
            }
        }
        
        // 转换为VO
        final List<PsiJobListVO.PsiJobItemVO> psiJobItemVOs = pagedJobs.stream()
                .map(psiJob -> convertToJobItemVO(psiJob, datatableNameMap))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        
        return PsiJobListVO.builder()
                .psiJobs(psiJobItemVOs)
                .total(filteredJobs.size())
                .build();
    }

    @Override
    public List<PsiListDatatableVO> listPsiDatatables(final PsiJobDatatablesRequest request) {
        final String queryNodeId = request.getNodeId();
        final String localNodeId = envService.getPlatformNodeId();
        
        List<PsiDatatableDO> psiDatatables;
        
        // 根据查询的节点ID进行不同的查询逻辑
        if (localNodeId.equals(queryNodeId)) {
            // 场景1: 查询本地节点授权给其他节点的数据表
            psiDatatables = psiDatatableRepository.findByNodeId(queryNodeId);
        } else {
            // 场景2: 查询其他节点授权给本地节点的数据表
            psiDatatables = psiDatatableRepository.findByNodeIdAndGrantNodeId(queryNodeId, localNodeId);
        }
        
        if (CollectionUtils.isEmpty(psiDatatables)) {
            return Collections.emptyList();
        }
        
        // 收集所有需要查询详情的数据表ID
        final List<DatatableDTO.NodeDatatableId> modifiedNodeDatatableIds = new ArrayList<>();
        final Map<String, String> originalNodeIdMap = new HashMap<>(); // 保存表ID到原始节点ID的映射
        
        for (final PsiDatatableDO psiDt : psiDatatables) {
            final String datatableId = psiDt.getUpk().getDatatableId();
            originalNodeIdMap.put(datatableId, psiDt.getNodeId()); // 保存原始节点ID
            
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
        final List<PsiListDatatableVO> result = new ArrayList<>();
        final Map<String, Domaindata.DomainData> datatableIdToDomainData = new HashMap<>();
        
        // 构建表ID到DomainData的映射
        for (final Domaindata.DomainData domainData : domainDataList) {
            datatableIdToDomainData.put(domainData.getDomaindataId(), domainData);
        }
        
        // 遍历原始PSI授权数据，构建结果
        for (final PsiDatatableDO psiDt : psiDatatables) {
            final String datatableId = psiDt.getUpk().getDatatableId();
            final Domaindata.DomainData domainData = datatableIdToDomainData.get(datatableId);
            
            if (domainData == null) {
                LOGGER.warn("无法获取数据表详情: nodeId={}, datatableId={}", psiDt.getNodeId(), datatableId);
                continue;
            }
            
            // 从DomainData直接构建结果
            final PsiListDatatableVO vo = PsiListDatatableVO.builder()
                    .datatableId(datatableId)
                    .nodeId(psiDt.getNodeId())  // 使用原始节点ID
                    .grantNodeId(psiDt.getGrantNodeId())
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
    
    /**
     * 批量查询PSI任务状态
     * @param request 包含jobIds的请求
     * @return PSI任务状态信息
     */
    @Override
    public PsiJobStatusVO getPsiJobStatus(final PsiJobStatusRequest request) {
        final List<String> jobIds = request.getJobIds();
        final List<PsiJobStatusVO.TaskStatus> taskStatusList = new ArrayList<>();
        
        for (final String jobId : jobIds) {
            // 从数据库获取任务信息
            final Optional<PsiProjectJobDO> jobOptional = psiProjectJobRepository.findById(
                new PsiProjectJobDO.UPK(jobId, DatatableConstants.PSI_PROJECT_ID)
            );

            final Optional<PsiJobConfigDO> configOptional = psiJobConfigRepository.findByJobId(jobId);
            final String domainDataID = "psi-" + configOptional.get().getInitiatorNodeId() + "-" + jobId;

            if (jobOptional.isPresent()) {
                final PsiProjectJobDO jobDO = jobOptional.get();
                final String status = jobDO.getStatus();
                
                // 判断单个任务是否完成
                final boolean finished = CommonJobStatusEnum.SUCCEED.name().equals(status) || 
                                   CommonJobStatusEnum.FAILED.name().equals(status) ||
                                   CommonJobStatusEnum.STOPPED.name().equals(status) ||
                                   CommonJobStatusEnum.CANCELED.name().equals(status);
                
                // 构建任务状态
                final PsiJobStatusVO.TaskStatus taskStatus = PsiJobStatusVO.TaskStatus.builder()
                        .taskId(DatatableConstants.PSI_TASK_DATATABLE_NAME + jobId)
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
                final PsiJobStatusVO.TaskStatus taskStatus = PsiJobStatusVO.TaskStatus.builder()
                        .taskId("")
                        .jobId(jobId)
                        .status("NOT_FOUND")
                        .progress(null)
                        .finished(true)
                        .domainDataID(domainDataID)
                        .build();
                
                taskStatusList.add(taskStatus);
            }
        }
        
        return PsiJobStatusVO.builder()
                .taskStatusList(taskStatusList)
                .build();
    }
    
    /**
     * 取消PSI任务
     * @param request 包含jobId和nodeId的请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelPsiJob(final CancelPsiJobRequest request) {
        final String jobId = request.getJobId();
        final String nodeId = request.getNodeId();
        
        // 获取任务及配置信息
        final PsiJobInfo jobInfo = getPsiJobInfo(jobId);
        
        // 检查权限
        checkCancelPermission(nodeId, jobInfo);
        
        // 检查任务状态
        checkJobStatus(jobInfo.getJob());
        
        try {
            // 如需要，取消Kuscia任务
            cancelKusciaJobIfNeeded(jobInfo.getJob());
            
            // 更新任务状态为已取消
            updateJobStatusToCanceled(jobInfo.getJob());

            final PsiProjectJobDO projectJobDO = psiProjectJobRepository.findByJobId(jobId).orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId));
            final String jobName = projectJobDO.getName();
            
            // 记录管理日志
            externalLogService.adminLog(
                "PSI任务取消",
                "psi_job.cancel", 
                AdminLogParams.success(AdminLogParams.OperationType.CANCEL, AdminLogParams.Module.PSI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobName", jobName),
                jobId
            );

            LOGGER.info("PSI任务[{}]已成功取消", jobId);
            projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, DatatableConstants.PSI_PROJECT_ID, "任务已成功取消");
        } catch (final Exception e) {
            handleCancelException(jobId, e);
        }
    }

    /**
     * 停止PSI任务
     * @param request 包含jobId和nodeId的请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void stopPsiJob(final StopPsiJobRequest request) {
        final String jobId = request.getJobId();
        final String nodeId = request.getNodeId();

        // 获取任务及配置信息
        final PsiJobInfo jobInfo = getPsiJobInfo(jobId);
        
        // 检查权限
        checkInitiatorPermission(nodeId, jobInfo);
        
        // 检查任务状态是否可停止
        checkJobStopStatus(jobInfo.getJob());
        
        try {
            // 调用Kuscia API停止任务
            stopKusciaJob(jobId);
            
            // 更新任务状态为已停止
            updateJobStatusToStopped(jobInfo.getJob());
            final PsiProjectJobDO projectJobDO = psiProjectJobRepository.findByJobId(jobId).orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId));
            final String jobName = projectJobDO.getName();
            
            // 记录管理日志
            externalLogService.adminLog(
                "PSI任务停止",
                "psi_job.stop", 
                AdminLogParams.success(AdminLogParams.OperationType.STOP, AdminLogParams.Module.PSI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobName", jobName),
                jobId
            );

            LOGGER.info("PSI任务[{}]已成功停止", jobId);
            projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, DatatableConstants.PSI_PROJECT_ID, "任务已成功停止");
        } catch (final Exception e) {
            handleJobOperationException(jobId, e, "停止");
        }
    }

    /**
     * 继续PSI任务
     * @param request 包含jobId和nodeId的请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void restartPsiJob(final RestartPsiJobRequest request) {
        final String jobId = request.getJobId();
        final String nodeId = request.getNodeId();

        // 获取任务及配置信息
        final PsiJobInfo jobInfo = getPsiJobInfo(jobId);
        
        // 检查权限
        checkInitiatorPermission(nodeId, jobInfo);
        
        // 检查任务状态是否可继续
        checkJobRestartStatus(jobInfo.getJob());
        
        try {
            // 调用Kuscia API重启任务
            restartKusciaJob(jobId);
            
            // 更新任务状态为运行中
            updateJobStatusToRunning(jobInfo.getJob());

            final PsiProjectJobDO projectJobDO = psiProjectJobRepository.findByJobId(jobId).orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId));
            final String jobName = projectJobDO.getName();
            
            // 记录管理日志
            externalLogService.adminLog(
                "PSI任务重启",
                "psi_job.restart", 
                AdminLogParams.success(AdminLogParams.OperationType.RESTART, AdminLogParams.Module.PSI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobName", jobName),
                jobId
            );

            LOGGER.info("PSI任务[{}]已成功重启", jobId);
            projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, DatatableConstants.PSI_PROJECT_ID, "任务已成功重启");
        } catch (final Exception e) {
            handleJobOperationException(jobId, e, "重启");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePsiJob(final DeletePsiJobRequest request) {
        final String jobId = request.getJobId();
        final String nodeId = request.getNodeId();
        LOGGER.info("请求删除PSI任务: jobId={}, nodeId={}", jobId, nodeId);

        // 获取任务信息
        final Optional<PsiProjectJobDO> jobOptional = psiProjectJobRepository.findByJobId(jobId);

        if (jobOptional.isEmpty()) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId);
        }

        final PsiProjectJobDO jobDO = jobOptional.get();

        // 检查是否是发起方
        final Optional<PsiJobConfigDO> configOptional = psiJobConfigRepository.findByJobId(jobId);
        if (configOptional.isPresent() && !configOptional.get().getInitiatorNodeId().equals(nodeId)) {
            throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, "只有任务发起方才能删除任务");
        }

        try {
            // 1. 调用Kuscia API删除任务
            deleteKusciaJob(jobId);
            
            // 2. 更新任务删除状态
            jobDO.setIsDeleted(true);
            jobDO.setGmtModified(LocalDateTime.now());
            psiProjectJobRepository.save(jobDO);
    
            // 3. 更新任务配置删除状态
            if (configOptional.isPresent()) {
                final PsiJobConfigDO configDO = configOptional.get();
                configDO.setIsDeleted(true);
                configDO.setGmtModified(LocalDateTime.now());
                psiJobConfigRepository.save(configDO);
            }
            
            // 4. 删除相关任务日志
            projectJobLogService.deleteJobLogs(jobId);

            final PsiProjectJobDO projectJobDO = psiProjectJobRepository.findByJobId(jobId).orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId));
            final String jobName = projectJobDO.getName();
            
            // 4. 记录管理日志
            externalLogService.adminLog(
                "PSI任务删除",
                "psi_job.delete", 
                AdminLogParams.success(AdminLogParams.OperationType.DELETE, AdminLogParams.Module.PSI)
                    .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                    .addRequestParam("jobName", jobName),
                jobId
            );
            
            LOGGER.info("删除PSI任务成功: jobId={}, nodeId={}", jobId, nodeId);
            
        } catch (final Exception e) {
            LOGGER.error("删除PSI任务失败: jobId={}, nodeId={}, error={}", jobId, nodeId, e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_DELETE_ERROR, "删除PSI任务失败: " + e.getMessage());
        }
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

    @Override
    public DownloadInfo downloadPsiResult(final DownloadPsiResultRequest request) {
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
        final String baseDataPath = storeDir.endsWith(FILE_SEPETATOR) ? storeDir : storeDir + FILE_SEPETATOR;
        final String cleanNodeId = nodeId.startsWith(FILE_SEPETATOR) ? nodeId.substring(1) : nodeId;
        final String nodeDataPath = baseDataPath + cleanNodeId;

        // 3. 确定下载类型并构造文件名
        String fileName = domainDataId;
        
        // 4. 构造完整的文件路径 (使用 Paths.get 进行拼接)
        final Path filePath = Paths.get(nodeDataPath, fileName);
        final File file = filePath.toFile();
        LOGGER.info("准备下载PSI文件: {}", filePath.toString());

        // 5. 检查文件是否存在且不是目录
        if (!file.exists() || file.isDirectory()) {
            LOGGER.error("PSI文件不存在或为目录: {}", filePath.toString());
            throw SecretpadException.of(DataErrorCode.FILE_NOT_EXISTS_ERROR, filePath.toString());
        }
        final PsiProjectJobDO jobDO = psiProjectJobRepository.findByJobId(jobId).orElseThrow(() -> SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId));
        final String jobName = jobDO.getName();
        // 记录管理日志
        externalLogService.adminLog(
            "PSI任务下载",
            "psi_job.download", 
            AdminLogParams.success(AdminLogParams.OperationType.DOWNLOAD, AdminLogParams.Module.PSI)
                .withRequestParams(AdminLogParams.buildParamsFromRequest(request))
                .addRequestParam("jobName", jobName)
                .addRequestParam("filePath", filePath.toString()),
            jobId
        );

        // 6. 创建文件输入流并返回 DownloadInfo
        try {
            final InputStream inputStream = new FileInputStream(file);
            return DownloadInfo.builder()
                    .fileName(file.getName() + ".csv")
                    .fileLength((int) file.length())
                    .inputStream(inputStream)
                    .build();
        } catch (final IOException e) {
            LOGGER.error("读取PSI文件IO异常: {}", filePath.toString(), e);
            throw SecretpadException.of(DataErrorCode.FILE_NOT_EXISTS_ERROR, e.getMessage());
        }
    }

    /**
     * 获取PSI任务日志
     */
    @Override
    public List<PsiJobLogVO> getPsiJobLogs(final GetPsiJobLogsRequest request) {
        final String jobId = request.getJobId();
        
        // 验证PSI任务是否存在
        final Optional<PsiProjectJobDO> psiJobOpt = psiProjectJobRepository.findByJobId(jobId);
        if (psiJobOpt.isEmpty()) {
            throw SecretpadException.of(PsiJobErrorCode.PSI_JOB_NOT_EXISTS, "PSI任务不存在: " + jobId);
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

                    return PsiJobLogVO.builder()
                            .logLevel(log.getLogLevel()) 
                            .logTime(logTime)
                            .logMessage(log.getLogMessage())
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Override
    public JobDetailLogVO getJobDetailLog(final GetJobDetailLogRequest request) {
        return jobLogService.getJobDetailLog(request);
    }

    /**
     * 检查数据表权限和有效性
     */
    private void checkDataTable(final String jobId, final String initiatorNodeId, final String initiatorTableId, 
                               final String partnerNodeId, final String partnerTableId) {
        // 1. 检查参与方数据表是否存在
        final Optional<PsiDatatableDO> partnerTableOpt = psiDatatableRepository.findByDtIdAndNodeId(partnerTableId, partnerNodeId);
        if (partnerTableOpt.isEmpty()) {
            throw SecretpadException.of(PsiJobErrorCode.DATA_TABLE_NOT_FOUND, 
                "参与方数据表不存在: " + partnerNodeId + ", 表ID: " + partnerTableId);
        }
        
        // 2. 检查参与方是否授权数据给发起方
        Optional<PsiDatatableDO> initiatorTableOpt = psiDatatableRepository.findByDtIdAndNodeIdAndGrandId(partnerTableId, partnerNodeId, initiatorNodeId);
        if (initiatorTableOpt.isEmpty()) {
            throw SecretpadException.of(PsiJobErrorCode.DATA_TABLE_NOT_AUTHORIZED, 
                "参与方未授权数据表给发起方: 参与方=" + partnerNodeId + ", 发起方=" + initiatorNodeId);
        }
        
        // 3. 检查发起方数据表是否存在
        initiatorTableOpt = psiDatatableRepository.findByDtIdAndNodeId(initiatorTableId, initiatorNodeId);
        if (initiatorTableOpt.isEmpty()) {
            throw SecretpadException.of(PsiJobErrorCode.DATA_TABLE_NOT_FOUND, 
                "发起方数据表不存在: " + initiatorNodeId + ", 表ID: " + initiatorTableId);
        }
        
        // 4. 检查同一数据表是否被用于两个节点（这通常不合法）
        if (initiatorTableId.equals(partnerTableId) && initiatorNodeId.equals(partnerNodeId)) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_DATA_TABLE_CONFIG, 
                "发起方和参与方不能使用同一个数据表");
        }
    }

    /**
     * 验证PSI节点定义
     */
    private void validatePsiNodeDef(final PsiNodeInfo.NodeDef nodeDef) {
        if (nodeDef == null) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, "PSI节点定义不能为空");
        }
        
        // 1. 检查必需的基本属性路径
        for (final String path : PsiJobConstants.REQUIRED_ATTR_PATHS) {
            if (!nodeDef.getAttrPaths().contains(path)) {
                throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                    "PSI节点定义缺少必要属性路径: " + path);
            }
        }
        
        // 2. 检查并验证协议类型
        final String protocol = extractProtocol(nodeDef);
        if (protocol == null || !PsiJobConstants.ProtocolEnum.isValid(protocol)) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                "无效的PSI协议类型: " + protocol);
        }
        
        // 3. 针对特定协议类型的额外验证
        if (PsiJobConstants.ProtocolEnum.PROTOCOL_ECDH.getValue().equals(protocol)) {
            // 3.1 检查ECDH协议特有的属性路径
            for (final String path : PsiJobConstants.REQUIRED_ECDH_ATTR_PATHS) {
                if (!nodeDef.getAttrPaths().contains(path)) {
                    throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                        "使用ECDH协议缺少必要属性路径: " + path);
                }
            }
            
            // 3.2 验证曲线类型
            final String curveType = extractCurveType(nodeDef);
            if (curveType == null || !PsiJobConstants.CurveTypeEnum.isValid(curveType)) {
                throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                    "使用ECDH协议时曲线类型无效: " + curveType);
            }
        }
        
        // 4. 验证连接类型
        final String joinType = extractJoinType(nodeDef);
        if (joinType != null && !PsiJobConstants.JoinTypeEnum.isValid(joinType)) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                "无效的连接类型: " + joinType);
        }
        
        // 5. 对左连接(left_join)的特殊验证
        if (PsiJobConstants.JoinTypeEnum.LEFT_JOIN.getValue().equals(joinType)) {
            // 检查是否指定了left_side参数
            final String leftSide = extractLeftSide(nodeDef);
            if (leftSide == null || leftSide.isEmpty()) {
                throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                    "使用左连接(left_join)时必须指定左侧节点(left_side)");
            }
        }
        
        // 6. 验证接收方列表
        final List<String> receiverParties = extractReceiverParties(nodeDef);
        if (receiverParties == null || receiverParties.isEmpty()) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                "接收方列表不能为空");
        }
    }

    /**
     * 保存PSI任务配置
     */
    @SuppressWarnings("unchecked")
    private void savePsiJobConfig(final String jobId, final CreatePsiJobRequest request) throws Exception {
        final PsiNodeInfo nodeInfo = request.getNodeInfo();
        final PsiNodeInfo.NodeDef nodeDef = nodeInfo.getNodeDef();
        
        // 从节点定义中获取domain和version
        final String domain = nodeDef.getDomain();
        final String version = nodeDef.getVersion();
        
        // 默认接收方为所有参与节点，如果未指定
        List<String> receiverParties = request.getReceiverParties();
        if (receiverParties == null || receiverParties.isEmpty()) {
            receiverParties = List.of(request.getInitiatorNodeId(), request.getPartnerNodeId());
        }
        
        // 将收件人列表转为JSON
        final String receiverPartiesJson = objectMapper.writeValueAsString(receiverParties);
        
        // 处理节点定义属性
        final List<Map<String, Object>> cleanedAttrs = cleanNodeDefAttrs(nodeDef.getAttrs());
        nodeDef.setAttrs(null); // 清空原始attrs避免重复序列化

        // 将节点定义转为JSON，使用特殊处理后的attrs
        final Map<String, Object> nodeDefMap = objectMapper.convertValue(nodeDef, Map.class);
        nodeDefMap.put("attrs", cleanedAttrs);
        final String nodeDefJson = objectMapper.writeValueAsString(nodeDefMap);
        
        final String attrPathsJson = objectMapper.writeValueAsString(nodeDef.getAttrPaths());
        
        // 构建数据源配置
        final String sfDatasourceConfigJson = buildSfDatasourceConfig(jobId, request);
        
        // 构建输入ID列表 - 这是参与方和发起方的数据表ID
        final List<String> sfInputIds = List.of(
            request.getInitiatorDatatableId(),
            request.getPartnerDatatableId()
        );
        final String sfInputIdsJson = objectMapper.writeValueAsString(sfInputIds);
        
        // 构建输出ID列表 - 包含结果和报告两种输出
        final String resultOutputId = "psi-" + request.getInitiatorNodeId() + "-" + jobId + "-result-output";
        final String reportOutputId = "psi-" + request.getInitiatorNodeId() + "-" + jobId + "-report-output";
        
        // 构建输出URI列表 - 与输出ID相同，不需要添加.csv后缀
        final List<String> outputIds = Arrays.asList(resultOutputId, reportOutputId);
        final List<String> outputUris = Arrays.asList(resultOutputId, reportOutputId);
        
        final String sfOutputIds = objectMapper.writeValueAsString(outputIds);
        final String sfOutputUris = objectMapper.writeValueAsString(outputUris);
        
        // 创建并保存配置 - 使用Factory和UPK
        final PsiJobConfigDO config = PsiJobConfigDO.Factory.newConfig(
                jobId,
                request.getInitiatorNodeId(),
                request.getPartnerNodeId(),
                request.getInitiatorDatatableId(),
                request.getPartnerDatatableId(),
                nodeInfo.getCodeName(),
                domain,
                version
        );
        
        // 设置其他属性
        config.setNodeDef(nodeDefJson);
        config.setSfDatasourceConfig(sfDatasourceConfigJson);
        config.setAttrPaths(attrPathsJson);
        config.setAttrs(objectMapper.writeValueAsString(cleanedAttrs));
        config.setReceiverParties(receiverPartiesJson);
        config.setSfInputIds(sfInputIdsJson);
        config.setSfOutputIds(sfOutputIds);
        config.setSfOutputUris(sfOutputUris);
                
        psiJobConfigRepository.save(config);
    }

    /**
     * 清理节点定义属性，移除null值并修正字段名
     */
    private List<Map<String, Object>> cleanNodeDefAttrs(final List<PsiNodeInfo.Attr> attrs) {
        final List<Map<String, Object>> result = new ArrayList<>();
        
        for (final PsiNodeInfo.Attr attr : attrs) {
            final Map<String, Object> cleanAttr = new HashMap<>();
            
            // 只添加非null的字段
            if (attr.getS() != null) {
                cleanAttr.put("s", attr.getS());
            }
            
            if (attr.getB() != null) {
                cleanAttr.put("b", attr.getB());
            }
            
            if (attr.getSs() != null && !attr.getSs().isEmpty()) {
                cleanAttr.put("ss", attr.getSs());
            }
            
            // 使用正确的isNa字段名
            cleanAttr.put("isNa", attr.getIsNa() != null ? attr.getIsNa() : false);
            
            result.add(cleanAttr);
        }
        
        return result;
    }

    /**
     * 构建数据源配置
     * 格式: {"bob":{"id":"default-data-source"},"alice":{"id":"default-data-source"}}
     */
    private String buildSfDatasourceConfig(final String jobId, final CreatePsiJobRequest request) throws Exception {
        // 构建数据源配置Map
        final Map<String, Map<String, String>> sfDatasourceConfig = new HashMap<>();
        
        // 添加发起方数据源
        final Map<String, String> initiatorSource = new HashMap<>();
        initiatorSource.put("id", KusciaDataSourceConstants.DEFAULT_DATA_SOURCE);
        sfDatasourceConfig.put(request.getInitiatorNodeId(), initiatorSource);
        
        // 添加参与方数据源
        final Map<String, String> partnerSource = new HashMap<>();
        partnerSource.put("id", KusciaDataSourceConstants.DEFAULT_DATA_SOURCE);
        sfDatasourceConfig.put(request.getPartnerNodeId(), partnerSource);
        
        // 转换为JSON字符串
        return objectMapper.writeValueAsString(sfDatasourceConfig);
    }

    /**
     * 从节点定义中提取协议类型
     */
    private String extractProtocol(final PsiNodeInfo.NodeDef nodeDef) {
        final int protocolIndex = nodeDef.getAttrPaths().indexOf("protocol");
        if (protocolIndex >= 0 && protocolIndex < nodeDef.getAttrs().size()) {
            final PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(protocolIndex);
            if (attr != null && attr.getS() != null) {
                return attr.getS();
            }
        }
        return null;
    }

    /**
     * 从节点定义中提取连接类型
     */
    private String extractJoinType(final PsiNodeInfo.NodeDef nodeDef) {
        final int joinTypeIndex = nodeDef.getAttrPaths().indexOf("join_type");
        if (joinTypeIndex >= 0 && joinTypeIndex < nodeDef.getAttrs().size()) {
            final PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(joinTypeIndex);
            if (attr != null && attr.getS() != null) {
                return attr.getS();
            }
        }
        return "inner_join"; // 默认使用内连接
    }

    /**
     * 从节点定义中提取曲线类型
     */
    private String extractCurveType(final PsiNodeInfo.NodeDef nodeDef) {
        final int indexPath = nodeDef.getAttrPaths().indexOf("protocol/PROTOCOL_ECDH");
        if (indexPath >= 0 && indexPath < nodeDef.getAttrs().size()) {
            final PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(indexPath);
            if (attr != null && attr.getS() != null) {
                return attr.getS();
            }
        }
        return null;
    }

    /**
     * 从节点定义中提取左侧节点ID
     */
    private String extractLeftSide(final PsiNodeInfo.NodeDef nodeDef) {
        final int indexPath = nodeDef.getAttrPaths().indexOf("join_type/left_join/left_side");
        if (indexPath >= 0 && indexPath < nodeDef.getAttrs().size()) {
            final PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(indexPath);
            if (attr != null && attr.getSs() != null && !attr.getSs().isEmpty()) {
                return attr.getSs().get(0);
            }
        }
        return null;
    }

    /**
     * 从节点定义中提取接收方列表
     */
    private List<String> extractReceiverParties(final PsiNodeInfo.NodeDef nodeDef) {
        final int indexPath = nodeDef.getAttrPaths().indexOf("receiver_parties");
        if (indexPath >= 0 && indexPath < nodeDef.getAttrs().size()) {
            final PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(indexPath);
            if (attr != null && attr.getSs() != null) {
                return attr.getSs();
            }
        }
        return null;
    }

    /**
     * 将PSI任务DO转换为VO
     */
    private PsiJobListVO.PsiJobItemVO convertToJobItemVO(final PsiProjectJobDO psiJob, final Map<String, String> datatableNameMap) {
        final String jobId = psiJob.getUpk().getJobId();
        
        // 获取任务配置
        final Optional<PsiJobConfigDO> configOpt = psiJobConfigRepository.findByJobId(jobId);
        if (configOpt.isEmpty()) {
            LOGGER.warn("PSI任务配置不存在: jobId={}", jobId);
            return null;
        }
        
        final PsiJobConfigDO config = configOpt.get();
        
        // 获取参与节点信息
        final String initiatorNodeId = config.getInitiatorNodeId();
        final String partnerNodeId = config.getPartnerNodeId();
        final String initiatorDatatableId = config.getInitiatorDatatableId();
        final String partnerDatatableId = config.getPartnerDatatableId();
        final List<String> nodeIds = Arrays.asList(initiatorNodeId, partnerNodeId);

        // --- 获取数据表名称 ---
        String initiatorDtName = "未知";
        String partnerDtName = "未知";
        final String initiatorKey = localNodeId + ":" + initiatorDatatableId;
        final String partnerKey = localNodeId + ":" + partnerDatatableId;
        initiatorDtName = datatableNameMap.getOrDefault(initiatorKey, "未找到");
        partnerDtName = datatableNameMap.getOrDefault(partnerKey, "未找到");
        LOGGER.debug("JobId: {}, InitiatorKey: {}, FoundName: {}", jobId, initiatorKey, initiatorDtName);
        
        // 查询节点信息
        final List<NodeDO> nodes = nodeRepository.findAllById(nodeIds);
        
        // 构建节点VO列表
        final List<PsiJobListVO.NodeVO> nodeVOs = nodes.stream()
                    .map(node -> PsiJobListVO.NodeVO.builder()
                            .nodeId(node.getNodeId())
                            .nodeName(node.getName())
                        .nodeType(node.getType())
                        .datatables(null)
                            .build())
                    .collect(Collectors.toList());

            // 获取机构信息
        final List<String> instIds = nodes.stream()
                                        .map(NodeDO::getInstId)
                                        .filter(Objects::nonNull)
                                        .collect(Collectors.toList());
        
        final List<InstDO> insts = instRepository.findByInstIdIn(instIds);
        final Map<String, InstDO> instMap = insts.stream()
                .collect(Collectors.toMap(InstDO::getInstId, inst -> inst));
        
        // 构建机构VO列表
        final List<PsiJobListVO.InstVO> instVOs = insts.stream()
                        .map(inst -> PsiJobListVO.InstVO.builder()
                                .instId(inst.getInstId())
                                .instName(inst.getName())
                                .build())
                        .collect(Collectors.toList());
        
        // 获取投票ID和投票信息
        String voteId = null;
        final Set<PsiJobListVO.PartyVoteInfoVO> partyVoteInfos = new HashSet<>();
        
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
                        final InstDO inst = instMap.get(info.getPartyId());
                        final String partyName = inst != null ? inst.getName() : info.getPartyId();
                        
                        partyVoteInfos.add(PsiJobListVO.PartyVoteInfoVO.builder()
                                .partyId(info.getPartyId())
                                .partyName(partyName)
                                .action(info.getAction())
                                .reason(info.getReason())
                                .build());
                    }
                }
            }
        }
        
        // 发起方信息
        String initiator = null;
        String initiatorName = null;
        
        // 从节点获取对应的机构ID
        for (final NodeDO node : nodes) {
            if (node.getNodeId().equals(initiatorNodeId)) {
                initiator = node.getInstId();
                final InstDO initiatorInst = instMap.get(initiator);
                if (initiatorInst != null) {
                    initiatorName = initiatorInst.getName();
                }
                break;
            }
        }
        
        // 获取接收方授权列表
        final List<String> receiverParties = Arrays.asList(config.getReceiverParties().split(","));
        final String domainDataID = "psi-" + config.getInitiatorNodeId() + "-" + jobId + "-" + "result-output";
        
        // 构建并返回任务VO
        return PsiJobListVO.PsiJobItemVO.builder()
                .jobId(jobId)
                .jobName(psiJob.getName())
                .description(psiJob.getDescription())
                .status(psiJob.getStatus())
                .startTime(psiJob.getStartTime() != null ? DateTimes.toRfc3339(psiJob.getStartTime()) : null)
                .finishedTime(psiJob.getFinishedTime() != null ? DateTimes.toRfc3339(psiJob.getFinishedTime()) : null)
                .createTime(psiJob.getGmtCreate() != null ? DateTimes.toRfc3339(psiJob.getGmtCreate()) : null)
                .voteId(voteId)
                .nodes(nodeVOs)
                .insts(instVOs)
                .receiverParties(receiverParties)
                .partyVoteInfos(partyVoteInfos)
                .nodeDef(config.getNodeDef())
                .initiator(initiator)
                .initiatorName(initiatorName)
                .error(psiJob.getErrMsg())
                .domainDataId(domainDataID)
                .initiatorDatatableName(initiatorDtName)
                .partnerDatatableName(partnerDtName)
                .build();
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

    /**
     * 获取PSI任务及配置信息
     * @param jobId 任务ID
     * @return 包含任务和配置的信息对象
     */
    private PsiJobInfo getPsiJobInfo(final String jobId) {
        // 获取任务信息
        final Optional<PsiProjectJobDO> jobOptional = psiProjectJobRepository.findById(
            new PsiProjectJobDO.UPK(jobId, DatatableConstants.PSI_PROJECT_ID)
        );
        
        if (jobOptional.isEmpty()) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务不存在: " + jobId);
        }
        
        // 获取任务配置信息
        final Optional<PsiJobConfigDO> configOptional = psiJobConfigRepository.findByJobId(jobId);
        if (configOptional.isEmpty()) {
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "任务配置不存在: " + jobId);
        }
        
        return new PsiJobInfo(jobOptional.get(), configOptional.get());
    }

    /**
     * 检查取消权限
     * @param requestNodeId 请求节点ID
     * @param jobInfo 任务信息
     */
    private void checkCancelPermission(final String requestNodeId, final PsiJobInfo jobInfo) {
        final String initiatorNodeId = jobInfo.getConfig().getInitiatorNodeId();
        
        if (!requestNodeId.equals(initiatorNodeId)) {
            LOGGER.warn("节点[{}]无权取消任务[{}]，只有发起方[{}]才能取消", 
                    requestNodeId, jobInfo.getJob().getUpk().getJobId(), initiatorNodeId);
            throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, "只有任务发起方才能取消任务");
        }
    }

    /**
     * 检查任务状态是否可取消
     * @param job 任务对象
     */
    private void checkJobStatus(final PsiProjectJobDO job) {
        final String currentStatus = job.getStatus();
        final String jobId = job.getUpk().getJobId();
        
        if (CommonJobStatusEnum.SUCCEED.name().equals(currentStatus) || 
            CommonJobStatusEnum.FAILED.name().equals(currentStatus) || 
            CommonJobStatusEnum.CANCELED.name().equals(currentStatus) ||
            CommonJobStatusEnum.STOPPED.name().equals(currentStatus)) {
            LOGGER.warn("任务[{}]当前状态为[{}]，不能取消", jobId, currentStatus);
            throw SecretpadException.of(JobErrorCode.INVALID_JOB_STATUS, 
                "已完成、已失败、已取消或已停止的任务不能取消");
        }
    }

    /**
     * 如果需要，取消Kuscia任务
     * @param job 任务对象
     */
    private void cancelKusciaJobIfNeeded(final PsiProjectJobDO job) {
        final String currentStatus = job.getStatus();
        final String jobId = job.getUpk().getJobId();
        
        // 如果任务正在运行或已审批，需要调用Kuscia API取消底层任务
        if (CommonJobStatusEnum.RUNNING.name().equals(currentStatus) ||
            CommonJobStatusEnum.APPROVE.name().equals(currentStatus) ||
            CommonJobStatusEnum.CREATED.name().equals(currentStatus)) {
            
            LOGGER.info("任务[{}]状态为[{}]，开始调用Kuscia API取消任务", jobId, currentStatus);
            
            // 构建取消请求
            final Job.CancelJobRequest cancelRequest = Job.CancelJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
            
            // 调用Kuscia API取消任务
            final Job.CancelJobResponse response = kusciaGrpcClientAdapter.cancelJob(cancelRequest);
            
            // 检查取消结果
            if (response.getStatus().getCode() != 0) {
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
    private void updateJobStatusToCanceled(final PsiProjectJobDO job) {
        job.setStatus(CommonJobStatusEnum.CANCELED.name());
        job.setGmtModified(LocalDateTime.now());
        psiProjectJobRepository.save(job);
    }

    /**
     * 处理取消任务过程中的异常
     * @param jobId 任务ID
     * @param e 捕获的异常
     */
    private void handleCancelException(final String jobId, final Exception e) {
        LOGGER.error("取消任务[{}]失败", jobId, e);
        
        // 对于Kuscia API调用失败以外的其他异常，使用通用错误码
        if (!(e instanceof SecretpadException)) {
            throw SecretpadException.of(JobErrorCode.JOB_CANCEL_ERROR, "取消任务失败: " + e.getMessage());
        }
        
        throw (SecretpadException) e;
    }

    /**
     * 检查发起方权限
     * @param requestNodeId 请求节点ID
     * @param jobInfo 任务信息
     */
    private void checkInitiatorPermission(final String requestNodeId, final PsiJobInfo jobInfo) {
        final String initiatorNodeId = jobInfo.getConfig().getInitiatorNodeId();
        
        if (!requestNodeId.equals(initiatorNodeId)) {
            LOGGER.warn("节点[{}]无权操作任务[{}]，只有发起方[{}]才能操作", 
                    requestNodeId, jobInfo.getJob().getUpk().getJobId(), initiatorNodeId);
            throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, "只有任务发起方才能操作该任务");
        }
    }

    /**
     * 检查任务状态是否可停止
     * @param job 任务对象
     */
    private void checkJobStopStatus(final PsiProjectJobDO job) {
        final String currentStatus = job.getStatus();
        final String jobId = job.getUpk().getJobId();
        
        // 只有运行中的任务可以停止
        if (!CommonJobStatusEnum.RUNNING.name().equals(currentStatus)) {
            LOGGER.warn("任务[{}]当前状态为[{}]，不能停止，只有运行中的任务才能停止", jobId, currentStatus);
            throw SecretpadException.of(JobErrorCode.INVALID_JOB_STATUS, 
                "只有运行中的任务才能停止");
        }
    }

    /**
     * 检查任务状态是否可继续
     * @param job 任务对象
     */
    private void checkJobRestartStatus(final PsiProjectJobDO job) {
        final String currentStatus = job.getStatus();
        final String jobId = job.getUpk().getJobId();
        
        // 只有已停止或已失败的任务可以重启
        if (!CommonJobStatusEnum.STOPPED.name().equals(currentStatus) && !CommonJobStatusEnum.FAILED.name().equals(currentStatus)) {
            LOGGER.warn("任务[{}]当前状态为[{}]，不能重启，只有已停止或已失败的任务才能重启", jobId, currentStatus);
            throw SecretpadException.of(JobErrorCode.INVALID_JOB_STATUS, 
                "只有已停止或已失败的任务才能重启");
        }
    }

    /**
     * 调用Kuscia API停止任务
     * @param jobId 任务ID
     */
    private void stopKusciaJob(final String jobId) {
        LOGGER.info("开始调用Kuscia API停止任务[{}]", jobId);
        
        // 构建停止请求
        final Job.StopJobRequest stopRequest = Job.StopJobRequest.newBuilder()
            .setJobId(jobId)
            .build();
        
        // 调用Kuscia API停止任务
        final Job.StopJobResponse response = kusciaGrpcClientAdapter.stopJob(stopRequest);
        
        // 检查停止结果
        if (response.getStatus().getCode() != 0) {
            LOGGER.error("Kuscia停止任务[{}]失败: code={}, message={}", 
                jobId, response.getStatus().getCode(), response.getStatus().getMessage());
            
            throw SecretpadException.of(JobErrorCode.JOB_STOP_ERROR, 
                "Kuscia停止任务失败: " + response.getStatus().getMessage());
        }
        
        LOGGER.info("Kuscia成功停止任务[{}]", jobId);
    }

    /**
     * 调用Kuscia API继续任务
     * @param jobId 任务ID
     */
    private void restartKusciaJob(final String jobId) {
        LOGGER.info("开始调用Kuscia API重启任务[{}]", jobId);
        
        // 构建重启请求
        final Job.RestartJobRequest restartRequest = Job.RestartJobRequest.newBuilder()
            .setJobId(jobId)
            .build();
        
        // 调用Kuscia API重启任务
        final Job.RestartJobResponse response = kusciaGrpcClientAdapter.restartJob(restartRequest);
        
        // 检查重启结果
        if (response.getStatus().getCode() != 0) {
            LOGGER.error("Kuscia继续任务[{}]失败: code={}, message={}", 
                jobId, response.getStatus().getCode(), response.getStatus().getMessage());
            
            throw SecretpadException.of(JobErrorCode.JOB_RESTART_ERROR, 
                "Kuscia重启任务失败: " + response.getStatus().getMessage());
        }
        
        LOGGER.info("Kuscia成功重启任务[{}]", jobId);
    }

    /**
     * 更新任务状态为已停止
     * @param job 任务对象
     */
    private void updateJobStatusToStopped(final PsiProjectJobDO job) {
        job.setStatus(CommonJobStatusEnum.STOPPED.name());
        job.setGmtModified(LocalDateTime.now());
        psiProjectJobRepository.save(job);
    }


    /**
     * 更新任务状态为运行中
     * @param job 任务对象
     */
    private void updateJobStatusToRunning(final PsiProjectJobDO job) {
        job.setStatus(CommonJobStatusEnum.RUNNING.name());
        job.setGmtModified(LocalDateTime.now());
        psiProjectJobRepository.save(job);
    }

    /**
     * 处理任务操作过程中的异常
     * @param jobId 任务ID
     * @param e 捕获的异常
     * @param operation 操作名称
     */
    private void handleJobOperationException(final String jobId, final Exception e, final String operation) {
        LOGGER.error("{}任务[{}]失败", operation, jobId, e);
        
        // 对于已包装的异常直接抛出
        if (e instanceof SecretpadException) {
            throw (SecretpadException) e;
        }
        
        // 根据操作类型选择错误码
        JobErrorCode errorCode;
        if ("停止".equals(operation)) {
            errorCode = JobErrorCode.JOB_STOP_ERROR;
        } else if ("重启".equals(operation)) {
            errorCode = JobErrorCode.JOB_RESTART_ERROR;
        } else {
            errorCode = JobErrorCode.JOB_OPERATION_ERROR;
        }
        
        throw SecretpadException.of(errorCode, operation + "任务失败: " + e.getMessage());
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