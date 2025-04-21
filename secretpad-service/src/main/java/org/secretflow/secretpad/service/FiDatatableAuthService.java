package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO.TableColumnConfig;

import java.util.List;

/**
 * FI数据表授权服务接口
 */
public interface FiDatatableAuthService {
    
    /**
     * 更新普通数据表授权
     *
     * @param datatableId 数据表ID
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被授权节点ID
     * @param columnConfigs 列配置
     */
    void updateDatatableGrant(String datatableId, String nodeId, String grantNodeId, List<TableColumnConfig> columnConfigs);
    
    /**
     * 更新特征数据表授权
     *
     * @param featureTableId 特征数据表ID
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被授权节点ID
     * @param columnConfigs 列配置
     * @param datasourceId 数据源ID
     */
    void updateFiFeatureDatatableGrant(String featureTableId, String nodeId, String grantNodeId, 
                                       List<TableColumnConfig> columnConfigs, String datasourceId);
    
    /**
     * 删除数据表授权
     *
     * @param datatableId 数据表ID
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被授权节点ID
     */
    void deleteDatatableGrant(String datatableId, String nodeId, String grantNodeId);
    
    /**
     * 删除特征数据表授权
     *
     * @param featureTableId 特征数据表ID
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被授权节点ID
     * @param datasourceId 数据源ID
     */
    void deleteFeatureDatatableGrant(String featureTableId, String nodeId, String grantNodeId, String datasourceId);
}
