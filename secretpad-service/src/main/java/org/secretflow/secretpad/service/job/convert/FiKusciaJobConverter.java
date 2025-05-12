package org.secretflow.secretpad.service.job.convert;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.secretflow.secretpad.persistence.entity.FiPsiTemplateDO;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.fi.manager.FiPsiTemplateManager;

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
    
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    /**
     * 将联合预测任务配置转换为Kuscia任务请求
     * 
     * @param jobId 任务ID
     * @param config 任务配置
     * @return Kuscia任务请求
     */
    public Job.CreateJobRequest convert(String jobId, FiJobConfigDO config) {
        try {
            log.info("开始转换联合预测任务: {}", jobId);
            
            // 获取模板
            FiPsiTemplateDO template = fiPsiTemplateManager.getDefaultTemplate();
            
            // 解析键列配置
            List<String> initiatorKeyColumns = objectMapper.readValue(
                config.getInitiatorKeyColumns(), 
                new TypeReference<List<String>>() {}
            );
            
            List<String> partnerKeyColumns = objectMapper.readValue(
                config.getPartnerKeyColumns(), 
                new TypeReference<List<String>>() {}
            );
            
            // 获取基本配置信息
            String initiatorNodeId = config.getInitiatorNodeId();
            String partnerNodeId = config.getPartnerNodeId();
            String initiatorTableId = config.getInitiatorTableId();
            String partnerTableId = config.getPartnerTableId();
            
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
            String renderedConfig = renderTaskConfig(template, jobId, 
                    initiatorNodeId, partnerNodeId, initiatorTableId, partnerTableId,
                    initiatorKeyColumns, partnerKeyColumns);
            
            taskBuilder.setTaskInputConfig(renderedConfig);
            
            // 添加任务到请求
            requestBuilder.addTasks(taskBuilder.build());
            
            // 构建最终请求
            Job.CreateJobRequest request = requestBuilder.build();

            log.info("联合预测任务转换完成: {}", jobId);
            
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
    private String renderTaskConfig(FiPsiTemplateDO template, String jobId, 
                                  String initiatorNodeId, String partnerNodeId,
                                  String initiatorTableId, String partnerTableId,
                                  List<String> initiatorKeyColumns, List<String> partnerKeyColumns) {
        try {
            // 构建参数映射
            Map<String, String> params = buildTemplateParams(jobId, initiatorNodeId, partnerNodeId, 
                                                           initiatorTableId, partnerTableId,
                                                           initiatorKeyColumns, partnerKeyColumns);
            
            // 记录将要替换的参数（调试用）
            log.debug("模板替换参数: {}", params);
            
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
                log.debug("从模板中获取到字符串格式的task_input_config");
            } else {
                // 如果是对象格式，转换为字符串
                taskInputConfig = objectMapper.writeValueAsString(taskInputConfigNode);
                log.debug("从模板中获取到对象格式的task_input_config，转换为字符串");
            }
            
            // 对任务输入配置进行后处理，修正顺序问题
            taskInputConfig = correctTaskInputConfig(taskInputConfig, initiatorNodeId, partnerNodeId, 
                                                    initiatorKeyColumns, partnerKeyColumns);
            
            // 确保输出是有效的JSON字符串
            try {
                // 尝试解析字符串形式的JSON配置，确保格式正确
                objectMapper.readTree(taskInputConfig);
            } catch (Exception e) {
                log.error("渲染后的任务输入配置不是有效的JSON字符串: {}", e.getMessage());
                log.debug("渲染后的任务输入配置: {}", taskInputConfig);
                throw new RuntimeException("任务输入配置渲染结果不是有效的JSON: " + e.getMessage());
            }
            
            return taskInputConfig;
        } catch (Exception e) {
            log.error("渲染任务配置失败，原始错误: {}", e.getMessage());
            log.debug("模板参数: jobId={}, initiatorNode={}, partnerNode={}", 
                   jobId, initiatorNodeId, partnerNodeId);
            
            // 抛出更有用的异常信息
            throw new RuntimeException("渲染PSI任务配置失败: " + e.getMessage(), e);
        }
    }
    
    /**
     * 修正任务输入配置中的参数
     */
    private String correctTaskInputConfig(String taskInputConfig, String initiatorNodeId, String partnerNodeId,
                                          List<String> initiatorKeyColumns, List<String> partnerKeyColumns) {
        try {
            // 解析任务输入配置为JSON对象 - 确保是有效的JSON
            JsonNode rootNode = objectMapper.readTree(taskInputConfig);
            log.debug("任务输入配置已验证为有效JSON");
            
            // 此处可以添加任何特殊处理逻辑，如果需要的话
            
            return taskInputConfig; // 默认情况下直接返回原始配置
        } catch (Exception e) {
            log.error("处理任务输入配置时出错: {}", e.getMessage(), e);
            // 如果处理失败，返回原始配置
            return taskInputConfig;
        }
    }
    
    /**
     * 构建模板参数映射
     */
    private Map<String, String> buildTemplateParams(String jobId, String initiatorNodeId, 
                                                  String partnerNodeId, String initiatorTableId, 
                                                  String partnerTableId,
                                                  List<String> initiatorKeyColumns,
                                                  List<String> partnerKeyColumns) {
        Map<String, String> params = new HashMap<>();
        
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
} 