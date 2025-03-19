package org.secretflow.secretpad.service.job.convert;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.ProtoUtils;
import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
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
import java.util.stream.Collectors;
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

    private static final String APP_IMAGE = "secretflow-image";
    private static final String TASK_ID_PREFIX = "psi-task-";
    private static final String DEFAULT_DATA_SOURCE = "default-data-source";
    private static String crossSiloCommBackend;
    
    // SPU设备配置
    private static final String SPU_CONFIG = "{\"runtime_config\":{\"protocol\":\"SEMI2K\",\"field\":\"FM128\"},\"link_desc\":{\"connect_retry_times\":60,\"connect_retry_interval_ms\":1000,\"brpc_channel_protocol\":\"http\",\"brpc_channel_connection_type\":\"pooled\",\"recv_timeout_ms\":1200000,\"http_timeout_ms\":1200000}}";
    
    // HEU设备配置
    private static final String HEU_CONFIG = "{\"mode\": \"PHEU\", \"schema\": \"paillier\", \"key_size\": 2048}";
    
    // 设备配置映射
    private final Map<String, String> deviceConfig = new HashMap<>();

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final JsonFormat.TypeRegistry typeRegistry;

    @SuppressWarnings("unused")
    @Value("${sfcluster-desc.ray-fed-config.cross-silo-comm-backend:brpc_link}")
    private void setCrossSiloCommBackend(String crossSiloCommBackend) {
        PsiKusciaJobConverter.crossSiloCommBackend = crossSiloCommBackend;
    }

    /**
     * 构造函数，初始化TypeRegistry和设备配置
     */
    public PsiKusciaJobConverter() {
        this.typeRegistry = JsonFormat.TypeRegistry.newBuilder()
                .add(TaskConfig.TaskInputConfig.getDescriptor())
                .add(Cluster.SFClusterDesc.getDescriptor())
                .add(Pipeline.NodeDef.getDescriptor())
                .build();
                
        // 初始化设备配置
        deviceConfig.put("spu", SPU_CONFIG);
        deviceConfig.put("heu", HEU_CONFIG);
    }

    /**
     * 转换为Kuscia任务请求
     *
     * @param jobId  任务ID
     * @param config PSI任务配置
     * @return Kuscia任务请求
     */
    public Job.CreateJobRequest convert(String jobId, PsiJobConfigDO config) {
        try {
            log.info("开始转换PSI任务: {}", jobId);
            
            // 创建任务ID
            String taskId = TASK_ID_PREFIX + jobId;
            
            // 参与方列表
            List<String> parties = Arrays.asList(config.getInitiatorNodeId(), config.getPartnerNodeId());
            
            // 构建任务请求
            Job.CreateJobRequest.Builder requestBuilder = Job.CreateJobRequest.newBuilder()
                    .setJobId(jobId)
                    .setInitiator(config.getInitiatorNodeId())
                    .setMaxParallelism(1);

            // 构建任务
            Job.Task.Builder taskBuilder = Job.Task.newBuilder()
                    .setTaskId(taskId)
                    .setAlias(taskId)
                    .setAppImage(APP_IMAGE);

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

            log.info("\n----Final CreateJobRequest:");
            log.info("----JobId: {}", request.getJobId());
            log.info("----Initiator: {}", request.getInitiator());
            log.info("----MaxParallelism: {}", request.getMaxParallelism());
            log.info("----Tasks count: {}", request.getTasksCount());
            request.getTasksList().forEach(task -> {
                log.info("\n----Task details:");
                log.info("----TaskId: {}", task.getTaskId());
                log.info("----Alias: {}", task.getAlias());
                log.info("----AppImage: {}", task.getAppImage());
                log.info("----Parties: {}", task.getPartiesList().stream()
                    .map(Job.Party::getDomainId)
                    .collect(Collectors.joining(", ")));
                log.info("----Dependencies: {}", task.getDependenciesList());
                log.info("----InputConfig: {}", task.getTaskInputConfig());
            });
            
            // 记录请求详情
            // logRequestDetails(request);
            
            return request;
        } catch (Exception e) {
            log.error("构建Kuscia任务请求失败: {}", e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR, "构建PSI任务请求失败: " + e.getMessage());
        }
    }
    
    /**
     * 渲染任务输入配置
     */
    private String renderTaskInputConfig(String jobId, PsiJobConfigDO config, List<String> parties) {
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
    private Map<String, TaskConfig.DatasourceConfig> parseDatasourceConfig(PsiJobConfigDO config) {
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
                    builder.setId(DEFAULT_DATA_SOURCE);
                }
                
                result.put(domainId, builder.build());
            }
            
            return result;
        } catch (Exception e) {
            log.error("解析数据源配置失败: {}", e.getMessage(), e);
            // 如果解析失败，使用默认配置
            Map<String, TaskConfig.DatasourceConfig> datasourceConfigMap = new HashMap<>();
            datasourceConfigMap.put(config.getInitiatorNodeId(), TaskConfig.DatasourceConfig.newBuilder().setId(DEFAULT_DATA_SOURCE).build());
            datasourceConfigMap.put(config.getPartnerNodeId(), TaskConfig.DatasourceConfig.newBuilder().setId(DEFAULT_DATA_SOURCE).build());
            return datasourceConfigMap;
        }
    }
    
    /**
     * 解析节点定义
     */
    private Pipeline.NodeDef parseNodeDef(PsiJobConfigDO config) {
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
}
