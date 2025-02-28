package org.secretflow.secretpad.service.model.datatable;

import org.secretflow.secretpad.common.constant.DomainDataConstants;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.persistence.entity.TeeNodeDatatableManagementDO;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectTableVO {
    /**
     * 项目类型（PSI、MPC等）
     */
    private String projectType;
    
    /**
     * 授权的节点ID列表
     */
    private List<String> grantNodeIds;
    
    /**
     * 创建时间
     */
    private Date gmtCreate;
    
    /**
     * 表配置信息
     */
    private List<TableColumnConfig> tableConfigs;
}

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TableColumnConfig {
    private String colName;
    private boolean isAssociateKey;
    private boolean isGroupKey;
    private boolean isLabelKey;
} 