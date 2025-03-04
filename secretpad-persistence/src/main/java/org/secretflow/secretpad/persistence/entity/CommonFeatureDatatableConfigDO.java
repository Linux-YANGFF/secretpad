package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.common.constant.DomainConstants;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.annotations.Where;
import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "common_feature_datatable_config")
@Where(clause = "is_deleted = 0")
@ToString
public class CommonFeatureDatatableConfigDO extends BaseAggregationRoot<CommonFeatureDatatableConfigDO> {

    @EmbeddedId
    private CommonFeatureDatatableConfigDO.UPK upk;

    /**
     * 通用数据表配置列表
     */
    @Column(name = "table_configs", nullable = false, columnDefinition = "text")
    @Convert(converter = CommonDatatableConfigDO.TableConfigConverter.class)
    @Builder.Default
    private List<CommonDatatableConfigDO.TableColumnConfig> tableConfigs = new ArrayList<>();
    
    /**
     * 数据表来源
     */
    @Column(name = "source", nullable = false)
    @Enumerated(EnumType.STRING)
    private CommonDatatableConfigDO.DatatableSource source;
    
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

        @Column(name = "datasource_id", nullable = false, length = 64)
        private String datasourceId;
    }

    /**
     * Factory for creating CommonFeatureDatatableConfigDO instances
     */
    public static class Factory {
        public static CommonFeatureDatatableConfigDO newFeatureDatatableConfig(
                String featureTableId,
                String nodeId,
                String datasourceId,
                List<CommonDatatableConfigDO.TableColumnConfig> configs) {
            return CommonFeatureDatatableConfigDO.builder()
                    .upk(new UPK(featureTableId, nodeId, datasourceId))
                    .tableConfigs(configs != null ? configs : new ArrayList<>())
                    .source(CommonDatatableConfigDO.DatatableSource.IMPORTED)
                    .build();
        }

        public static CommonFeatureDatatableConfigDO updateFeatureDatatableConfig(
                CommonFeatureDatatableConfigDO existing,
                List<CommonDatatableConfigDO.TableColumnConfig> configs) {
            existing.setTableConfigs(configs != null ? configs : new ArrayList<>());
            return existing;
        }

        public static CommonFeatureDatatableConfigDO createOrUpdateConfig(
                Optional<CommonFeatureDatatableConfigDO> existingConfig,
                String featureTableId,
                String nodeId,
                String datasourceId,
                List<CommonDatatableConfigDO.TableColumnConfig> configs) {
            return existingConfig
                    .map(existing -> updateFeatureDatatableConfig(existing, configs))
                    .orElseGet(() -> newFeatureDatatableConfig(featureTableId, nodeId, datasourceId, configs));
        }
    }
} 