package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;

import java.util.List;

/**
 * PSI授权数据表视图对象
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PsiListDatatableVO {
    /**
     * 数据表ID
     */
    private String datatableId;
    
    /**
     * 授权节点ID
     */
    private String nodeId;
    
    /**
     * 被授权节点ID
     */
    private String grantNodeId;
    
    /**
     * 数据表名称
     */
    private String datatableName;
    
    /**
     * 数据表状态
     */
    private String status;
    
    /**
     * 数据表类型
     */
    private String type;
    
    /**
     * 数据源ID
     */
    private String datasourceId;
    
    /**
     * 数据源名称
     */
    private String datasourceName;
    
    /**
     * 数据源类型
     */
    private String datasourceType;

    /**
     * 表结构信息
     */
    private List<DatatableDTO.TableColumnDTO> schema;
} 