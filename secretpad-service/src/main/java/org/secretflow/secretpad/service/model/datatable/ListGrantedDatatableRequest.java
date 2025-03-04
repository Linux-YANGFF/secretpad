package org.secretflow.secretpad.service.model.datatable;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.lang.Nullable;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListGrantedDatatableRequest {
    /**
     * 每页数据量
     */
    @Schema(description = "page size")
    Integer pageSize;
    
    /**
     * 当前页码，从1开始
     */
    @Schema(description = "page number")
    Integer pageNumber;
    
    /**
     * 数据表名称过滤
     */
    @Schema(description = "datatable name filter")
    @Nullable
    String datatableNameFilter;
    
    /**
     * 状态过滤
     */
    @Schema(description = "status filter")
    @Nullable
    String statusFilter;
    
    /**
     * 本节点ID（被授权节点）
     */
    @Schema(description = "node id")
    private String nodeId;
    
    /**
     * 数据表类型
     */
    @Schema(description = "table types")
    List<String> types;
}
