package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.persistence.entity.CommonFeatureDatatableConfigDO;
import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;
import org.secretflow.secretpad.persistence.repository.CommonFeatureDatatableConfigRepository;
import org.secretflow.secretpad.service.CommonFeatureDatatableConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.extern.slf4j.Slf4j;
import java.util.List;
import java.util.Optional;

@Service
@Slf4j
public class CommonFeatureDatatableConfigServiceImpl implements CommonFeatureDatatableConfigService {
    
    @Autowired
    private CommonFeatureDatatableConfigRepository commonFeatureDatatableConfigRepository;
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommonFeatureDatatableConfigDO createOrUpdateConfig(
            String featureTableId,
            String nodeId,
            String datasourceId,
            List<CommonDatatableConfigDO.TableColumnConfig> configs) {
            
        Optional<CommonFeatureDatatableConfigDO> existingConfig = commonFeatureDatatableConfigRepository
                .findByFeatureTableIdAndNodeId(featureTableId, nodeId);
        
        CommonFeatureDatatableConfigDO config = CommonFeatureDatatableConfigDO.Factory.createOrUpdateConfig(
                existingConfig,
                featureTableId,
                nodeId,
                datasourceId,
                configs
        );
        
        commonFeatureDatatableConfigRepository.save(config);
        
        log.info("{} common feature config for featureTableId: {}",
                existingConfig.isPresent() ? "Updated" : "Created",
                featureTableId);
                
        return config;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteConfig(String featureTableId) {
        commonFeatureDatatableConfigRepository.deleteById(new CommonFeatureDatatableConfigDO.UPK(featureTableId, null, null));
    }
} 