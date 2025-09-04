package org.secretflow.secretpad.service.job.convert;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.ProtoUtils;
import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.handler.CommonDatasourceHandler;
import org.secretflow.proto.component.Cluster;
import org.secretflow.proto.kuscia.TaskConfig;
import org.secretflow.proto.pipeline.Pipeline;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.util.JsonFormat;
import lombok.extern.slf4j.Slf4j;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.*;

/**
 * PSI任务转换器 - 精简优化版
 * 
 * @author yangfanfan
 * @date 2025-03-18
 */
@Slf4j
@Component
@ConfigurationProperties(prefix = "sfcluster-desc")
public class PsiKusciaJobConverter {
    private static String crossSiloCommBackend;

    
    // 设备配置映射
    private final Map<String, String> deviceConfig = new HashMap<>();

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final JsonFormat.TypeRegistry typeRegistry;
    
    private final CommonDatasourceHandler commonDatasourceHandler;

    @SuppressWarnings("unused")
    @Value("${sfcluster-desc.ray-fed-config.cross-silo-comm-backend:brpc_link}")
    private void setCrossSiloCommBackend(String crossSiloCommBackend) {
        PsiKusciaJobConverter.crossSiloCommBackend = crossSiloCommBackend;
    }

    /**
     * 构造函数，初始化TypeRegistry和设备配置
     */
    public PsiKusciaJobConverter(CommonDatasourceHandler commonDatasourceHandler) {
        this.commonDatasourceHandler = commonDatasourceHandler;
        this.typeRegistry = JsonFormat.TypeRegistry.newBuilder()
                .add(TaskConfig.TaskInputConfig.getDescriptor())
                .add(Cluster.SFClusterDesc.getDescriptor())
                .add(Pipeline.NodeDef.getDescriptor())
                .build();
                
        // 初始化设备配置
        deviceConfig.put("spu", DatatableConstants.SPU_CONFIG);
        deviceConfig.put("heu", DatatableConstants.HEU_CONFIG);
    }

    /**
     * Parse parties JSON to extract node IDs
     */
    private List<String> parsePartiesForNodeIds(String partiesJson) {
        try {
            // PSI parties format is Map<String, String> (nodeId -> tableId)
            Map<String, String> partiesMap = objectMapper.readValue(
                partiesJson, new TypeReference<Map<String, String>>() {});
            
            // Return all node IDs from the map keys
            return new ArrayList<>(partiesMap.keySet());
        } catch (Exception e) {
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR, 
                "Failed to parse parties configuration: " + e.getMessage());
        }
    }

    /**
     * 转换为Kuscia任务请求
     *
     * @param jobId  任务ID
     * @param config PSI任务配置
     * @return Kuscia任务请求
     */
    public Job.CreateJobRequest convert(String jobId, PsiProjectJobDO config) {
        try {
            // 验证数据源支持
            validateDatasourceSupport(config);
            
            // 创建任务ID
            String taskId = DatatableConstants.PSI_TASK_DATATABLE_NAME + jobId;
            
            // 从parties字段解析参与方列表
            List<String> parties = parsePartiesForNodeIds(config.getParties());
            if (parties.size() < 2) {
                throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR, 
                    "PSI job requires at least 2 parties");
            }
            
            // 使用第一个节点作为initiator
            String initiatorNodeId = parties.get(0);
            
            // 构建任务请求
            Job.CreateJobRequest.Builder requestBuilder = Job.CreateJobRequest.newBuilder()
                    .setJobId(jobId)
                    .setInitiator(initiatorNodeId)
                    .setMaxParallelism(1);

            // 构建任务
            Job.Task.Builder taskBuilder = Job.Task.newBuilder()
                    .setTaskId(taskId)
                    .setAlias(taskId)
                    .setAppImage(DatatableConstants.SECRET_FLOW_IMAGE);

            // 添加参与方
            for (String party : parties) {
                taskBuilder.addParties(Job.Party.newBuilder().setDomainId(party).build());
            }
            
            // 构建任务输入配置
            String taskInputConfig = renderTaskInputConfig(jobId, config, parties);
            taskBuilder.setTaskInputConfig(taskInputConfig);
            
            // 添加任务到请求
            requestBuilder.addTasks(taskBuilder.build());
            
            // 构建最终请求
            Job.CreateJobRequest request = requestBuilder.build();

            // 使用JsonFormat打印完整的请求内容
            try {
                log.info("\n----完整的CreateJobRequest:\n{}", 
                    JsonFormat.printer()
                        .includingDefaultValueFields()
                        .omittingInsignificantWhitespace()
                        .print(request));
            } catch (Exception e) {
                log.warn("无法打印完整请求信息: {}", e.getMessage());
            }

            return request;
        } catch (Exception e) {
            log.error("构建Kuscia任务请求失败: {}", e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR, "构建PSI任务请求失败: " + e.getMessage());
        }
    }
    
    /**
     * 渲染任务输入配置
     */
    private String renderTaskInputConfig(String jobId, PsiProjectJobDO config, List<String> parties) {
        try {
            // 1. 解析数据源配置
            Map<String, TaskConfig.DatasourceConfig> datasourceConfig = parseDatasourceConfig(config);
            
            // 2. 构建集群描述
            Cluster.SFClusterDesc clusterDesc = buildSfClusterDesc(parties);
            
            // 3. 解析节点定义
            Pipeline.NodeDef nodeDef = parseNodeDef(config);
            
            // 4. 解析输出URI列表
            List<String> outputUris = parseJsonArray(config.getSfOutputUris());
            
            // 5. 解析输入ID列表
            List<String> inputIds = parseJsonArray(config.getSfInputIds());
            
            // 6. 构建输入分区规范
            List<String> inputPartitions = new ArrayList<>();
            for (int i = 0; i < inputIds.size(); i++) {
                inputPartitions.add("");
            }
            
            // 7. 解析输出ID列表
            List<String> outputIds = parseJsonArray(config.getSfOutputIds());
            
            // 8. 构建TaskInputConfig
            TaskConfig.TaskInputConfig taskInputConfig = TaskConfig.TaskInputConfig.newBuilder()
                    .putAllSfDatasourceConfig(datasourceConfig)
                    .setSfClusterDesc(clusterDesc)
                    .setSfNodeEvalParam(nodeDef)
                    .addAllSfOutputUris(outputUris)
                    .addAllSfInputIds(inputIds)
                    .addAllSfInputPartitionsSpec(inputPartitions)
                    .addAllSfOutputIds(outputIds)
                    .build();
            
            // 转换为JSON字符串
            return ProtoUtils.toJsonString(taskInputConfig);
        } catch (Exception e) {
            log.error("渲染任务输入配置失败: {}", e.getMessage(), e);
            throw new RuntimeException("渲染任务输入配置失败: " + e.getMessage());
        }
    }
    
    /**
     * 解析JSON数组
     */
    private List<String> parseJsonArray(String jsonArrayStr) {
        try {
            // 尝试作为JSON数组解析
            return objectMapper.readValue(jsonArrayStr, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.warn("JSON数组解析失败，尝试使用逗号分隔: {}", e.getMessage());
            try {
                // 作为备选，尝试使用逗号分隔
                return Arrays.asList(jsonArrayStr.split(","));
            } catch (Exception e2) {
                log.error("解析数组失败: {}", e2.getMessage(), e2);
                return Collections.emptyList();
            }
        }
    }
    
    /**
     * 解析数据源配置
     */
    private Map<String, TaskConfig.DatasourceConfig> parseDatasourceConfig(PsiProjectJobDO config) {
        try {
            String datasourceConfigStr = config.getSfDatasourceConfig();
            if (datasourceConfigStr == null || datasourceConfigStr.isEmpty()) {
                throw new IllegalArgumentException("数据源配置为空");
            }
            
            // 解析为Map<String, Object>
            Map<String, Map<String, Object>> rawConfigMap = objectMapper.readValue(
                datasourceConfigStr, 
                new TypeReference<Map<String, Map<String, Object>>>() {}
            );
            
            // 转换为TaskConfig.DatasourceConfig
            Map<String, TaskConfig.DatasourceConfig> result = new HashMap<>();
            for (Map.Entry<String, Map<String, Object>> entry : rawConfigMap.entrySet()) {
                String domainId = entry.getKey();
                Map<String, Object> configMap = entry.getValue();
                
                TaskConfig.DatasourceConfig.Builder builder = TaskConfig.DatasourceConfig.newBuilder();
                if (configMap.containsKey("id")) {
                    builder.setId(configMap.get("id").toString());
                } else {
                    builder.setId(DatatableConstants.DEFAULT_DATASOURCE);
                }
                
                result.put(domainId, builder.build());
            }
            
            return result;
        } catch (Exception e) {
            log.error("解析数据源配置失败: {}", e.getMessage(), e);
            // 如果解析失败，使用默认配置
            Map<String, TaskConfig.DatasourceConfig> datasourceConfigMap = new HashMap<>();
            
            // 从parties字段解析节点ID
            List<String> nodeIds = parsePartiesForNodeIds(config.getParties());
            for (String nodeId : nodeIds) {
                datasourceConfigMap.put(nodeId, TaskConfig.DatasourceConfig.newBuilder().setId(DatatableConstants.DEFAULT_DATASOURCE).build());
            }
            
            return datasourceConfigMap;
        }
    }
    
    /**
     * 解析节点定义
     */
    private Pipeline.NodeDef parseNodeDef(PsiProjectJobDO config) {
        try {
            // 直接从数据库中获取节点定义并解析
            Pipeline.NodeDef.Builder nodeDefBuilder = Pipeline.NodeDef.newBuilder();
            JsonFormat.parser().ignoringUnknownFields().merge(config.getNodeDef(), nodeDefBuilder);
            return nodeDefBuilder.build();
        } catch (Exception e) {
            log.error("解析节点定义失败: {}", e.getMessage(), e);
            throw new RuntimeException("解析节点定义失败: " + e.getMessage());
        }
    }
    
    /**
     * 构建集群描述
     */
    public Cluster.SFClusterDesc buildSfClusterDesc(List<String> parties) {
        List<Cluster.SFClusterDesc.DeviceDesc> deviceDescs = new ArrayList<>();
        deviceConfig.forEach((key, value) -> {
            Cluster.SFClusterDesc.DeviceDesc deviceDesc = Cluster.SFClusterDesc.DeviceDesc.newBuilder()
                    .setType(key)
                    .setName(key)
                    .addAllParties(parties)
                    .setConfig(value)
                    .build();
            deviceDescs.add(deviceDesc);
        });
        Cluster.SFClusterDesc.RayFedConfig rayFedConfig = Cluster.SFClusterDesc.RayFedConfig.newBuilder()
                .setCrossSiloCommBackend(crossSiloCommBackend)
                .build();
        return Cluster.SFClusterDesc.newBuilder()
                .addAllParties(parties)
                .setRayFedConfig(rayFedConfig)
                .addAllDevices(deviceDescs)
                .build();
    }
    
    /**
     * Validate datasource support for PSI job configuration
     * @param config PSI job configuration
     */
    private void validateDatasourceSupport(PsiProjectJobDO config) {
        try {
            // Parse parties JSON to get table IDs
            String partiesJson = config.getParties();
            if (partiesJson == null || partiesJson.isEmpty()) {
                throw new IllegalArgumentException("Parties configuration is empty");
            }
            
            // PSI parties format is Map<String, String> (nodeId -> tableId)
            Map<String, String> partiesMap = objectMapper.readValue(
                partiesJson, new TypeReference<Map<String, String>>() {});
            
            // Validate datasource support for each party's table
            for (Map.Entry<String, String> entry : partiesMap.entrySet()) {
                String nodeId = entry.getKey();
                String tableId = entry.getValue();
                
                if (nodeId != null && tableId != null) {
                    commonDatasourceHandler.validateDatasourceSupport(nodeId, tableId);
                }
            }
        } catch (Exception e) {
            log.error("Failed to validate datasource support for PSI job: {}", e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR, 
                "PSI任务数据源验证失败: " + e.getMessage());
        }
    }
}
