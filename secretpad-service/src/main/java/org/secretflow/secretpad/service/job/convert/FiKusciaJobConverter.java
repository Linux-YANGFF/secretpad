package org.secretflow.secretpad.service.job.convert;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.FiPsiTemplateDO;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.fi.manager.FiPsiTemplateManager;
import org.secretflow.secretpad.service.handler.CommonDatasourceHandler;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.secretflow.v1alpha1.kusciaapi.Job;

import java.util.*;

/**
 * 联合预测任务转换器 - 将任务配置转换为Kuscia任务请求
 * 
 * @author yangfangfan
 * @date 2025/04/22
 */
@Slf4j
@Component
public class FiKusciaJobConverter {
    // 模板参数常量
    private static final String PARAM_JOB_ID = "jobId";
    private static final String PARAM_TASK_ID = "taskId";
    private static final String PARAM_INITIATOR_NODE_ID = "initiatorNodeId";
    private static final String PARAM_PARTNER_NODE_ID = "partnerNodeId";
    private static final String PARAM_INITIATOR_TABLE_ID = "initiatorTableId";
    private static final String PARAM_PARTNER_TABLE_ID = "partnerTableId";
    private static final String PARAM_INITIATOR_KEY_COLUMN = "initiatorKeyColumn";
    private static final String PARAM_PARTNER_KEY_COLUMN = "partnerKeyColumn";
    private static final String PARAM_OUTPUT_URI_1 = "outputUri1";
    private static final String PARAM_OUTPUT_URI_2 = "outputUri2";
    private static final String PARAM_INITIATOR_OUTPUT_ID = "initiatorOutputId";
    private static final String PARAM_PARTNER_OUTPUT_ID = "partnerOutputId";

    // JSON路径常量
    private static final String JSON_PATH_TASKS = "tasks";
    private static final String TASK_INPUT_CONFIG = "task_input_config";
    
    // 默认值常量
    private static final String DEFAULT_KEY_COLUMN = "id";
    private static final String RESULT_SUFFIX = "-result";
    private static final String PARAM_PLACEHOLDER_PREFIX = "${";
    private static final String PARAM_PLACEHOLDER_SUFFIX = "}";
    private static final String FILE_EXTENSION_OUTPUT = "-output";
    private static final String FILE_EXTENSION_REPORT = "-report";
    private static final String ID_SEPARATOR = "-";

    @Autowired
    private FiPsiTemplateManager fiPsiTemplateManager;
    
    @Autowired
    private CommonDatasourceHandler commonDatasourceHandler;
    
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    /**
     * 将联合预测任务配置转换为Kuscia任务请求
     * 
     * @param config 任务配置
     * @return Kuscia任务请求
     */
    public Job.CreateJobRequest convert(FiProjectJobDO config) {
        try {
            // 获取模板
            FiPsiTemplateDO template = fiPsiTemplateManager.getDefaultTemplate();
            
            // 使用FiProjectJobDO中的通用方法获取信息
            String jobId = config.getJobId();
            String initiatorNodeId = config.getInitiatorNodeIdFromParties();
            String partnerNodeId = config.getPartnerNodeIdFromParties();
            String initiatorTableId = config.getInitiatorTableIdFromParties();
            String partnerTableId = config.getPartnerTableIdFromParties();
            List<String> initiatorKeyColumns = config.getInitiatorKeyColumnsFromParties();
            List<String> partnerKeyColumns = config.getPartnerKeyColumnsFromParties();
            
            // 验证必要信息
            if (initiatorNodeId == null || partnerNodeId == null || 
                initiatorTableId == null || partnerTableId == null) {
                throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR, 
                    "Missing required party information in job configuration");
            }
            
            // 设置默认键列
            if (initiatorKeyColumns == null || initiatorKeyColumns.isEmpty()) {
                initiatorKeyColumns = Arrays.asList(DEFAULT_KEY_COLUMN);
            }
            if (partnerKeyColumns == null || partnerKeyColumns.isEmpty()) {
                partnerKeyColumns = Arrays.asList(DEFAULT_KEY_COLUMN);
            }
            
            // 验证数据源支持
            validateDatasourceSupport(config);
            
            // 参与方列表
            List<String> parties = Arrays.asList(initiatorNodeId, partnerNodeId);
            
            // 构建任务请求
            Job.CreateJobRequest.Builder requestBuilder = Job.CreateJobRequest.newBuilder()
                    .setJobId(jobId)
                    .setInitiator(initiatorNodeId)
                    .setMaxParallelism(DatatableConstants.FI_MAX_PARALLELISM);

            // 构建任务ID
            String taskId = DatatableConstants.FI_PSI_TASK_PREFIX + jobId;
            
            // 构建任务
            Job.Task.Builder taskBuilder = Job.Task.newBuilder()
                    .setTaskId(taskId)
                    .setAlias(taskId)
                    .setAppImage(DatatableConstants.SECRET_FLOW_IMAGE);

            // 添加参与方
            for (String party : parties) {
                taskBuilder.addParties(Job.Party.newBuilder().setDomainId(party).build());
            }
            
            // 构建任务输入配置 - 现在模板中task_input_config已经是字符串形式
            String renderedConfig = renderTaskConfig(template, config);
            
            taskBuilder.setTaskInputConfig(renderedConfig);
            
            // 添加任务到请求
            requestBuilder.addTasks(taskBuilder.build());
            
            // 构建最终请求
            Job.CreateJobRequest request = requestBuilder.build();

            return request;
            
        } catch (Exception e) {
            log.error("联合预测任务转换失败: {}", e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR, 
                    "联合预测任务转换失败: " + e.getMessage());
        }
    }
    
    /**
     * 渲染整个任务配置
     */
    private String renderTaskConfig(FiPsiTemplateDO template, FiProjectJobDO config) {
        try {
            // 构建参数映射
            Map<String, String> params = buildTemplateParams(config);
            
            // 替换模板中的参数 - 整个配置
            String renderedTemplate = replaceTemplateParams(template.getConfig(), params);
            
            // 解析JSON，确保渲染后的模板是有效的JSON
            JsonNode configNode = objectMapper.readTree(renderedTemplate);
            
            // 从配置中获取第一个任务
            JsonNode firstTaskNode = configNode.path(JSON_PATH_TASKS).get(0);
            
            // 获取任务输入配置 - 需要处理两种情况：字符串或JSON对象
            JsonNode taskInputConfigNode = firstTaskNode.path(TASK_INPUT_CONFIG);
            String taskInputConfig;
            
            if (taskInputConfigNode.isTextual()) {
                // 如果是字符串格式，直接获取文本
                taskInputConfig = taskInputConfigNode.asText();
            } else {
                // 如果是对象格式，转换为字符串
                taskInputConfig = objectMapper.writeValueAsString(taskInputConfigNode);
            }
                
            // 确保输出是有效的JSON字符串
            try {
                objectMapper.readTree(taskInputConfig);
            } catch (Exception e) {
                log.error("渲染后的任务输入配置不是有效的JSON字符串: {}", e.getMessage());
                throw new RuntimeException("任务输入配置渲染结果不是有效的JSON: " + e.getMessage());
            }
            
            return taskInputConfig;
        } catch (Exception e) {
            log.error("渲染任务配置失败，原始错误: {}", e.getMessage());
            throw new RuntimeException("渲染PSI任务配置失败: " + e.getMessage(), e);
        }
    }
    
    /**
     * 构建模板参数映射
     */
    private Map<String, String> buildTemplateParams(FiProjectJobDO config) {
        Map<String, String> params = new HashMap<>();
        
        // 从config中获取信息
        String jobId = config.getJobId();
        String initiatorNodeId = config.getInitiatorNodeIdFromParties();
        String partnerNodeId = config.getPartnerNodeIdFromParties();
        String initiatorTableId = config.getInitiatorTableIdFromParties();
        String partnerTableId = config.getPartnerTableIdFromParties();
        List<String> initiatorKeyColumns = config.getInitiatorKeyColumnsFromParties();
        List<String> partnerKeyColumns = config.getPartnerKeyColumnsFromParties();
        
        // 基本参数
        params.put(PARAM_JOB_ID, jobId);
        params.put(PARAM_TASK_ID, DatatableConstants.FI_PSI_TASK_PREFIX + UUID.randomUUID().toString().substring(0, 8));
        params.put(PARAM_INITIATOR_NODE_ID, initiatorNodeId);
        params.put(PARAM_PARTNER_NODE_ID, partnerNodeId);
        params.put(PARAM_INITIATOR_TABLE_ID, initiatorTableId);
        params.put(PARAM_PARTNER_TABLE_ID, partnerTableId);
        
        // 列参数 - 使用传入的列配置
        String initiatorKeyColumn = initiatorKeyColumns != null && !initiatorKeyColumns.isEmpty() 
                                   ? initiatorKeyColumns.get(0) : DEFAULT_KEY_COLUMN;
        String partnerKeyColumn = partnerKeyColumns != null && !partnerKeyColumns.isEmpty() 
                                 ? partnerKeyColumns.get(0) : DEFAULT_KEY_COLUMN;
                                 
        params.put(PARAM_INITIATOR_KEY_COLUMN, initiatorKeyColumn);
        params.put(PARAM_PARTNER_KEY_COLUMN, partnerKeyColumn);
        
        // 输出参数
        params.put(PARAM_OUTPUT_URI_1, DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + initiatorNodeId + ID_SEPARATOR + jobId + FILE_EXTENSION_OUTPUT);
        params.put(PARAM_OUTPUT_URI_2, DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + partnerNodeId + ID_SEPARATOR + jobId + FILE_EXTENSION_REPORT);
        params.put(PARAM_INITIATOR_OUTPUT_ID, DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + initiatorNodeId + ID_SEPARATOR + jobId + FILE_EXTENSION_OUTPUT);
        params.put(PARAM_PARTNER_OUTPUT_ID, DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + partnerNodeId + ID_SEPARATOR + jobId + FILE_EXTENSION_REPORT);
        
        return params;
    }
    
    /**
     * 替换模板中的占位符
     */
    private String replaceTemplateParams(String template, Map<String, String> params) {
        String result = template;
        for (Map.Entry<String, String> entry : params.entrySet()) {
            String placeholder = PARAM_PLACEHOLDER_PREFIX + entry.getKey() + PARAM_PLACEHOLDER_SUFFIX;
            String value = entry.getValue();
            
            // 处理null值
            if (value == null) {
                value = "";
            }
            
            result = result.replace(placeholder, value);
        }
        return result;
    }
    
    /**
     * 验证数据源支持
     */
    private void validateDatasourceSupport(FiProjectJobDO config) {
        try {
            String initiatorNodeId = config.getInitiatorNodeIdFromParties();
            String partnerNodeId = config.getPartnerNodeIdFromParties();
            String initiatorTableId = config.getInitiatorTableIdFromParties();
            String partnerTableId = config.getPartnerTableIdFromParties();
            
            commonDatasourceHandler.validateDatasourceSupport(
                initiatorNodeId, initiatorTableId);
                
            commonDatasourceHandler.validateDatasourceSupport(
                partnerNodeId, partnerTableId);
        } catch (Exception e) {
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR, 
                "FI任务数据源验证失败: " + e.getMessage());
        }
    }
    

}