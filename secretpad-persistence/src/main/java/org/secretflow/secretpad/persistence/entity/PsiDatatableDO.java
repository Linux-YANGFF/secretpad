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
 * PSI数据表授权实体类
 *
 * @author yangfangfan
 * @date 2025/03/05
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

    // @ManyToOne(fetch = FetchType.LAZY)
    // @JoinColumns({
    //         @JoinColumn(name = "datatable_id", referencedColumnName = "datatable_id",
    //                 insertable = false, updatable = false),
    //         @JoinColumn(name = "node_id", referencedColumnName = "node_id",
    //                 insertable = false, updatable = false)
    // })
    // @JsonIgnore
    // private CommonDatatableConfigDO commonConfig;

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
     * Factory for creating PsiDatatableDO instances
    */
    public static class Factory {
        public static PsiDatatableDO newDatatableAuth(String datatableId, String nodeId, 
                        String grantNodeId) {
            return PsiDatatableDO.builder()
                    .upk(new UPK(datatableId, nodeId, grantNodeId))
                    .build();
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

        @Column(name = "grant_node_id", nullable = false, length = 64)
        private String grantNodeId;
    }
}