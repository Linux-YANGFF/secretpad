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
 * FI数据表实体类
 */
@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "fi_datatable")
@ToString
public class FiDatatableDO extends BaseAggregationRoot<FiDatatableDO> {
    
    /**
     * Psi datatable unique primary key
     */
    @EmbeddedId
    private FiDatatableDO.UPK upk;

    @Override
    @JsonIgnore
    public String getProjectId() {
        // PSI数据表不属于特定项目，返回null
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

    @Override
    @JsonIgnore
    public List<String> getNodeIds() {
        List<String> nodeIds = new ArrayList<>();
        // 添加当前节点
        if (upk != null && upk.nodeId != null) {
            nodeIds.add(upk.nodeId);
        }
        // 添加授权节点
        if (upk != null && upk.grantNodeId != null) {
            nodeIds.add(upk.grantNodeId);
        }

        return nodeIds;
    }

    @JsonIgnore
    public String getGrantNodeId() {
        return upk != null ? upk.grantNodeId : null;
    }
    
    /**
     * Factory for creating FiDatatableDO instances
    */
    public static class Factory {
        public static FiDatatableDO newDatatableAuth(String datatableId, String nodeId, 
                        String grantNodeId) {
            return FiDatatableDO.builder()
                    .upk(new UPK(datatableId, nodeId, grantNodeId))
                    .build();
        }
    }
    /**
     * 联合主键类
     */
    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @Builder
    @ToString
    public static class UPK implements Serializable {
        @Serial
        private static final long serialVersionUID = 291568296509217012L;

        @Column(name = "datatable_id", nullable = false)
        private String datatableId;

        @Column(name = "node_id", nullable = false)
        private String nodeId;

        @Column(name = "grant_node_id", nullable = false)
        private String grantNodeId;
    }
}
