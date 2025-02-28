package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.errorcode.*;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.PsiDatatableDO;
import org.secretflow.secretpad.persistence.entity.PsiFeatureDatatableDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.repository.PsiDatatableRepository;
import org.secretflow.secretpad.persistence.repository.PsiFeatureDatatableRepository;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.service.DatatableAuthService;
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
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateDatatableGrant(String datatableId, String nodeID, List<String> grantNodeIds,
                                      List<PsiDatatableDO.TableColumnConfig> configs) {
        // 验证所有被授权节点是否与当前节点建立了绑定关系
        validateGrantNodes(nodeID, grantNodeIds);

        Optional<PsiDatatableDO> existingRecord = psiDatatableRepository
                .findByDatatableIdAndNodeId(datatableId, nodeID);

        if (existingRecord.isPresent()) {
            PsiDatatableDO existing = existingRecord.get();
            updatePsiGrantNodes(existing, grantNodeIds);
            existing.setTableConfigs(configs);
            psiDatatableRepository.save(existing);
        } else {
            PsiDatatableDO psiDatatable = PsiDatatableDO.Factory.newDatatableAuth(
                datatableId,
                nodeID,
                grantNodeIds,
                configs
            );
            psiDatatableRepository.save(psiDatatable);
        }
    }
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePsiFeatureDatatableGrant(String featureTableId, String nodeID, List<String> grantNodeIds,
                                             List<PsiDatatableDO.TableColumnConfig> configs, String dataSourceId) {
        Optional<PsiFeatureDatatableDO> existingRecord = psiFeatureDatatableRepository
                .findByFeatureTableIdAndNodeId(featureTableId, nodeID);

        if (existingRecord.isPresent()) {
            PsiFeatureDatatableDO existing = existingRecord.get();
            updateGrantNodes(existing, grantNodeIds);
            existing.setTableConfigs(configs);
            psiFeatureDatatableRepository.save(existing);
        } else {
            PsiFeatureDatatableDO psiFeatureDatatable = PsiFeatureDatatableDO.Factory.newPsiFeatureDatatable(
                featureTableId,
                nodeID,
                grantNodeIds,
                configs,
                dataSourceId
            );
            psiFeatureDatatableRepository.save(psiFeatureDatatable);
        }
    }
    
    private void updatePsiGrantNodes(PsiDatatableDO existing, List<String> newPsiGrantNodeIds) {
        // Set<String> existingNodes = new HashSet<>(Arrays.asList(existing.getGrantNodeIds().split(",")));
        // existingNodes.addAll(newGrantNodeIds);
        existing.setGrantNodeIds(newPsiGrantNodeIds);
    }
    
    private void updateGrantNodes(PsiFeatureDatatableDO existing, List<String> newGrantNodeIds) {
        // Set<String> existingNodes = new HashSet<>(Arrays.asList(existing.getGrantNodeIds().split(",")));
        // existingNodes.addAll(newGrantNodeIds);
        // existing.setGrantNodeIds(String.join(",", existingNodes));
        existing.setGrantNodeIds(newGrantNodeIds);
    }

    /**
     * Open the psidatatable information by nodeId and datatableId
     *
     * @param nodeId      target nodeId
     * @param datatableId target datatableId
     * @return psi datatable data object
     */
    public PsiDatatableDO openPsiDatatable(final String nodeId, final String datatableId) {
        final Optional<PsiDatatableDO> PsiDatatableOpt = psiDatatableRepository.findByDatatableIdAndNodeId(datatableId, nodeId);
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
    public PsiFeatureDatatableDO openPsiFeatureDatatable(final String nodeId, final String featureTableId) {
        final Optional<PsiFeatureDatatableDO> PsiFeatureDatatableOpt = psiFeatureDatatableRepository.findByFeatureTableIdAndNodeId(featureTableId, nodeId);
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
    private void validateGrantNodes(String nodeId, List<String> grantNodeIds) {
        if (CollectionUtils.isEmpty(grantNodeIds)) {
            return;
        }
        
        // 获取当前节点的实例ID
        NodeDO currentNode = nodeRepository.findByNodeId(nodeId);
        if (currentNode == null) {
            throw SecretpadException.of(NodeErrorCode.NODE_NOT_EXIST_ERROR, nodeId);
        }
        
        // 查询所有被授权节点
        List<NodeDO> grantNodes = nodeRepository.findByNodeIdIn(grantNodeIds);
        
        // 检查是否所有被授权节点都存在
        if (grantNodes.size() != grantNodeIds.size()) {
            Set<String> existingNodeIds = grantNodes.stream()
                    .map(NodeDO::getNodeId)
                    .collect(Collectors.toSet());
            List<String> notFoundNodes = grantNodeIds.stream()
                    .filter(id -> !existingNodeIds.contains(id))
                    .collect(Collectors.toList());
            throw SecretpadException.of(NodeErrorCode.NODE_NOT_EXIST_ERROR, 
                    "Grand Nodes not found: " + String.join(", ", notFoundNodes));
        }
    }

} 