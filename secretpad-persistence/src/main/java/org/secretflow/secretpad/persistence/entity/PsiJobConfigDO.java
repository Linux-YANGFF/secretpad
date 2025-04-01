package org.secretflow.secretpad.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.io.Serializable;
import java.io.Serial;

import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/**
 * PSI任务配置实体类
 *
 * @author yangfangfan
 * @date 2025/03/12
 */
@Entity
@Table(name = "psi_job_config")
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@ToString
public class PsiJobConfigDO extends BaseAggregationRoot<PsiJobConfigDO> {
    
    /**
     * PSI job config primary key
     */
    @EmbeddedId
    private UPK upk;

    @Column(name = "initiator_datatable_id", nullable = false)
    private String initiatorDatatableId;

    @Column(name = "partner_datatable_id", nullable = false)
    private String partnerDatatableId;
    
    @Column(name = "code_name", nullable = false)
    private String codeName;
    
    @Column(name = "node_def")
    private String nodeDef;
    
    @Column(name = "sf_datasource_config")
    private String sfDatasourceConfig;
    
    @Column(name = "attr_paths")
    private String attrPaths;
    
    @Column(name = "attrs")
    private String attrs;
    
    @Column(name = "sf_input_ids")
    private String sfInputIds;
    
    @Column(name = "sf_output_ids")
    private String sfOutputIds;

    @Column(name = "sf_output_uris")
    private String sfOutputUris;
    
    @Column(name = "receiver_parties")
    private String receiverParties;
    
    @Column(name = "domain", nullable = false)
    private String domain;

    @Column(name = "version", nullable = false)
    private String version;

    /**
     * 删除该任务的节点列表，JSON格式
     */
    @Builder.Default
    @Column(name = "deleted_by_nodes", columnDefinition = "TEXT DEFAULT '[]' NOT NULL")
    private String deletedByNodes = "[]";
    
    @Override
    @JsonIgnore
    public String getProjectId() {
        // PSI任务配置不属于特定项目，返回固定值
        return "PSI";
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
     * PSI任务配置主键类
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
     * 工厂类，用于创建PsiJobConfigDO实例
     */
    public static class Factory {
        /**
         * 创建新的PSI任务配置实例
         */
        public static PsiJobConfigDO newConfig(String jobId, String initiatorNodeId, String partnerNodeId,
                                          String initiatorDatatableId, String partnerDatatableId,
                                          String codeName, String domain, String version) {
            return PsiJobConfigDO.builder()
                    .upk(UPK.builder()
                            .jobId(jobId)
                            .initiatorNodeId(initiatorNodeId)
                            .partnerNodeId(partnerNodeId)
                            .build())
                    .initiatorDatatableId(initiatorDatatableId)
                    .partnerDatatableId(partnerDatatableId)
                    .codeName(codeName)
                    .domain(domain)
                    .version(version)
                    .build();
        }
    }
}