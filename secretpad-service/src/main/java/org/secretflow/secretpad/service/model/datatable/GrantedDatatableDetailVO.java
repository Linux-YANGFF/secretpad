package org.secretflow.secretpad.service.model.datatable;

import lombok.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GrantedDatatableDetailVO {
    /**
     * 数据表名称
     */
    private String datatableName;
    
    /**
     * 数据表ID
     */
    private String datatableId;
    
    /**
     * 数据表配置
     */
    private List<TableColumnVO> tableConfigs;
    
    /**
     * 数据表类型
     */
    private String type;
    
    /**
     * 授权节点名称
     */
    private String nodeName;
    
    /**
     * 授权节点ID
     */
    private String nodeId;
    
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
     * 数据表状态
     */
    private String status;

    /**
     * 数据表创建时间
     * @deprecated 已废弃，数据表创建时间信息不再提供
     */
    @Deprecated
    private String createTime;

    /**
     * Datatable table column view object list
     */
    @Schema(description = "datatable table schema")
    private List<TableColumnVO> schema;

    /**
     * 授权的项目ID列表
     */
    @Schema(description = "授权的项目ID列表")
    private List<String> projectIds;
}