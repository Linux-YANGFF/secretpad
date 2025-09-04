package org.secretflow.secretpad.service.model.project;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * 项目任务数据表请求
 * 统一PSI和FI任务的数据表请求
 *
 * @author secretpad
 * @date 2025/01/20
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ProjectJobDatatablesRequest {

    /**
     * 节点ID
     */
    @Schema(description = "节点ID")
    private String nodeId;
    
    /**
     * 项目ID
     */
    @Schema(description = "项目ID")
    private String projectId;
}