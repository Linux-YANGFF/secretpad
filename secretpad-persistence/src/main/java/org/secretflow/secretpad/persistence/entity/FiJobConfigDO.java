package org.secretflow.secretpad.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.io.Serializable;
import java.io.Serial;

import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/**
 * 联合预测(FI)任务配置实体类
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Entity
@Table(name = "fi_job_config")
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@ToString
public class FiJobConfigDO extends BaseAggregationRoot<FiJobConfigDO> {
    
    /**
     * 联合预测任务配置主键
     */
    @EmbeddedId
    private UPK upk;

    /**
     * 模型来源项目ID
     */
    @Column(name = "source_project_id", nullable = false)
    private String sourceProjectId;

    /**
     * 模型ID
     */
    @Column(name = "model_id", nullable = false)
    private String modelId;

    /**
     * 发起方预测数据集ID
     */
    @Column(name = "initiator_table_id", nullable = false)
    private String initiatorTableId;

    /**
     * 参与方预测数据集ID
     */
    @Column(name = "partner_table_id", nullable = false)
    private String partnerTableId;

    /**
     * 接收方列表（JSON数组）
     */
    @Column(name = "receiver_parties", nullable = false)
    private String receiverParties;

    /**
     * 预测结果列名配置（JSON）
     */
    @Column(name = "result_columns", nullable = false)
    private String resultColumns;

    /**
     * 发起方键列配置(JSON格式)
     */
    @Column(name = "initiator_key_columns", nullable = false, columnDefinition = "TEXT")
    private String initiatorKeyColumns;
    
    /**
     * 参与方键列配置(JSON格式)
     */
    @Column(name = "partner_key_columns", nullable = false, columnDefinition = "TEXT")
    private String partnerKeyColumns;
    
    /**
     * 参与方配置（JSON格式，前端传递的原始配置）
     */
    @Column(name = "party_config", columnDefinition = "TEXT")
    private String partyConfig;
    
    @Override
    @JsonIgnore
    public String getProjectId() {
        // 联合预测任务配置不属于特定项目，返回固定值
        return "FI";
    }
    
    /**
     * 获取任务ID
     */
    @JsonIgnore
    public String getJobId() {
        return upk != null ? upk.jobId : null;
    }
    
    /**
     * 获取发起方节点ID
     */
    @JsonIgnore
    public String getInitiatorNodeId() {
        return upk != null ? upk.initiatorNodeId : null;
    }
    
    /**
     * 获取参与方节点ID
     */
    @JsonIgnore
    public String getPartnerNodeId() {
        return upk != null ? upk.partnerNodeId : null;
    }

    @Override
    public String getNodeId() {
        return upk != null ? upk.initiatorNodeId : null;
    }
    
    /**
     * 获取任务相关的所有节点ID列表
     */
    @JsonIgnore
    public List<String> getNodeIds() {
        List<String> nodeIds = new ArrayList<>();
        if (upk != null) {
            if (upk.initiatorNodeId != null) {
                nodeIds.add(upk.initiatorNodeId);
            }
            if (upk.partnerNodeId != null) {
                nodeIds.add(upk.partnerNodeId);
            }
        }
        return nodeIds;
    }

    /**
     * 联合预测任务配置主键类
     */
    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @EqualsAndHashCode
    @Embeddable
    @ToString
    @Builder
    public static class UPK implements Serializable {
        @Serial
        private static final long serialVersionUID = 291568296509217012L;

        @Column(name = "job_id", nullable = false)
        private String jobId;

        @Column(name = "initiator_node_id", nullable = false)
        private String initiatorNodeId;

        @Column(name = "partner_node_id", nullable = false)
        private String partnerNodeId;
    }
    
    /**
     * 工厂类，用于创建FiJobConfigDO实例
     */
    public static class Factory {
        /**
         * 创建新的联合预测任务配置实例
         * 
         * @param jobId 任务ID
         * @param initiatorNodeId 发起方节点ID
         * @param partnerNodeId 参与方节点ID
         * @param sourceProjectId 模型来源项目ID
         * @param modelId 模型ID
         * @param initiatorTableId 发起方数据表ID
         * @param partnerTableId 参与方数据表ID
         * @param receiverParties 接收方列表(JSON)
         * @param resultColumns 结果列配置
         * @param initiatorKeyColumns 发起方键列(JSON)
         * @param partnerKeyColumns 参与方键列(JSON)
         * @param partyConfig 参与方配置(JSON,不能为空)
         * @return 任务配置实例
         */
        public static FiJobConfigDO newConfig(String jobId, String initiatorNodeId, String partnerNodeId,
                                    String sourceProjectId, String modelId, 
                                    String initiatorTableId, String partnerTableId,
                                    String receiverParties, String resultColumns,
                                    String initiatorKeyColumns, String partnerKeyColumns,
                                    String partyConfig) {
            return FiJobConfigDO.builder()
                    .upk(UPK.builder()
                            .jobId(jobId)
                            .initiatorNodeId(initiatorNodeId)
                            .partnerNodeId(partnerNodeId)
                            .build())
                    .sourceProjectId(sourceProjectId)
                    .modelId(modelId)
                    .initiatorTableId(initiatorTableId)
                    .partnerTableId(partnerTableId)
                    .receiverParties(receiverParties)
                    .resultColumns(resultColumns)
                    .initiatorKeyColumns(initiatorKeyColumns)
                    .partnerKeyColumns(partnerKeyColumns)
                    .partyConfig(partyConfig)
                    .build();
        }
    }
} 