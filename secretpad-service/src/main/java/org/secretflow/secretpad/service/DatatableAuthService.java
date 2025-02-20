package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.PsiDatatableDO;
import org.secretflow.secretpad.persistence.entity.PsiFeatureDatatableDO;

import java.util.List;

public interface DatatableAuthService {
    /**
     * 更新或保存PSI数据表授权
     */
    void updateDatatableGrant(String datatableId, String nodeID, List<String> grantNodeIds, 
                                List<PsiDatatableDO.TableColumnConfig> configs);
    
    /**
     * 更新或保存PSI特征表授权
     */
    void updatePsiFeatureDatatableGrant(String featureTableId, String nodeID, List<String> grantNodeIds,
                                       List<PsiDatatableDO.TableColumnConfig> configs, String dataSourceId);

    PsiDatatableDO openPsiDatatable(final String nodeId, final String datatableId);

    PsiFeatureDatatableDO openPsiFeatureDatatable(final String nodeId, final String featureTableId);
} 