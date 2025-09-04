package org.secretflow.secretpad.service.model.project;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 项目任务数据表视图对象
 * 统一PSI和FI任务的数据表展示
 *
 * @author secretpad
 * @date 2025/01/20
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectJobDatatableVO {
    
    /**
     * 数据表ID
     */
    @Schema(description = "数据表ID")
    private String datatableId;
    
    /**
     * 数据表所属节点ID
     */
    @Schema(description = "数据表所属节点ID")
    private String nodeId;
    
    /**
     * 被授权节点ID
     */
    @Schema(description = "被授权节点ID")
    private String grantNodeId;
    
    /**
     * 数据表名称
     */
    @Schema(description = "数据表名称")
    private String datatableName;
    
    /**
     * 数据表状态
     */
    @Schema(description = "数据表状态")
    private String status;
    
    /**
     * 数据表类型
     */
    @Schema(description = "数据表类型")
    private String type;
    
    /**
     * 数据源ID
     */
    @Schema(description = "数据源ID")
    private String datasourceId;
    
    /**
     * 数据源名称
     */
    @Schema(description = "数据源名称")
    private String datasourceName;
    
    /**
     * 数据源类型
     */
    @Schema(description = "数据源类型")
    private String datasourceType;
    
    /**
     * 数据表结构
     */
    @Schema(description = "数据表结构")
    private List<DatatableDTO.TableColumnDTO> schema;
}