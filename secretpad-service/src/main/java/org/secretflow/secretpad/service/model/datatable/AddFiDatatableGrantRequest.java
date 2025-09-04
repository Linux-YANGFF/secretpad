package org.secretflow.secretpad.service.model.datatable;

import org.secretflow.secretpad.service.model.project.TableColumnConfigParam;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * 添加联合预测数据表授权请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AddFiDatatableGrantRequest {
    
    /**
     * 项目ID
     */
    @NotBlank
    private String projectId;
    
    /**
     * 数据表ID
     */
    @NotBlank
    private String datatableId;
    
    /**
     * 数据所属节点ID
     */
    @NotBlank
    private String nodeId;
    
    /**
     * 被授权节点ID
     */
    @NotBlank
    private String grantNodeId;
    
    /**
     * 数据表类型
     */
    private String type;
    
    /**
     * 数据源ID（HTTP类型需要）
     */
    private String datasourceId;
    
    /**
     * 列配置参数列表
     */
    private List<TableColumnConfigParam> configs;
}