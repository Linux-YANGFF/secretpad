package org.secretflow.secretpad.service.converter;

import com.google.protobuf.Struct;
import com.google.protobuf.util.JsonFormat;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.persistence.entity.AbstractProjectJobDO;
import org.secretflow.secretpad.service.model.common.JobConfig;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * 通用Kuscia任务转换器
 * 支持PSI、PIR等多种任务类型的转换
 */
@Component
public class KusciaJobConverter {

    @Value("${job.max-parallelism:1}")
    private int maxParallelism;

    /**
     * 将内部任务模型转换为Kuscia任务请求
     * @param job 内部任务数据对象
     * @return Kuscia创建任务请求
     */
    public <T extends AbstractProjectJobDO> Job.CreateJobRequest convert(T job) {
        try {
            // 解析配置
            JobConfig initiatorConfig = JobConfig.fromJson(job.getInitiatorConfig());
            JobConfig partnerConfig = JobConfig.fromJson(job.getPartnerConfig());
            
            // 根据任务类型构建特定的任务配置
            String taskInputConfig = buildTaskConfig(job, initiatorConfig, partnerConfig);
            
            // 构建任务参与方
            Job.Party initiatorParty = Job.Party.newBuilder()
                    .setDomainId(job.getInitiatorNodeId())
                    .build();
                    
            Job.Party partnerParty = Job.Party.newBuilder()
                    .setDomainId(job.getPartnerNodeId())
                    .build();
            
            // 构建任务
            Job.Task task = Job.Task.newBuilder()
                    .setTaskId("task-" + job.getJobId())
                    .setAlias(job.getName() + "-task")
                    .setAppImage(getAppImageByJobType(job.getJobType()))
                    .setInputConfig(taskInputConfig)
                    .addAllParties(Arrays.asList(initiatorParty, partnerParty))
                    .build();
            
            // 构建Kuscia任务请求
            return Job.CreateJobRequest.newBuilder()
                    .setJobId(job.getJobId())
                    .setInitiator(job.getInitiatorNodeId())
                    .setMaxParallelism(maxParallelism)
                    .addTasks(task)
                    .build();
        } catch (Exception e) {
            throw new RuntimeException("Failed to convert job to Kuscia request", e);
        }
    }
    
    /**
     * 根据任务类型构建任务配置
     */
    private <T extends AbstractProjectJobDO> String buildTaskConfig(
            T job, JobConfig initiatorConfig, JobConfig partnerConfig) throws Exception {
            
        Struct.Builder configBuilder = Struct.newBuilder();
        
        switch (job.getJobType()) {
            case "PSI":
                return buildPsiTaskConfig(job.getInitiatorNodeId(), job.getPartnerNodeId(), 
                        initiatorConfig, partnerConfig, job.getJobId(), configBuilder);
            case "PIR":
                return buildPirTaskConfig(job.getInitiatorNodeId(), job.getPartnerNodeId(), 
                        initiatorConfig, partnerConfig, job.getJobId(), configBuilder);
            case "FEDERATED_PREDICTION":
                return buildFedPredTaskConfig(job.getInitiatorNodeId(), job.getPartnerNodeId(), 
                        initiatorConfig, partnerConfig, job.getJobId(), configBuilder);
            default:
                throw new IllegalArgumentException("Unsupported job type: " + job.getJobType());
        }
    }
    
    /**
     * 构建PSI任务配置
     */
    private String buildPsiTaskConfig(String initiatorNodeId, String partnerNodeId,
                                    JobConfig initiatorConfig, JobConfig partnerConfig, 
                                    String jobId, Struct.Builder configBuilder) throws Exception {
        // 获取PSI类型
        String psiType = initiatorConfig.getStringParam("psiType", "inner");
        
        // 构建PSI任务配置JSON
        Map<String, Object> configMap = new HashMap<>();
        configMap.put("psi_type", psiType);
        
        // 发起方配置
        Map<String, Object> initiatorMap = new HashMap<>();
        initiatorMap.put("node_id", initiatorNodeId);
        initiatorMap.put("data_table", initiatorConfig.getDatatableId());
        initiatorMap.put("selected_columns", initiatorConfig.getSelectedColumns());
        configMap.put("initiator", initiatorMap);
        
        // 参与方配置
        Map<String, Object> partnerMap = new HashMap<>();
        partnerMap.put("node_id", partnerNodeId);
        partnerMap.put("data_table", partnerConfig.getDatatableId());
        partnerMap.put("selected_columns", partnerConfig.getSelectedColumns());
        configMap.put("partner", partnerMap);
        
        // 输出表配置
        configMap.put("output_table", "psi_result_" + jobId);
        
        // 高级参数
        configMap.put("advanced_params", initiatorConfig.getAdvancedParams());
        
        // 将Map转换为JSON字符串，再解析为Struct
        String configJson = JsonUtils.toJSONString(configMap);
        JsonFormat.parser().merge(configJson, configBuilder);
        
        return configBuilder.build().toString();
    }
    
    /**
     * 构建PIR(匿踪查询)任务配置
     */
    private String buildPirTaskConfig(String initiatorNodeId, String partnerNodeId,
                                     JobConfig initiatorConfig, JobConfig partnerConfig, 
                                     String jobId, Struct.Builder configBuilder) throws Exception {
        // TODO: 实现PIR特有的配置转换逻辑
        return "{}"; // 占位实现
    }
    
    /**
     * 构建联合预测任务配置
     */
    private String buildFedPredTaskConfig(String initiatorNodeId, String partnerNodeId,
                                        JobConfig initiatorConfig, JobConfig partnerConfig, 
                                        String jobId, Struct.Builder configBuilder) throws Exception {
        // TODO: 实现联合预测特有的配置转换逻辑
        return "{}"; // 占位实现
    }
    
    /**
     * 根据任务类型获取应用镜像
     */
    private String getAppImageByJobType(String jobType) {
        switch (jobType) {
            case "PSI":
                return "secretflow/psi:latest"; // PSI组件镜像
            case "PIR":
                return "secretflow/pir:latest"; // PIR组件镜像
            case "FEDERATED_PREDICTION":
                return "secretflow/federated-prediction:latest"; // 联合预测组件镜像
            default:
                return "secretflow/common-algorithm:latest"; // 默认算法镜像
        }
    }
}