package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.persistence.converter.BaseObjectListJsonConverter;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Where;
import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 通用数据表配置实体类
 */
@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "common_datatable_config")
@Where(clause = "is_deleted = 0")
@ToString
public class CommonDatatableConfigDO extends BaseAggregationRoot<CommonDatatableConfigDO> {

    @EmbeddedId
    private CommonDatatableConfigDO.UPK upk;
    
    /**
     * 通用数据表配置列表
     */
    @Column(name = "table_configs", nullable = false, columnDefinition = "text")
    @Convert(converter = TableConfigConverter.class)
    @Builder.Default
    private List<TableColumnConfig> tableConfigs = new ArrayList<>();
    
    /**
     * 数据表来源
     */
    @Column(name = "source", nullable = false)
    @Enumerated(EnumType.STRING)
    private DatatableSource source;

    @Transient  // 不持久化到数据库
    private String grantNodeId;


    @Override
    @JsonIgnore
    public String getNodeId() {
        return upk != null ? upk.nodeId : null;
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
       if (grantNodeId != null) {
            nodeIds.add(grantNodeId);
        }
        return nodeIds;
    }

    /**
     * 数据表来源
     */
    public enum DatatableSource {
        /**
         * Imported from user operation
         */
        IMPORTED,
        /**
         * Created from project job
         */
        CREATED,
    }

    /**
     * Project datatable basic configuration
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @ToString
    public static class TableColumn implements Serializable {
        @Serial
        private static final long serialVersionUID = 291568296509217011L;

        /**
         * Column name
         */
        private String colName;
        /**
         * Column type
         */
        private String colType;
        /**
         * Column comment
         */
        private String colComment;
    }

    /**
     * Project datatable unique configuration, different from other projects
     */
    @Setter
    @Getter
    @ToString
    public static class TableColumnConfig extends TableColumn {
        /**
         * Whether association key
         */
        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        @JsonProperty("isAssociateKey")
        private boolean isAssociateKey = false;
        /**
         * Whether group key
         */
        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        @JsonProperty("isGroupKey")
        private boolean isGroupKey = false;
        /**
         * Whether label column
         */
        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        @JsonProperty("isLabelKey")
        private boolean isLabelKey = false;
        /**
         * key protection or not, false by default
         */
        @JsonProperty("isProtection")
        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        private boolean isProtection = false;

        /**
         * Create a new project datatable configuration via params
         *
         * @param column
         * @param isAssociateKey
         * @param isGroupKey
         * @param isLabelKey
         * @return project datatable configuration
         */
        public static TableColumnConfig from(TableColumn column, boolean isAssociateKey,
                                             boolean isGroupKey, boolean isLabelKey, boolean isProtection) {
            TableColumnConfig configVO = new TableColumnConfig();
            configVO.setColName(column.getColName());
            configVO.setColType(column.getColType());
            configVO.setColComment(column.getColComment());
            configVO.isAssociateKey = isAssociateKey;
            configVO.isGroupKey = isGroupKey;
            if (isProtection && !isGroupKey && !isAssociateKey) {
                configVO.isLabelKey = true;
            } else {
                configVO.isLabelKey = isLabelKey;
            }
            configVO.isProtection = isProtection;
            return configVO;
        }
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
        
        @Column(name = "datatable_id", nullable = false, length = 64)
        private String datatableId;
        
        @Column(name = "node_id", nullable = false, length = 64)
        private String nodeId;
    }

    @Converter
    public static class TableConfigConverter extends BaseObjectListJsonConverter<TableColumnConfig> {
        public TableConfigConverter() {
            super(TableColumnConfig.class);
        }
    }

    /**
     * Factory for creating CommonDatatableConfigDO instances
     */
    public static class Factory {
        /**
         * Create new datatable config
         *
         * @param nodeId 节点ID
         * @param datatableId 数据表ID
         * @param configs 表配置
         * @return CommonDatatableConfigDO
         */
        public static CommonDatatableConfigDO newDatatableConfig(
                String nodeId,
                String datatableId,
                List<TableColumnConfig> configs) {
            return CommonDatatableConfigDO.builder()
                    .upk(new UPK(datatableId, nodeId))
                    .tableConfigs(configs != null ? configs : new ArrayList<>())
                    .source(DatatableSource.IMPORTED)
                    .build();
        }

        /**
         * Update existing datatable config
         *
         * @param existing 现有配置
         * @param configs 新的表配置
         * @return CommonDatatableConfigDO
         */
        public static CommonDatatableConfigDO updateDatatableConfig(
                CommonDatatableConfigDO existing,
                List<TableColumnConfig> configs) {
            existing.setTableConfigs(configs != null ? configs : new ArrayList<>());
            existing.setSource(DatatableSource.IMPORTED);
            return existing;
        }

        /**
         * 创建或更新数据表配置
         *
         * @param existingConfig 现有配置(可能为空)
         * @param datatableId 数据表ID
         * @param configs 表配置
         * @return CommonDatatableConfigDO
         */
        public static CommonDatatableConfigDO createOrUpdateConfig(
                Optional<CommonDatatableConfigDO> existingConfig,
                String nodeId,
                String datatableId,
                List<TableColumnConfig> configs) {
            return existingConfig
                    .map(existing -> updateDatatableConfig(existing, configs))
                    .orElseGet(() -> newDatatableConfig(nodeId, datatableId, configs));
        }
    }
} 