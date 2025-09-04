package org.secretflow.secretpad.service.model.datatable;

import org.secretflow.secretpad.common.annotation.OneOfType;
import org.secretflow.secretpad.service.model.project.TableColumnConfigParam;
import org.secretflow.secretpad.common.constant.DomainDataConstants;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class AddPsiDatatableGrantRequest {

    @Schema(description = "project id")
    @NotBlank
    private String projectId;
    
    @Schema(description = "project type")
    @NotBlank
    private String projectType; // PSI, MPC等
    
    @Schema(description = "node id")
    @NotBlank
    private String nodeId;

    @Schema(description = "datatable id")
    @NotBlank
    private String datatableId;

    @Schema(description = "grant node id")
    private String grantNodeId;

    @Schema(description = "column configs")
    private List<TableColumnConfigParam> configs;

    /**
     * Tee node id, it can be blank and has default value
     */
    @Schema(description = "tee node id")
    private String teeNodeId;

    /**
     * Datasource id, it can be blank and has default value
     */
    @Schema(description = "datasource id")
    private String datasourceId;

    @Schema(description = "table type")
    @OneOfType(types = {DomainDataConstants.DEFAULT_DATATABLE_TYPE, DomainDataConstants.HTTP_DATATABLE_TYPE})
    private String type = DomainDataConstants.DEFAULT_DATATABLE_TYPE;
}