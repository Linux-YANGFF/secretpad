package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;

import java.util.List;

public interface CommonDatatableConfigService {
    /**
     * 创建或更新数据表配置
     * @param nodeId 节点ID
     * @param datatableId 数据表ID
     * @param configs 表配置
     * @return CommonDatatableConfigDO
     */
    CommonDatatableConfigDO createOrUpdateConfig(   
            String nodeId,
            String datatableId,
            List<CommonDatatableConfigDO.TableColumnConfig> configs);

    /**
     * 删除数据表配置
     *
     * @param datatableId 数据表ID
     */
    void deleteConfig(String datatableId);
} 