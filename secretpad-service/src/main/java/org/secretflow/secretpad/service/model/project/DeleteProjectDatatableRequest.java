package org.secretflow.secretpad.service.model.project;

import org.secretflow.secretpad.common.annotation.OneOfType;
import org.secretflow.secretpad.common.enums.DataTableTypeEnum;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Setter
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DeleteProjectDatatableRequest {

    @Schema(description = "project id")
    @NotBlank
    private String projectId;

    /**
     * Node id, it can not be blank
     */
    @Schema(description = "node id")
    @NotBlank
    private String nodeId;

    @Schema(description = "project name")
    private String projectName;

    /**
     * Datatable id, it can not be blank
     */
    @Schema(description = "datatable id")
    @NotBlank
    private String datatableId;

    @Schema(description = "datatable name")
    private String datatableName;

    @Schema(description = "table type")
    @OneOfType(types = {"HTTP", "CSV"})
    private String type = DataTableTypeEnum.CSV.name();
}


