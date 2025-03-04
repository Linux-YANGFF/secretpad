package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;
import org.secretflow.secretpad.persistence.repository.CommonDatatableConfigRepository;
import org.secretflow.secretpad.service.CommonDatatableConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.extern.slf4j.Slf4j;
import java.util.List;
import java.util.Optional;

@Service
@Slf4j
public class CommonDatatableConfigServiceImpl implements CommonDatatableConfigService {
    
    @Autowired
    private CommonDatatableConfigRepository commonDatatableConfigRepository;
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommonDatatableConfigDO createOrUpdateConfig(
            String nodeId,
            String datatableId,
            List<CommonDatatableConfigDO.TableColumnConfig> configs) {
            
        Optional<CommonDatatableConfigDO> existingConfig = commonDatatableConfigRepository
                .findByDatatableId(datatableId);
        
        CommonDatatableConfigDO config = CommonDatatableConfigDO.Factory.createOrUpdateConfig(
                existingConfig,
                nodeId,
                datatableId,
                configs
        );
        
        commonDatatableConfigRepository.save(config);
        
        log.info("{} common config for datatableId: {}",
                existingConfig.isPresent() ? "Updated" : "Created",
                datatableId);
                
        return config;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteConfig(String datatableId) {
        commonDatatableConfigRepository.deleteById(new CommonDatatableConfigDO.UPK(datatableId, null));
    }
}