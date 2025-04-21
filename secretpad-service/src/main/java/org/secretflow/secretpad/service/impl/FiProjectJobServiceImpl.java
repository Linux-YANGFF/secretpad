package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.errorcode.DatatableErrorCode;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.UUIDUtils;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.model.fi.CreateFiProjectJobRequest;
import org.secretflow.secretpad.service.model.fi.CreateFiProjectJobVO;
import org.secretflow.secretpad.service.util.NodeRouteValidationUtils;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.ProjectDO;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.ProjectRepository;
import org.secretflow.secretpad.persistence.repository.ProjectModelPackRepository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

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
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    private final ObjectMapper objectMapper = new ObjectMapper();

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
        ProjectDO sourceProject = projectRepository.findById(request.getSourceProjectId())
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

} 