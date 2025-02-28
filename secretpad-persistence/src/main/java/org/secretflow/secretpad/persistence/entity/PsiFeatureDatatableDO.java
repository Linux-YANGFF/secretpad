package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.common.constant.DomainConstants;
import org.secretflow.secretpad.common.constant.DomainDatasourceConstants;
import org.secretflow.secretpad.persistence.converter.StringListJsonConverter;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.apache.commons.lang3.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "psi_feature_datatable")
public class PsiFeatureDatatableDO  extends BaseAggregationRoot<PsiFeatureDatatableDO> {

    @EmbeddedId
    private PsiFeatureDatatableDO.UPK upk;

    @Override
    @JsonIgnore
    public String getProjectId() {
        // PSI数据表不属于特定项目，返回null
        return null;
    }

    @Column(name = "grant_node_ids")
    @Convert(converter = StringListJsonConverter.class)
    private List<String> grantNodeIds;

    @Column(name = "table_configs", nullable = false, columnDefinition = "text")
    @Convert(converter = PsiDatatableDO.TableConfigConverter.class)
    @Builder.Default
    private List<PsiDatatableDO.TableColumnConfig> tableConfigs = new ArrayList<>();

    /**
     * Psi datatable source
     * IMPORTED or CREATED
     */
    @Column(name = "source", nullable = false)
    @Enumerated(EnumType.STRING)
    private PsiDatatableDO.DatatableSource source;


    @ManyToOne(fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinColumns({
            @JoinColumn(name = "feature_table_id", referencedColumnName = "feature_table_id",
                    insertable = false, updatable = false),
            @JoinColumn(name = "node_id", referencedColumnName = "node_id",
                    insertable = false, updatable = false),
            @JoinColumn(name = "datasource_id", referencedColumnName = "datasource_id",
                    insertable = false, updatable = false)
    })
    private FeatureTableDO featureTable;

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
        return this.upk.featureTableId;
    }

    @Override
    @JsonIgnore
    public List<String> getNodeIds() {
        List<String> nodeIds = new ArrayList<>();
        // 添加当前节点
        if (upk != null && upk.nodeId != null) {
            nodeIds.add(upk.nodeId);
        }
        // 添加授权节点
        if (grantNodeIds != null) {
            nodeIds.addAll(grantNodeIds);
        }

        return nodeIds;
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @Builder
    @ToString
    public static class UPK implements Serializable {
        @Serial
        private static final long serialVersionUID = 291568296509217012L;
        
        @Column(name = "feature_table_id", nullable = false, length = 64)
        private String featureTableId;
        
        @Column(name = "node_id", nullable = false, length = 64)
        private String nodeId;

        @Column(name = "datasource_id", nullable = false, length = 64)
        private String datasourceId;
    }

    /**
     * Factory for creating PsiFeatureDatatableDO instances
     */
    public static class Factory {
        public static PsiFeatureDatatableDO newPsiFeatureDatatable(String featureTableId, String nodeId, 
                List<String> grantNodeIds, List<PsiDatatableDO.TableColumnConfig> configs, String datasourceId) {
            return PsiFeatureDatatableDO.builder()
                    .upk(new PsiFeatureDatatableDO.UPK(featureTableId, nodeId, 
                        StringUtils.isBlank(datasourceId) ? DomainDatasourceConstants.DEFAULT_HTTP_DATASOURCE_ID : datasourceId))
                    .grantNodeIds(grantNodeIds != null ? grantNodeIds : new ArrayList<>())
                    .tableConfigs(configs)
                    .source(PsiDatatableDO.DatatableSource.IMPORTED)
                    .build();
        }
    }
}