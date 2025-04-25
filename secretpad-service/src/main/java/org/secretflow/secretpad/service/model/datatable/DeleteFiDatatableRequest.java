package org.secretflow.secretpad.service.model.datatable;

import org.secretflow.secretpad.common.annotation.OneOfType;
import org.secretflow.secretpad.common.enums.DataTableTypeEnum;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

/**
 * 删除联合预测数据表请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeleteFiDatatableRequest {
    
    /**
     * 数据表ID
     */
    @Schema(description = "datatable id")
    @NotBlank
    private String datatableId;
    
    /**
     * 数据所属节点ID
     */
    @Schema(description = "node id")
    @NotBlank
    private String nodeId;
    
    /**
     * 被授权节点ID
     */
    @Schema(description = "grant node id")
    @NotBlank
    private String grantNodeId;
    
    /**
     * 数据源ID（HTTP类型需要）
     */
    @Schema(description = "datasource id")
    @NotBlank
    private String datasourceId;

    @Schema(description = "table type")
    @OneOfType(types = {"HTTP", "CSV"})
    private String type = DataTableTypeEnum.CSV.name();
}