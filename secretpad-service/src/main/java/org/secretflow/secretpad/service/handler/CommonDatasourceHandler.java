package org.secretflow.secretpad.service.handler;

import org.secretflow.secretpad.common.enums.DataSourceTypeEnum;
import org.secretflow.secretpad.common.errorcode.DatatableErrorCode;
import org.secretflow.secretpad.common.errorcode.DatasourceErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.manager.integration.datatable.AbstractDatatableManager;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.persistence.entity.ProjectDatatableDO;
import org.secretflow.secretpad.persistence.repository.ProjectDatatableRepository;
import org.secretflow.secretpad.service.graph.DistDataVO;
import org.secretflow.secretpad.service.handler.datasource.DatasourceHandler;
import org.secretflow.secretpad.service.model.datasource.DatasourceListInfoUnAggregate;

import com.google.common.collect.Lists;
import com.secretflow.spec.v1.DistData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class CommonDatasourceHandler {
    
    private final AbstractDatatableManager datatableManager;
    private final ProjectDatatableRepository projectDatatableRepository;
    private final Map<DataSourceTypeEnum, DatasourceHandler> datasourceHandlerMap;
    
    public List<DatasourceListInfoUnAggregate> listDatasources(String nodeId) {
        List<DatasourceListInfoUnAggregate> allDatasources = Lists.newArrayList();
        for (Map.Entry<DataSourceTypeEnum, DatasourceHandler> entry : datasourceHandlerMap.entrySet()) {
            try {
                List<DatasourceListInfoUnAggregate> datasources = entry.getValue().listDatasource(nodeId);
                allDatasources.addAll(datasources);
            } catch (Exception e) {
                log.warn("Failed to list datasources for type {} on node {}: {}", 
                    entry.getKey(), nodeId, e.getMessage());
            }
        }
        return allDatasources;
    }
    
    public Map<String, List<DatasourceListInfoUnAggregate>> listDatasourcesByType(String nodeId) {
        List<DatasourceListInfoUnAggregate> datasources = listDatasources(nodeId);
        return datasources.stream()
                .collect(Collectors.groupingBy(DatasourceListInfoUnAggregate::getType));
    }
    
    public boolean supportsDatasourceType(String nodeId, DataSourceTypeEnum type) {
        return listDatasources(nodeId).stream()
                .anyMatch(ds -> type.name().equals(ds.getType()));
    }
    
    public DatatableDTO findDatatable(String nodeId, String datatableId) {
        return datatableManager.findById(DatatableDTO.NodeDatatableId.from(nodeId, datatableId))
                .orElseThrow(() -> SecretpadException.of(DatatableErrorCode.DATATABLE_NOT_EXISTS, 
                    "Datatable not found: " + datatableId));
    }
    
    public DistData buildDistData(String projectId, String nodeId, String datatableId) {
        DatatableDTO datatableDTO = findDatatable(nodeId, datatableId);
        
        // Use ProjectDatatableDO for all projects
        List<ProjectDatatableDO> projectDatatables = projectDatatableRepository.findByDatableId(projectId, datatableId);
        if (projectDatatables.isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.DATATABLE_NOT_EXISTS, 
                "Project datatable not found: " + datatableId);
        }
        
        ProjectDatatableDO projectDatatable = projectDatatables.stream()
                .filter(pdt -> pdt.getUpk().getNodeId().equals(nodeId))
                .findFirst()
                .orElseThrow(() -> SecretpadException.of(DatatableErrorCode.DATATABLE_NOT_EXISTS, 
                    "Project datatable not found for node: " + nodeId));
        
        return DistDataVO.fromDatatable(projectDatatable, datatableDTO);
    }
    

    
    public DataSourceTypeEnum getDatasourceType(String nodeId, String datatableId) {
        DatatableDTO datatableDTO = findDatatable(nodeId, datatableId);
        return DataSourceTypeEnum.valueOf(datatableDTO.getDatasourceType());
    }
    
    public String getDatasourceId(String nodeId, String datatableId) {
        DatatableDTO datatableDTO = findDatatable(nodeId, datatableId);
        return datatableDTO.getDatasourceId();
    }
    
    public boolean isDatatableExists(String nodeId, String datatableId) {
        return datatableManager.findById(DatatableDTO.NodeDatatableId.from(nodeId, datatableId))
                .isPresent();
    }
    
    public void validateDatasourceSupport(String nodeId, String datatableId) {
        if (!isDatatableExists(nodeId, datatableId)) {
            throw SecretpadException.of(DatatableErrorCode.DATATABLE_NOT_EXISTS, 
                "Datatable not found: " + datatableId);
        }
        
        DataSourceTypeEnum type = getDatasourceType(nodeId, datatableId);
        
        // LOCAL类型数据源是通过Kuscia直接管理的CSV文件，不需要特殊处理器验证
        if (type == DataSourceTypeEnum.LOCAL) {
            return;
        }
        
        if (!supportsDatasourceType(nodeId, type)) {
            throw SecretpadException.of(DatasourceErrorCode.DATA_SOURCE_NOT_FOUND, 
                "Datasource type not supported: " + type);
        }
    }
}