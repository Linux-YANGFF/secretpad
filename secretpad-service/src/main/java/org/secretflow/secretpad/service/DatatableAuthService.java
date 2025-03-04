package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;
import org.secretflow.secretpad.persistence.entity.PsiDatatableDO;
import org.secretflow.secretpad.persistence.entity.PsiFeatureDatatableDO;

import java.util.List;

public interface DatatableAuthService {
    /**
     * 更新或保存PSI数据表授权
     */
    void updateDatatableGrant(String datatableId, String nodeID, String grantNodeId, 
                                List<CommonDatatableConfigDO.TableColumnConfig> configs);
    
    /**
     * 更新或保存PSI特征表授权
     */
    void updatePsiFeatureDatatableGrant(String featureTableId, String nodeID, String grantNodeId,
                                       List<CommonDatatableConfigDO.TableColumnConfig> configs, String dataSourceId);

    PsiDatatableDO openPsiDatatable(final String nodeId, final String datatableId, final String grantNodeId);

    PsiFeatureDatatableDO openPsiFeatureDatatable(final String nodeId, final String featureTableId, final String grantNodeId);
} 