package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.common.constant.DomainConstants;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.apache.commons.lang3.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * FI特征数据表实体类
 */
@Entity
@Table(name = "fi_feature_datatable")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FiFeatureDatatableDO extends BaseAggregationRoot<FiFeatureDatatableDO> {
    
    @EmbeddedId
    private FiFeatureDatatableDO.UPK upk;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns({
            @JoinColumn(name = "feature_table_id", referencedColumnName = "feature_table_id", 
                    insertable = false, updatable = false),
            @JoinColumn(name = "node_id", referencedColumnName = "node_id", 
                    insertable = false, updatable = false),
            @JoinColumn(name = "datasource_id", referencedColumnName = "datasource_id", 
                    insertable = false, updatable = false)
    })
    @JsonIgnore
    private FeatureTableDO featureTable;

    @Override
    @JsonIgnore
    public String getProjectId() {
        return null;
    }

    @Override
    @JsonIgnore
    public String getNodeId() {
        if (upk != null && StringUtils.equals(DomainConstants.DomainEmbeddedNodeEnum.tee.name(), upk.nodeId)) {
            return null;
        }
        return upk != null ? upk.nodeId : null;
    }

    @JsonIgnore
    public String getFeatureTableId() {
        return this.upk != null ? this.upk.featureTableId : null;
    }

    @JsonIgnore
    public String getDatasourceId() {
        return this.upk != null ? this.upk.datasourceId : null;
    }

    @Override
    @JsonIgnore
    public List<String> getNodeIds() {
        List<String> nodeIds = new ArrayList<>();
        if (upk != null && upk.nodeId != null) {
            nodeIds.add(upk.nodeId);
        }
        if (upk != null && upk.grantNodeId != null) {
            nodeIds.add(upk.grantNodeId);
        }
        return nodeIds;
    }

    @JsonIgnore
    public String getGrantNodeId() {
        return upk != null ? upk.grantNodeId : null;
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @EqualsAndHashCode
    @Embeddable
    @ToString
    public static class UPK implements Serializable {
        @Serial
        private static final long serialVersionUID = 291568296509217012L;
        
        @Column(name = "feature_table_id", nullable = false, length = 64)
        private String featureTableId;
        
        @Column(name = "node_id", nullable = false, length = 64)
        private String nodeId;

        @Column(name = "grant_node_id", nullable = false, length = 64)
        private String grantNodeId;

        @Column(name = "datasource_id", nullable = false, length = 64)
        private String datasourceId;
    }

    /**
     * Factory for creating PsiFeatureDatatableDO instances
     */
    public static class Factory {
        public static FiFeatureDatatableDO newFiFeatureDatatable(String featureTableId, String nodeId, 
                String grantNodeId, String datasourceId) {
            return FiFeatureDatatableDO.builder()
                    .upk(new UPK(featureTableId, nodeId, grantNodeId, datasourceId))
                    .build();
        }
    }
}