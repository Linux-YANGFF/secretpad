package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.errorcode.DatatableErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;
import org.secretflow.secretpad.persistence.entity.FiDatatableDO;
import org.secretflow.secretpad.persistence.entity.FiFeatureDatatableDO;
import org.secretflow.secretpad.persistence.repository.FiDatatableRepository;
import org.secretflow.secretpad.persistence.repository.FiFeatureDatatableRepository;
import org.secretflow.secretpad.service.FiDatatableAuthService;
import org.secretflow.secretpad.service.CommonDatatableConfigService;
import org.secretflow.secretpad.service.CommonFeatureDatatableConfigService;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.common.errorcode.NodeErrorCode;
import org.secretflow.secretpad.persistence.repository.NodeRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * FI数据表授权服务实现类
 */
@Service
public class FiDatatableAuthServiceImpl implements FiDatatableAuthService {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(FiDatatableAuthServiceImpl.class);
    
    @Autowired
    private FiDatatableRepository fiDatatableRepository;
    
    @Autowired
    private FiFeatureDatatableRepository fiFeatureDatatableRepository;

    @Autowired
    private CommonDatatableConfigService commonDatatableConfigService;

    @Autowired
    private CommonFeatureDatatableConfigService commonFeatureDatatableConfigService;


    @Autowired
    private NodeRepository nodeRepository;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateDatatableGrant(String datatableId, String nodeId, String grantNodeId, List<CommonDatatableConfigDO.TableColumnConfig> columnConfigs) {
        
        // 1. 处理通用配置
        CommonDatatableConfigDO configDO = commonDatatableConfigService.createOrUpdateConfig(
            nodeId,
            datatableId,
            columnConfigs
        );
        configDO.setGrantNodeId(grantNodeId);

        validateGrantNodes(nodeId, grantNodeId);
        
        // 2. 处理联合预测授权
        Optional<FiDatatableDO> existingGrant = fiDatatableRepository.findByDatatableIdAndNodeIdAndGrantNodeId(
                datatableId, nodeId, grantNodeId);
        
        if (!existingGrant.isPresent()) {
            // 创建新授权
            FiDatatableDO fiDatatable = FiDatatableDO.Factory.newDatatableAuth(
                datatableId,
                nodeId,
                grantNodeId
            );
            
            fiDatatableRepository.save(fiDatatable);
            LOGGER.info("Created new FI datatable grant: datatableId={}, nodeId={}, grantNodeId={}", 
                    datatableId, nodeId, grantNodeId);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateFiFeatureDatatableGrant(String featureTableId, String nodeId, String grantNodeId, 
                                             List<CommonDatatableConfigDO.TableColumnConfig> columnConfigs, String datasourceId) {
        
        validateGrantNodes(nodeId, grantNodeId);
        
        // 1. 处理通用配置
        commonFeatureDatatableConfigService.createOrUpdateConfig(featureTableId, grantNodeId, datasourceId, columnConfigs);
        // 查询是否已有授权记录
        Optional<FiFeatureDatatableDO> existingGrant = fiFeatureDatatableRepository.findByFeatureTableIdAndNodeIdAndGrantNodeId(
                featureTableId, nodeId, grantNodeId);
        
        if (!existingGrant.isPresent()) {
            // 创建新授权
            FiFeatureDatatableDO fiFeatureDatatable = FiFeatureDatatableDO.Factory.newFiFeatureDatatable(
                featureTableId, nodeId, grantNodeId, datasourceId);
            
            fiFeatureDatatableRepository.save(fiFeatureDatatable);
            LOGGER.info("Created new FI feature datatable grant: featureTableId={}, nodeId={}, grantNodeId={}", 
                    featureTableId, nodeId, grantNodeId);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDatatableGrant(String datatableId, String nodeId, String grantNodeId) {
        Optional<FiDatatableDO> grantOpt = fiDatatableRepository.findByDatatableIdAndNodeIdAndGrantNodeId(
                datatableId, nodeId, grantNodeId);
        
        if (!grantOpt.isPresent()) {
            throw SecretpadException.of(DatatableErrorCode.FI_DATATABLE_NOT_EXISTS,
                    "FI datatable grant does not exist: " + datatableId + ", node: " + nodeId + ", grant: " + grantNodeId);
        }
        
        FiDatatableDO grant = grantOpt.get();
        fiDatatableRepository.delete(grant);
        LOGGER.info("Deleted FI datatable grant: datatableId={}, nodeId={}, grantNodeId={}", 
                datatableId, nodeId, grantNodeId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteFeatureDatatableGrant(String featureTableId, String nodeId, String grantNodeId, String datasourceId) {
        Optional<FiFeatureDatatableDO> grantOpt = fiFeatureDatatableRepository.findByFeatureTableIdAndNodeIdAndGrantNodeId(
                featureTableId, nodeId, grantNodeId);
        
        if (!grantOpt.isPresent()) {
            throw SecretpadException.of(DatatableErrorCode.FI_FEATURE_DATATABLE_NOT_EXISTS,
                    "FI feature datatable grant does not exist: " + featureTableId + ", node: " + nodeId + ", grant: " + grantNodeId);
        }
        
        FiFeatureDatatableDO grant = grantOpt.get();
        fiFeatureDatatableRepository.delete(grant);
        LOGGER.info("Deleted FI feature datatable grant: featureTableId={}, nodeId={}, grantNodeId={}, datasourceId={}", 
                featureTableId, nodeId, grantNodeId, datasourceId);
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
