package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.errorcode.*;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.PsiDatatableDO;
import org.secretflow.secretpad.persistence.entity.PsiFeatureDatatableDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;
import org.secretflow.secretpad.persistence.entity.CommonFeatureDatatableConfigDO;
import org.secretflow.secretpad.persistence.repository.PsiDatatableRepository;
import org.secretflow.secretpad.persistence.repository.PsiFeatureDatatableRepository;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.CommonDatatableConfigRepository;
import org.secretflow.secretpad.service.DatatableAuthService;
import org.secretflow.secretpad.service.CommonDatatableConfigService;
import org.secretflow.secretpad.service.CommonFeatureDatatableConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.Optional;
import java.lang.Override;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class PsiDatatableServiceImpl implements DatatableAuthService {
    
    @Autowired
    private PsiDatatableRepository psiDatatableRepository;
    
    @Autowired
    private PsiFeatureDatatableRepository psiFeatureDatatableRepository;

    @Autowired
    private NodeRepository nodeRepository;

    @Autowired
    private CommonDatatableConfigService commonDatatableConfigService;

    @Autowired
    private CommonFeatureDatatableConfigService commonFeatureDatatableConfigService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateDatatableGrant(String datatableId, String nodeID, String grantNodeId,
                                      List<CommonDatatableConfigDO.TableColumnConfig> configs) {
         // 1. 处理通用配置
        CommonDatatableConfigDO configDO = commonDatatableConfigService.createOrUpdateConfig(
            nodeID,
            datatableId,
            configs
        );
        configDO.setGrantNodeId(grantNodeId);
        
        // 2. 验证授权节点
        validateGrantNodes(nodeID, grantNodeId);

        // 3. 处理PSI数据表授权
        Optional<PsiDatatableDO> existingPsiAuth = psiDatatableRepository
                .findByDtIdAndNodeIdAndGrandId(datatableId, nodeID, grantNodeId);

        if (!existingPsiAuth.isPresent()) {
            // 创建新授权
            PsiDatatableDO psiDatatable = PsiDatatableDO.Factory.newDatatableAuth(
                datatableId,
                nodeID,
                grantNodeId
            );
            psiDatatableRepository.save(psiDatatable);
            log.info("Created new PSI auth for datatableId: {}, nodeId: {}", datatableId, nodeID);
        }
    }
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePsiFeatureDatatableGrant(String featureTableId, String nodeID, String grantNodeId,
                                             List<CommonDatatableConfigDO.TableColumnConfig> configs, String dataSourceId) {
        
        commonFeatureDatatableConfigService.createOrUpdateConfig(featureTableId, grantNodeId, dataSourceId, configs);

        Optional<PsiFeatureDatatableDO> existingRecord = psiFeatureDatatableRepository
                .findByFeatureTableIdAndNodeIdAndGrandId(featureTableId, nodeID, grantNodeId);

        if (!existingRecord.isPresent()) {
            PsiFeatureDatatableDO psiFeatureDatatable = PsiFeatureDatatableDO.Factory.newPsiFeatureDatatable(
                featureTableId,
                nodeID,
                grantNodeId,
                dataSourceId
            );
            psiFeatureDatatableRepository.save(psiFeatureDatatable);
        }
    }
    
    // private void updatePsiGrantNodes(PsiFeatureDatatableDO existing, String newPsiGrantNodeId) {
    //     if (newPsiGrantNodeId != null) {
    //         existing.getUpk().setGrantNodeId(newPsiGrantNodeId);
    //     }
    // }

    /**
     * Open the psidatatable information by nodeId and datatableId
     *
     * @param nodeId      target nodeId
     * @param datatableId target datatableId
     * @return psi datatable data object
     */
    public PsiDatatableDO openPsiDatatable(final String nodeId, final String datatableId, final String grantNodeId) {
        final Optional<PsiDatatableDO> PsiDatatableOpt = psiDatatableRepository.findByDtIdAndNodeIdAndGrandId(datatableId, nodeId, grantNodeId);
        if (PsiDatatableOpt.isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.PSI_DATATABLE_NOT_EXISTS);
        }
        return PsiDatatableOpt.get();
    }

    /**
     * Open the psiFeatureDatatable information by nodeId and datatableId
     *
     * @param nodeId      target nodeId
     * @param datatableId target datatableId
     * @return psi datatable data object
     */
    public PsiFeatureDatatableDO openPsiFeatureDatatable(final String nodeId, final String featureTableId, final String grantNodeId) {
        final Optional<PsiFeatureDatatableDO> PsiFeatureDatatableOpt = psiFeatureDatatableRepository.findByFeatureTableIdAndNodeIdAndGrandId(featureTableId, nodeId, grantNodeId);
        if (PsiFeatureDatatableOpt.isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.PSI_DATATABLE_NOT_EXISTS);
        }
        return PsiFeatureDatatableOpt.get();
    }

    /**
     * 验证被授权节点是否都与当前节点建立了绑定关系
     * @param nodeId 当前节点ID
     * @param grantNodeIds 被授权节点ID列表
     */
    private void validateGrantNodes(String nodeId, String grantNodeId) {
        if (grantNodeId == null) {
            return;
        }
        
        // 获取当前节点的实例ID
        NodeDO currentNode = nodeRepository.findByNodeId(nodeId);
        if (currentNode == null) {
            throw SecretpadException.of(NodeErrorCode.NODE_NOT_EXIST_ERROR, nodeId);
        }
        
        // 查询所有被授权节点
        NodeDO grantNode = nodeRepository.findByNodeId(grantNodeId);
        
        // 检查是否所有被授权节点都存在
        if (grantNode == null) {
            throw SecretpadException.of(NodeErrorCode.NODE_NOT_EXIST_ERROR, grantNodeId);
        }
    }

} 