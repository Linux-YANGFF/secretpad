package org.secretflow.secretpad.service.job.chain;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.ProjectModelPackRepository;
import org.secretflow.secretpad.service.FiServingService;
import org.secretflow.secretpad.service.ModelManagementService;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;
import org.secretflow.secretpad.service.model.serving.ResourceVO;
import org.secretflow.secretpad.service.model.fi.CreateFiProjectJobRequest;
import org.secretflow.secretpad.service.serving.ServingChain;
import org.secretflow.secretpad.service.serving.context.ServingContextDTO;
import org.springframework.context.ApplicationEventPublisher;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 联合预测执行处理器 - 当PSI阶段完成后，自动执行预测任务
 * 
 * @author yangfangfan
 * @date 2025/04/21
 */
@Slf4j
@Component
public class FiPredictionHandler extends AbstractJobHandler {

    @Resource
    private FiProjectJobRepository fiProjectJobRepository;

    @Resource
    private FiJobConfigRepository fiJobConfigRepository;
    
    @Resource
    private ProjectModelPackRepository projectModelPackRepository;
    
    @Resource
    private FiServingService fiServingService;

    @Resource
    private ProjectJobLogService projectJobLogService;

    @Resource
    private ModelManagementService modelManagementService;

    @Resource
    private ApplicationEventPublisher eventPublisher;
    
    @Resource
    private ServingChain servingChain;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void doHandler(String jobId, String projectId) {
        // 只处理联合预测任务
        if (!DatatableConstants.FI_PROJECT_ID.equals(projectId)) {
            if (next != null) {
                next.doHandler(jobId, projectId);
            }
            return;
        }
        // 记录当前状态用于事件发布
        String fromStatus = null;
        
        try {
            // 查找任务
            Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
            if (jobOptional.isEmpty()) {
                log.error("找不到联合预测任务: {}", jobId);
                throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS, "找不到联合预测任务: " + jobId);
            }

            FiProjectJobDO jobDO = jobOptional.get();
            fromStatus = jobDO.getStatus(); // 保存原始状态
            
            // 仅处理FI_PSI_COMPLETED状态的任务
            if (!CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(jobDO.getStatus())) {
                log.debug("任务状态不是FI_PSI_COMPLETED，不需要执行模型推理: {}, 当前状态: {}", jobId, jobDO.getStatus());
                
                // 继续处理链
                if (next != null) {
                    next.doHandler(jobId, projectId);
                }
                return;
            }
            
            // 查询任务配置
            Optional<FiJobConfigDO> configOptional = fiJobConfigRepository.findByJobId(jobId);
            if (configOptional.isEmpty()) {
                log.error("找不到联合预测任务配置: {}", jobId);
                throw SecretpadException.of(JobErrorCode.JOB_CONFIG_NOT_FOUND, "找不到联合预测任务配置");
            }
            
            FiJobConfigDO config = configOptional.get();
            
            // 记录日志
            projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, projectId, "开始执行模型推理阶段");
            
            try {
                // 执行模型预测
                executeModelPrediction(jobId, jobDO, config);
                projectJobLogService.addJobLog(ProjectJobLogService.LogLevel.INFO, jobId, projectId, "模型推理阶段执行成功，任务完成");
                // 更新任务状态为成功
                updateJobStatusAndPublishEvent(jobDO, CommonJobStatusEnum.SUCCEED.name(), fromStatus, null);
            } catch (Exception e) {
                log.error("联合预测任务模型推理阶段执行失败: ", e);
                throw e;
            }
            
            // 继续处理链
            if (next != null) {
                next.doHandler(jobId, projectId);
            }
            
        } catch (Exception e) {
            log.error("联合预测任务处理失败: {}", e.getMessage(), e);
            // 获取任务，更新状态为FAILED
            Optional<FiProjectJobDO> jobOptional = fiProjectJobRepository.findByJobId(jobId);
            if (jobOptional.isPresent()) {
                FiProjectJobDO job = jobOptional.get();
                updateJobStatusAndPublishEvent(job, CommonJobStatusEnum.FAILED.name(), fromStatus, e.getMessage());
            }
            throw e;
        }
    }
    
    /**
     * 执行模型预测
     */
    private void executeModelPrediction(String jobId, FiProjectJobDO jobDO, FiJobConfigDO config) {
        // 获取模型ID
        String modelId = config.getModelId();
        if (!StringUtils.hasText(modelId)) {
            throw SecretpadException.of(JobErrorCode.INVALID_PARAM, "模型ID不能为空");
        }
        
        String sourceProjectId = config.getSourceProjectId();
        String initiatorNodeId = config.getInitiatorNodeId();
        String partnerNodeId = config.getPartnerNodeId();
        String resultColumnName = config.getResultColumns();

        // 构建预测请求
        PredictModelServingRequest request;
        
        // 获取并解析参与方配置
        if (!StringUtils.hasText(config.getPartyConfig())) {
            throw SecretpadException.of(JobErrorCode.INVALID_PARAM, "参与方配置不能为空");
        }
        
        try {
            // 解析前端传递的配置
            List<CreateFiProjectJobRequest.PartyConfig> partyConfigs = 
                objectMapper.readValue(config.getPartyConfig(), 
                objectMapper.getTypeFactory().constructCollectionType(List.class, CreateFiProjectJobRequest.PartyConfig.class));
            
            // 将前端PartyConfig转换为PredictModelServingRequest.PartyConfig
            List<PredictModelServingRequest.PartyConfig> servingPartyConfigs = new ArrayList<>();
            for (CreateFiProjectJobRequest.PartyConfig frontendConfig : partyConfigs) {
                PredictModelServingRequest.PartyConfig servingConfig = new PredictModelServingRequest.PartyConfig();
                
                // 复制基本属性
                servingConfig.setNodeId(frontendConfig.getNodeId());
                servingConfig.setJoinId(frontendConfig.getJoinId());
                servingConfig.setResources(frontendConfig.getResources());
                
                // 设置PSI输出文件名
                String outputFile = DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + initiatorNodeId + "-" + jobId + "-output";
                servingConfig.setFeaturesCscFileName(outputFile);
                
                // 转换特征配置
                if (frontendConfig.getFeatures() != null) {
                    List<PredictModelServingRequest.PartyConfig.Feature> servingFeatures = new ArrayList<>();
                    for (CreateFiProjectJobRequest.PartyConfig.Feature frontendFeature : frontendConfig.getFeatures()) {
                        PredictModelServingRequest.PartyConfig.Feature servingFeature = 
                            new PredictModelServingRequest.PartyConfig.Feature();
                        servingFeature.setOfflineName(frontendFeature.getOfflineName());
                        servingFeature.setOnlineName(frontendFeature.getOnlineName());
                        servingFeatures.add(servingFeature);
                    }
                    servingConfig.setFeatures(servingFeatures);
                }
                
                servingPartyConfigs.add(servingConfig);
            }
            
            // 构建请求
            request = new PredictModelServingRequest();
            request.setModelId(modelId);
            request.setProjectId(sourceProjectId);
            request.setResListName(resultColumnName);
            request.setPartyConfigs(servingPartyConfigs);
            
        } catch (Exception e) {
            log.error("解析参与方配置失败: ", e);
            throw SecretpadException.of(JobErrorCode.INVALID_PARAM, "解析参与方配置失败: " + e.getMessage());
        }
        
        try {
            // 调用预测服务
            ServingContextDTO context = ServingContextDTO.builder()
                .projectId(request.getProjectId())
                .modelId(request.getModelId())
                .jobId(jobId)
                .servingId(jobId)
                .resultName(resultColumnName)
                .initiatorNodeId(initiatorNodeId)
                .partnerNodeId(partnerNodeId)
                .partyConfigs(request.getPartyConfigs())
                .build();

            log.info("执行联合预测任务模型推理: jobId={}, modelId={}", jobId, modelId);
            ServingContextDTO resultContext = servingChain.proceed(context);

            // TODO: 失败后更新数据库状态
            if (resultContext.isError()) {
                throw SecretpadException.of(JobErrorCode.JOB_SERVICE_ERROR, 
                        "执行联合预测失败: " + resultContext.getErrorMessage());
            }

        } catch (Exception e) {
            log.error("联合预测任务执行失败: ", e);
            // 重新抛出原始异常
            throw e;
        }
    }
    
    /**
     * 更新任务状态
     */
    private void updateJobStatusAndPublishEvent(FiProjectJobDO jobDO, String toStatus, String fromStatus, String errMsg) {
        // 更新状态
        jobDO.setStatus(toStatus);
        
        // 设置错误信息toStatus
        if (errMsg != null) {
            jobDO.setErrMsg(errMsg);
        }
        
        // 如果是成功或失败状态，设置完成时间
        if (CommonJobStatusEnum.SUCCEED.name().equals(toStatus) || 
            CommonJobStatusEnum.FAILED.name().equals(toStatus)) {
            jobDO.setFinishedTime(LocalDateTime.now());
        }
        
        // 保存到数据库
        fiProjectJobRepository.save(jobDO);
        
        // 发布状态变更事件
        FiProjectJobDO.StatusChangeEvent event = new FiProjectJobDO.StatusChangeEvent(
            jobDO, fromStatus, toStatus, errMsg);
        eventPublisher.publishEvent(event);
        
        log.info("联合预测任务状态已更新并发布事件: jobId={}, fromStatus={}, toStatus={}", 
            jobDO.getJobId(), fromStatus, toStatus);
    }

    @Override
    public int getOrder() {
        return 3; // 优先级适中，在验证之后，执行之前
    }
} 