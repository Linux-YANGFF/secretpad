package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.common.constant.DomainConstants;
import org.secretflow.secretpad.persistence.converter.BaseObjectListJsonConverter;
import org.secretflow.secretpad.persistence.converter.StringListJsonConverter;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.*;
import org.apache.commons.lang3.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * PSI数据表授权实体类
 */
@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "psi_datatable")
@ToString
public class PsiDatatableDO extends BaseAggregationRoot<PsiDatatableDO> {

    /**
     * Psi datatable unique primary key
     */
    @EmbeddedId
    private PsiDatatableDO.UPK upk;

    @Override
    @JsonIgnore
    public String getProjectId() {
        // PSI数据表不属于特定项目，返回null
        return null;
    }

    /**
     * Psi datatable configuration list
     */
    @Column(name = "table_configs", nullable = false, columnDefinition = "text")
    @Convert(converter = TableConfigConverter.class)
    @Builder.Default
    private List<TableColumnConfig> tableConfigs = new ArrayList<>();

    /**
     * Psi datatable source
     * IMPORTED or CREATED
     */
    @Column(name = "source", nullable = false)
    @Enumerated(EnumType.STRING)
    private DatatableSource source;

    /**
     * 授权节点ID列表，逗号分隔
     */
    @Column(name = "psi_grant_node_ids")
    @Convert(converter = StringListJsonConverter.class)
    private List<String> grantNodeIds;

    /**
     * Get associateKey list from datatable configuration list
     */
    public List<String> getAssociateKey() {
        return this.getTableConfigs().stream()
                .filter(TableColumnConfig::isAssociateKey)
                .map(TableColumn::getColName)
                .collect(Collectors.toList());
    }

    /**
     * Get groupKey list from datatable configuration list
     */
    public List<String> getGroupKey() {
        return this.getTableConfigs().stream()
                .filter(TableColumnConfig::isGroupKey)
                .map(TableColumn::getColName)
                .collect(Collectors.toList());
    }

    /**
     * Get labelKey list from datatable configuration list
     */
    public List<String> getLabelKeys() {
        return this.getTableConfigs().stream()
                .filter(TableColumnConfig::isLabelKey)
                .map(TableColumn::getColName)
                .collect(Collectors.toList());
    }

    @Override
    @JsonIgnore
    public String getNodeId() {
        if (upk != null && StringUtils.equals(DomainConstants.DomainEmbeddedNodeEnum.tee.name(), upk.nodeId)) {
            return null;
        }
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
        if (grantNodeIds != null) {
            nodeIds.addAll(grantNodeIds);
        }

        return nodeIds;
    }

    /**
     * Psi datatable source class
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
     * Factory for creating PsiDatatableDO instances
    */
    public static class Factory {
        public static PsiDatatableDO newDatatableAuth(String datatableId, String nodeId, 
                        List<String> grantNodeIds, List<TableColumnConfig> configs) {
            return PsiDatatableDO.builder()
                    .upk(new UPK(datatableId, nodeId))
                    .grantNodeIds(grantNodeIds != null ? grantNodeIds : new ArrayList<>())
                    .tableConfigs(configs)
                    .source(DatatableSource.IMPORTED)
                    .build();
        }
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
    @Builder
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

}