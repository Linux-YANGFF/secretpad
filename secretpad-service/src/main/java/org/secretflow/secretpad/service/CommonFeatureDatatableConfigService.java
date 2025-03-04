package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.CommonFeatureDatatableConfigDO;
import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;

import java.util.List;

public interface CommonFeatureDatatableConfigService {
    /**
     * 创建或更新特征表配置
     *
     * @param datatableId 数据表ID
     * @param configs 表配置
     * @param source 数据来源
     * @return CommonFeatureDatatableConfigDO
     */
    CommonFeatureDatatableConfigDO createOrUpdateConfig(
            String featureTableId,
            String nodeId,
            String datasourceId,
            List<CommonDatatableConfigDO.TableColumnConfig> configs);

    /**
     * 删除特征表配置
     *
     * @param featureTableId 特征表ID
     */
    void deleteConfig(String featureTableId);
} 