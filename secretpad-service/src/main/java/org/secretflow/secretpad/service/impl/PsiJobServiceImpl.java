package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.errorcode.GraphErrorCode;
import org.secretflow.secretpad.common.errorcode.PsiJobErrorCode;
import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.*;
import org.secretflow.secretpad.common.constant.KusciaDataSourceConstants;
import org.secretflow.secretpad.manager.integration.node.AbstractNodeManager;
import org.secretflow.secretpad.manager.integration.noderoute.AbstractNodeRouteManager;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.model.psi.*;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.util.AutonomyNodeRouteUtil;
import org.secretflow.secretpad.common.constant.PsiJobConstants;
import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.service.job.JobChain;
import org.secretflow.secretpad.service.job.chain.AbstractJobHandler;
import org.secretflow.secretpad.service.model.graph.StartCommonJobVO;
import org.secretflow.secretpad.service.model.psi.PsiJobListVO;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.persistence.entity.VoteRequestDO;
import org.secretflow.secretpad.persistence.entity.VoteInviteDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.InstDO;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.InstRepository;
import org.secretflow.secretpad.persistence.repository.VoteRequestRepository;


import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.stream.Collectors;

import java.util.*;
import jakarta.annotation.Resource;
/**
 * PSI任务服务实现类
 *
 * @author yangfangfan
 * @date 2025/03/10
 */
@Service
public class PsiJobServiceImpl implements PsiJobService {

    private final static Logger LOGGER = LoggerFactory.getLogger(PsiJobServiceImpl.class);

    @Autowired
    private PsiProjectJobRepository psiProjectJobRepository;

    @Autowired
    private PsiJobConfigRepository psiJobConfigRepository;
    
    @Autowired
    private PsiDatatableRepository psiDatatableRepository;
    
    @Autowired
    private NodeRepository nodeRepository;

    @Autowired
    private AbstractNodeManager nodeManager;

    @Autowired
    private AbstractNodeRouteManager nodeRouteManager;
    
    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProjectJobLogService projectJobLogService;

    @Resource
    private List<AbstractJobHandler> jobHandlers;

    @Value("${secretpad.platform-type:EDGE}")   
    private String platformType;
    
    @Value("${secretpad.node.id:}")
    private String localNodeId;

    /**
     * 创建PSI任务
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreatePsiJobVO createPsiJob(CreatePsiJobRequest request) {
        // 1、检查节点和路由健康状态
        verifyPsiNodeAndRouteHealthy(request.getInitiatorNodeId(), request.getPartnerNodeId());
        // 2、生成任务ID
        String jobId = UUIDUtils.random(8);
        
        // 3、检测数据表是否存在，检测任务参与方是否授权数据给任务发起方
        checkDataTable(jobId, request.getInitiatorNodeId(), request.getInitiatorDatatableId(), 
                request.getPartnerNodeId(), request.getPartnerDatatableId());

        // 验证PSI节点定义
        validatePsiNodeDef(request.getNodeInfo().getNodeDef());
        
        
        try {
            // 4、创建并保存PSI任务基本信息
            PsiProjectJobDO psiJob = PsiProjectJobDO.builder()
                    .upk(new PsiProjectJobDO.UPK(jobId, "PSI"))
                    .name(request.getName())
                    .description(request.getDescription())
                    .status(CommonJobStatusEnum.PENDING_APPROVAL.name())
                    .build();
            psiProjectJobRepository.save(psiJob);
            
            // 5、保存PSI任务配置
            savePsiJobConfig(jobId, request);
            
            // 6、返回创建结果
            CreatePsiJobVO createPsiJobVO = CreatePsiJobVO.builder()
                    .jobId(jobId)
                    .name(request.getName())
                    .build();
            
            LOGGER.info("PSI任务创建成功: {}", jobId);
            projectJobLogService.addJobLog(jobId, "PSI", "PSI任务创建成功",  
                ProjectJobLogService.LogLevel.INFO, ProjectJobLogService.TaskPhase.CREATION, request.getPartnerNodeId());
            return createPsiJobVO;
            
        } catch (Exception e) {
            LOGGER.error("PSI任务创建失败", e);
            projectJobLogService.addJobLog(jobId, "PSI", "PSI任务创建失败, error: " + e.getMessage(),  
                ProjectJobLogService.LogLevel.ERROR, ProjectJobLogService.TaskPhase.CREATION, request.getPartnerNodeId());
            throw SecretpadException.of(PsiJobErrorCode.PSI_JOB_CREATE_ERROR, e.getMessage());
    
        }
    }

    @Override
    public StartCommonJobVO startPsiJob(StartPsiJobRequest request) {
        LOGGER.info("开始执行PSI任务: {}", request.getJobId());
        
        try {
            // 1. 检查任务是否存在
            Optional<PsiProjectJobDO> jobOptional = psiProjectJobRepository.findByJobId(request.getJobId());
            if (jobOptional.isEmpty()) {
                LOGGER.error("找不到PSI任务: {}", request.getJobId());
                throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "找不到任务: " + request.getJobId());
            }
            PsiProjectJobDO jobDO = jobOptional.get();

            // 2. 检查任务状态是否为已审批
            if (!CommonJobStatusEnum.APPROVE.name().equals(jobDO.getStatus())) {
                LOGGER.error("PSI任务状态不正确，无法启动. jobId={}, 当前状态={}", request.getJobId(), jobDO.getStatus());
                throw SecretpadException.of(JobErrorCode.JOB_STATUS_ERROR, "任务必须是已审批状态才能启动，当前状态: " + jobDO.getStatus());
            }

            // 3. 检查任务配置
            Optional<PsiJobConfigDO> configOptional = psiJobConfigRepository.findByJobId(request.getJobId());
            if (configOptional.isEmpty()) {
                LOGGER.error("找不到PSI任务配置: {}", request.getJobId());
                throw SecretpadException.of(JobErrorCode.JOB_CONFIG_NOT_FOUND, "找不到任务配置");
            }
            
            PsiJobConfigDO config = configOptional.get();
            
            // 4. 校验节点权限
            if (!request.getNodeId().equals(localNodeId) && !request.getNodeId().equals(config.getInitiatorNodeId())) {
                LOGGER.error("节点无权执行此任务. 节点ID={}, 本地节点={}, 发起方节点={}", 
                        request.getNodeId(), localNodeId, config.getInitiatorNodeId());
                throw SecretpadException.of(JobErrorCode.JOB_NODE_NOT_AUTHORIZED, 
                    "只有本地节点或任务发起方节点可以执行此任务");
            }

            // 构建并执行任务责任链
            JobChain jobChain = new JobChain(jobHandlers);
            jobChain.proceed(request.getJobId());
            
            // 返回任务ID
            String taskId = "psi-task-" + request.getJobId();
            return new StartCommonJobVO(request.getJobId(), taskId);
            
        } catch (Exception e) {
            LOGGER.error("启动PSI任务失败: {}", request.getJobId(), e);
            throw SecretpadException.of(JobErrorCode.JOB_START_ERROR, e.getMessage());
        }
    }

    /**
     * 检查数据表权限和有效性
     */
    private void checkDataTable(String jobId, String initiatorNodeId, String initiatorTableId, 
                               String partnerNodeId, String partnerTableId) {
        LOGGER.info("检查PSI数据表: 发起方={}, 表ID={}, 参与方={}, 表ID={}", 
                initiatorNodeId, initiatorTableId, partnerNodeId, partnerTableId);
                
        // 1. 检查参与方数据表是否存在
        Optional<PsiDatatableDO> partnerTableOpt = psiDatatableRepository.findByDtIdAndNodeId(partnerTableId, partnerNodeId);
        if (partnerTableOpt.isEmpty()) {
            projectJobLogService.addJobLog(jobId, "PSI", "参与方数据表不存在: " + partnerNodeId + ", 表ID: " + partnerTableId,  
                ProjectJobLogService.LogLevel.ERROR, ProjectJobLogService.TaskPhase.CREATION, partnerNodeId);
            throw SecretpadException.of(PsiJobErrorCode.DATA_TABLE_NOT_FOUND, 
                "参与方数据表不存在: " + partnerNodeId + ", 表ID: " + partnerTableId);
        }
        
        // 2. 检查参与方是否授权数据给发起方
        Optional<PsiDatatableDO> initiatorTableOpt = psiDatatableRepository.findByDtIdAndNodeIdAndGrandId(partnerTableId, partnerNodeId, initiatorNodeId);
        if (initiatorTableOpt.isEmpty()) {
            projectJobLogService.addJobLog(jobId, "PSI", "参与方未授权数据表给发起方: 参与方=" + partnerNodeId + ", 发起方=" + initiatorNodeId,  
                ProjectJobLogService.LogLevel.ERROR, ProjectJobLogService.TaskPhase.CREATION, partnerNodeId);
            throw SecretpadException.of(PsiJobErrorCode.DATA_TABLE_NOT_AUTHORIZED, 
                "参与方未授权数据表给发起方: 参与方=" + partnerNodeId + ", 发起方=" + initiatorNodeId);
        }
        
        // 3. 检查发起方数据表是否存在
        initiatorTableOpt = psiDatatableRepository.findByDtIdAndNodeId(initiatorTableId, initiatorNodeId);
        if (initiatorTableOpt.isEmpty()) {
            projectJobLogService.addJobLog(jobId, "PSI", "发起方数据表不存在: " + initiatorNodeId + ", 表ID: " + initiatorTableId,  
                ProjectJobLogService.LogLevel.ERROR, ProjectJobLogService.TaskPhase.CREATION, initiatorNodeId);
            throw SecretpadException.of(PsiJobErrorCode.DATA_TABLE_NOT_FOUND, 
                "发起方数据表不存在: " + initiatorNodeId + ", 表ID: " + initiatorTableId);
        }
        
        // 4. 检查同一数据表是否被用于两个节点（这通常不合法）
        if (initiatorTableId.equals(partnerTableId) && initiatorNodeId.equals(partnerNodeId)) {
            projectJobLogService.addJobLog(jobId, "PSI", "发起方和参与方不能使用同一个数据表",  
                ProjectJobLogService.LogLevel.ERROR, ProjectJobLogService.TaskPhase.CREATION, initiatorNodeId);
            throw SecretpadException.of(PsiJobErrorCode.INVALID_DATA_TABLE_CONFIG, 
                "发起方和参与方不能使用同一个数据表");
        }
        
        LOGGER.info("PSI数据表检查通过");
    }
    
    /**
     * 验证PSI节点定义
     */
    private void validatePsiNodeDef(PsiNodeInfo.NodeDef nodeDef) {
        if (nodeDef == null) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, "PSI节点定义不能为空");
        }
        
        // 1. 检查必需的基本属性路径
        for (String path : PsiJobConstants.REQUIRED_ATTR_PATHS) {
            if (!nodeDef.getAttrPaths().contains(path)) {
                throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                    "PSI节点定义缺少必要属性路径: " + path);
            }
        }
        
        // 2. 检查并验证协议类型
        String protocol = extractProtocol(nodeDef);
        if (protocol == null || !PsiJobConstants.ProtocolEnum.isValid(protocol)) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                "无效的PSI协议类型: " + protocol);
        }
        
        // 3. 针对特定协议类型的额外验证
        if (PsiJobConstants.ProtocolEnum.PROTOCOL_ECDH.getValue().equals(protocol)) {
            // 3.1 检查ECDH协议特有的属性路径
            for (String path : PsiJobConstants.REQUIRED_ECDH_ATTR_PATHS) {
                if (!nodeDef.getAttrPaths().contains(path)) {
                    throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                        "使用ECDH协议缺少必要属性路径: " + path);
                }
            }
            
            // 3.2 验证曲线类型
            String curveType = extractCurveType(nodeDef);
            if (curveType == null || !PsiJobConstants.CurveTypeEnum.isValid(curveType)) {
                throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                    "使用ECDH协议时曲线类型无效: " + curveType);
            }
        }
        
        // 4. 验证连接类型
        String joinType = extractJoinType(nodeDef);
        if (joinType != null && !PsiJobConstants.JoinTypeEnum.isValid(joinType)) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                "无效的连接类型: " + joinType);
        }
        
        // 5. 对左连接(left_join)的特殊验证
        if (PsiJobConstants.JoinTypeEnum.LEFT_JOIN.getValue().equals(joinType)) {
            // 检查是否指定了left_side参数
            String leftSide = extractLeftSide(nodeDef);
            if (leftSide == null || leftSide.isEmpty()) {
                throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                    "使用左连接(left_join)时必须指定左侧节点(left_side)");
            }
        }
        
        // 6. 验证接收方列表
        List<String> receiverParties = extractReceiverParties(nodeDef);
        if (receiverParties == null || receiverParties.isEmpty()) {
            throw SecretpadException.of(PsiJobErrorCode.INVALID_PSI_NODE_DEF, 
                "接收方列表不能为空");
        }
        
        LOGGER.info("PSI节点定义验证通过: 协议={}, 连接类型={}", protocol, joinType);
    }
    
    /**
     * 保存PSI任务配置
     */
    @SuppressWarnings("unchecked")
    private void savePsiJobConfig(String jobId, CreatePsiJobRequest request) throws Exception {
        PsiNodeInfo nodeInfo = request.getNodeInfo();
        PsiNodeInfo.NodeDef nodeDef = nodeInfo.getNodeDef();
        
        // 从节点定义中获取domain和version
        String domain = nodeDef.getDomain();
        String version = nodeDef.getVersion();
        
        // 默认接收方为所有参与节点，如果未指定
        List<String> receiverParties = request.getReceiverParties();
        if (receiverParties == null || receiverParties.isEmpty()) {
            receiverParties = List.of(request.getInitiatorNodeId(), request.getPartnerNodeId());
        }
        
        // 将收件人列表转为JSON
        String receiverPartiesJson = objectMapper.writeValueAsString(receiverParties);
        
        // 处理节点定义属性
        List<Map<String, Object>> cleanedAttrs = cleanNodeDefAttrs(nodeDef.getAttrs());
        nodeDef.setAttrs(null); // 清空原始attrs避免重复序列化

        // 将节点定义转为JSON，使用特殊处理后的attrs
        Map<String, Object> nodeDefMap = objectMapper.convertValue(nodeDef, Map.class);
        nodeDefMap.put("attrs", cleanedAttrs);
        String nodeDefJson = objectMapper.writeValueAsString(nodeDefMap);
        
        String attrPathsJson = objectMapper.writeValueAsString(nodeDef.getAttrPaths());
        
        // 构建数据源配置
        String sfDatasourceConfigJson = buildSfDatasourceConfig(jobId, request);
        
        // 构建输入ID列表 - 这是参与方和发起方的数据表ID
        List<String> sfInputIds = List.of(
            request.getInitiatorDatatableId(),
            request.getPartnerDatatableId()
        );
        String sfInputIdsJson = objectMapper.writeValueAsString(sfInputIds);
        
        // 构建输出文件路径列表 - 按照"psi-{nodeId}-{jobId}.csv"的格式
        List<String> sfOutputUris = List.of(
            "psi-" + request.getInitiatorNodeId() + "-" + jobId + ".csv",
            "psi-" + request.getPartnerNodeId() + "-" + jobId + ".csv"
        );
        String sfOutputUrisJson = objectMapper.writeValueAsString(sfOutputUris);
        
        // 构建输出ID列表 - 按照"psi-{nodeId}-{jobId}"的格式
        List<String> sfOutputIds = List.of(
            "psi-" + request.getInitiatorNodeId() + "-" + jobId,
            "psi-" + request.getPartnerNodeId() + "-" + jobId
        );
        String sfOutputIdsJson = objectMapper.writeValueAsString(sfOutputIds);
        
        // 创建并保存配置 - 使用Factory和UPK
        PsiJobConfigDO config = PsiJobConfigDO.Factory.newConfig(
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
        config.setSfOutputIds(sfOutputIdsJson);
        config.setSfOutputUris(sfOutputUrisJson);
                
        psiJobConfigRepository.save(config);
    }
    
    /**
     * 清理节点定义属性，移除null值并修正字段名
     */
    private List<Map<String, Object>> cleanNodeDefAttrs(List<PsiNodeInfo.Attr> attrs) {
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (PsiNodeInfo.Attr attr : attrs) {
            Map<String, Object> cleanAttr = new HashMap<>();
            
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
    private String buildSfDatasourceConfig(String jobId, CreatePsiJobRequest request) throws Exception {
        // 构建数据源配置Map
        Map<String, Map<String, String>> sfDatasourceConfig = new HashMap<>();
        
        // 添加发起方数据源
        Map<String, String> initiatorSource = new HashMap<>();
        initiatorSource.put("id", KusciaDataSourceConstants.DEFAULT_DATA_SOURCE);
        sfDatasourceConfig.put(request.getInitiatorNodeId(), initiatorSource);
        
        // 添加参与方数据源
        Map<String, String> partnerSource = new HashMap<>();
        partnerSource.put("id", KusciaDataSourceConstants.DEFAULT_DATA_SOURCE);
        sfDatasourceConfig.put(request.getPartnerNodeId(), partnerSource);
        
        // 转换为JSON字符串
        return objectMapper.writeValueAsString(sfDatasourceConfig);
    }

    /**
     * 从节点定义中提取协议类型
     */
    private String extractProtocol(PsiNodeInfo.NodeDef nodeDef) {
        int protocolIndex = nodeDef.getAttrPaths().indexOf("protocol");
        if (protocolIndex >= 0 && protocolIndex < nodeDef.getAttrs().size()) {
            PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(protocolIndex);
            if (attr != null && attr.getS() != null) {
                return attr.getS();
            }
        }
        return null;
    }

    /**
     * 从节点定义中提取连接类型
     */
    private String extractJoinType(PsiNodeInfo.NodeDef nodeDef) {
        int joinTypeIndex = nodeDef.getAttrPaths().indexOf("join_type");
        if (joinTypeIndex >= 0 && joinTypeIndex < nodeDef.getAttrs().size()) {
            PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(joinTypeIndex);
            if (attr != null && attr.getS() != null) {
                return attr.getS();
            }
        }
        return "inner_join"; // 默认使用内连接
    }

    /**
     * 从节点定义中提取曲线类型
     */
    private String extractCurveType(PsiNodeInfo.NodeDef nodeDef) {
        int indexPath = nodeDef.getAttrPaths().indexOf("protocol/PROTOCOL_ECDH");
        if (indexPath >= 0 && indexPath < nodeDef.getAttrs().size()) {
            PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(indexPath);
            if (attr != null && attr.getS() != null) {
                return attr.getS();
            }
        }
        return null;
    }

    /**
     * 从节点定义中提取左侧节点ID
     */
    private String extractLeftSide(PsiNodeInfo.NodeDef nodeDef) {
        int indexPath = nodeDef.getAttrPaths().indexOf("join_type/left_join/left_side");
        if (indexPath >= 0 && indexPath < nodeDef.getAttrs().size()) {
            PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(indexPath);
            if (attr != null && attr.getSs() != null && !attr.getSs().isEmpty()) {
                return attr.getSs().get(0);
            }
        }
        return null;
    }

    /**
     * 从节点定义中提取接收方列表
     */
    private List<String> extractReceiverParties(PsiNodeInfo.NodeDef nodeDef) {
        int indexPath = nodeDef.getAttrPaths().indexOf("receiver_parties");
        if (indexPath >= 0 && indexPath < nodeDef.getAttrs().size()) {
            PsiNodeInfo.Attr attr = nodeDef.getAttrs().get(indexPath);
            if (attr != null && attr.getSs() != null) {
                return attr.getSs();
            }
        }
        return null;
    }

    /**
     * 验证节点和路由健康状态
     * 
     * @param initiatorNodeId 发起方节点ID
     * @param partnerNodeId 参与方节点ID
     * @throws SecretpadException 如果节点不存在或路由不可用
     */
    private void verifyPsiNodeAndRouteHealthy(String initiatorNodeId, String partnerNodeId) {
        LOGGER.info("PSI任务节点健康检查: 发起方={}, 参与方={}", initiatorNodeId, partnerNodeId);
        
        // 创建参与方集合
        Set<String> parties = new HashSet<>();
        parties.add(initiatorNodeId);
        parties.add(partnerNodeId);
        
        // 如果是自治模式
        if (PlatformTypeEnum.AUTONOMY.name().equals(platformType)) {
            // 单边任务不需要检查
            if (parties.size() == 1) {
                return;
            }
            
            // 获取当前机构的节点ID列表
            Set<String> instNodeIds = nodeRepository.findByInstId(UserContext.getUser().getOwnerId())
                    .stream()
                    .map(NodeDO::getNodeId)
                    .collect(Collectors.toSet());
            
            // 保留同时存在于parties和instNodeIds中的节点
            instNodeIds.retainAll(parties);
            
            // 获取自治节点路由信息
            Map<String, List<AutonomyNodeRouteUtil.AutonomySourceNodeRouteInfo>> autonomySelfDstNodeRouteInfoMap = 
                    AutonomyNodeRouteUtil.getAutonomySelfDstNodeRouteInfoMap();
            
            // 过滤出当前机构的节点路由信息
            Map<String, List<AutonomyNodeRouteUtil.AutonomySourceNodeRouteInfo>> filterAutonomySelfDstNodeRouteInfoMap = 
                    autonomySelfDstNodeRouteInfoMap.entrySet().stream()
                    .filter(entry -> instNodeIds.contains(entry.getKey()))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
            
            // 检查每个参与方的路由
            for (String party : parties) {
                if (!filterAutonomySelfDstNodeRouteInfoMap.containsKey(party)) {
                    boolean routeFound = false;
                    
                    // 检查是否存在从该节点到其他节点的路由
                    for (Map.Entry<String, List<AutonomyNodeRouteUtil.AutonomySourceNodeRouteInfo>> entry : 
                            filterAutonomySelfDstNodeRouteInfoMap.entrySet()) {
                        
                        Optional<AutonomyNodeRouteUtil.AutonomySourceNodeRouteInfo> nodeRouteInfoOptional = 
                                entry.getValue().stream()
                                .filter(e -> StringUtils.equals(e.getSourceNodeId(), party))
                                .findAny();
                        
                        if (nodeRouteInfoOptional.isPresent()) {
                            routeFound = true;
                            
                            // 检查路由是否可用
                            if (!nodeRouteInfoOptional.get().isSourceToDstIsAvailable()) {
                                throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_ROUTE_NOT_EXISTS, 
                                        party + "->" + entry.getKey());
                            }
                            break;
                        }
                    }
                    
                    if (!routeFound) {
                        throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_ROUTE_NOT_EXISTS, 
                                party + "-> " + parties);
                    }
                }
            }
            
            return;
        }
        
        // 中心化模式下的检查
        // 检查每个节点是否可用
        parties.forEach(node -> {
            if (!nodeManager.checkNodeReady(node)) {
                NodeDO nodeDO = nodeRepository.findByNodeId(node);
                String nodeName = nodeDO != null ? nodeDO.getName() : node;
                throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_NOT_EXISTS, nodeName);
            }
        });
        
        // 检查节点间的路由是否可用
        if (!initiatorNodeId.equals(partnerNodeId) && 
                !nodeRouteManager.checkNodeRouteReady(initiatorNodeId, partnerNodeId, localNodeId)) {
            
            NodeDO initiatorNodeDO = nodeRepository.findByNodeId(initiatorNodeId);
            NodeDO partnerNodeDO = nodeRepository.findByNodeId(partnerNodeId);
            
            String initiatorName = initiatorNodeDO != null ? initiatorNodeDO.getName() : initiatorNodeId;
            String partnerName = partnerNodeDO != null ? partnerNodeDO.getName() : partnerNodeId;
            
            throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_ROUTE_NOT_EXISTS, 
                    initiatorName + "->" + partnerName);
        }
        
        // 检查反向路由
        if (!initiatorNodeId.equals(partnerNodeId) && 
                !nodeRouteManager.checkNodeRouteReady(partnerNodeId, initiatorNodeId, localNodeId)) {
            
            NodeDO initiatorNodeDO = nodeRepository.findByNodeId(initiatorNodeId);
            NodeDO partnerNodeDO = nodeRepository.findByNodeId(partnerNodeId);
            
            String initiatorName = initiatorNodeDO != null ? initiatorNodeDO.getName() : initiatorNodeId;
            String partnerName = partnerNodeDO != null ? partnerNodeDO.getName() : partnerNodeId;
            
            throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_ROUTE_NOT_EXISTS, 
                    partnerName + "->" + initiatorName);
        }
        
        LOGGER.info("PSI任务节点健康检查通过");
    }

    @Override
    public PsiJobListVO listPsiJobs() {
        LOGGER.info("查询PSI任务列表");
        
        // 获取当前用户信息
        UserContextDTO user = UserContext.getUser();
        String userId = user.getOwnerId();
        
        // 查询所有PSI任务
        List<PsiProjectJobDO> psiJobs = psiProjectJobRepository.findAll();
        
        // 如果是边缘节点用户，只显示与该节点相关的任务
        if (UserOwnerTypeEnum.EDGE.equals(user.getOwnerType())) {
            // 筛选出与当前节点相关的任务
            psiJobs = psiJobs.stream()
                    .filter(job -> {
                        Optional<PsiJobConfigDO> configOpt = psiJobConfigRepository.findByJobId(job.getUpk().getJobId());
                        return configOpt.map(config -> 
                               userId.equals(config.getInitiatorNodeId()) || 
                               userId.equals(config.getPartnerNodeId())
                        ).orElse(false);
                    })
                    .collect(Collectors.toList());
        }
        
        // 转换为VO
        List<PsiJobListVO.PsiJobItemVO> psiJobItemVOs = psiJobs.stream()
                .map(this::convertToJobItemVO)
                .collect(Collectors.toList());
        
        return PsiJobListVO.builder()
                .psiJobs(psiJobItemVOs)
                .build();
    }

    /**
     * 将PSI任务DO转换为VO
     */
    private PsiJobListVO.PsiJobItemVO convertToJobItemVO(PsiProjectJobDO psiJob) {
        String jobId = psiJob.getUpk().getJobId();
        
        // 获取任务配置
        Optional<PsiJobConfigDO> configOpt = psiJobConfigRepository.findByJobId(jobId);
        if (configOpt.isEmpty()) {
            LOGGER.warn("PSI任务配置不存在: jobId={}", jobId);
            return null;
        }
        
        PsiJobConfigDO config = configOpt.get();
        
        // 获取参与节点信息
        String initiatorNodeId = config.getInitiatorNodeId();
        String partnerNodeId = config.getPartnerNodeId();
        List<String> nodeIds = Arrays.asList(initiatorNodeId, partnerNodeId);
        
        // 查询节点信息
        List<NodeDO> nodes = nodeRepository.findAllById(nodeIds);
        Map<String, NodeDO> nodeMap = nodes.stream()
                .collect(Collectors.toMap(NodeDO::getNodeId, node -> node));
        
        // 构建节点VO列表
        List<PsiJobListVO.NodeVO> nodeVOs = nodes.stream()
                .map(node -> PsiJobListVO.NodeVO.builder()
                        .nodeId(node.getNodeId())
                        .nodeName(node.getName())
                        .nodeType(node.getType())
                        .datatables(null)
                        .build())
                .collect(Collectors.toList());
        
        // 获取机构信息
        List<String> instIds = nodes.stream()
                .map(NodeDO::getInstId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        
        List<InstDO> insts = instRepository.findByInstIdIn(instIds);
        
        // 构建机构VO列表
        List<PsiJobListVO.InstVO> instVOs = insts.stream()
                .map(inst -> PsiJobListVO.InstVO.builder()
                        .instId(inst.getInstId())
                        .instName(inst.getName())
                        .build())
                .collect(Collectors.toList());
        
        // 获取投票ID
        String voteId = null;
        List<VoteRequestDO> voteRequests = voteRequestRepository.findByType("COMMON_JOB_CREATE");
        for (VoteRequestDO voteRequest : voteRequests) {
            // 解析投票详情，查找包含此jobId的投票
            if (voteRequest.getJobId() != null && voteRequest.getJobId().equals(jobId)) {
                voteId = voteRequest.getVoteID();
                break;
            }
        }
        
        // 获取接收方授权列表
        List<String> receiverParties = config.getReceiverParties();
        
        // 构建并返回任务VO
        return PsiJobListVO.PsiJobItemVO.builder()
                .jobId(jobId)
                .name(psiJob.getName())
                .description(psiJob.getDescription())
                .status(psiJob.getStatus())
                .startTime(psiJob.getStartTime() != null ? DateTimes.toRfc3339(psiJob.getStartTime()) : null)
                .finishedTime(psiJob.getFinishedTime() != null ? DateTimes.toRfc3339(psiJob.getFinishedTime()) : null)
                .voteId(voteId)
                .nodes(nodeVOs)
                .insts(instVOs)
                .receiverParties(receiverParties)
                .build();
    }

} 