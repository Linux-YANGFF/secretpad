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
     */
    private String createTime;

    /**
     * 是否PSI授权
     */
    private int isPsiGranted;

    /**
     * 是否联合预测授权
     */
    private int isFiGranted;

    /**
     * Datatable table column view object list
     */
    @Schema(description = "datatable table schema")
    private List<TableColumnVO> schema;

    /**
     * PSI数据表信息
     */
    @Schema(description = "PSI数据表信息")
    private PsiDatatableVO psiDatatableVO;

    /**
     * 联合预测数据表信息
     */
    @Schema(description = "联合预测数据表信息")
    private FiDatatableVO fiDatatableVO;
    
} 