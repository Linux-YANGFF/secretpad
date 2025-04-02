package org.secretflow.secretpad.service.model.psi;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 下载PSI结果请求
 */
@Builder
@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class DownloadPsiResultRequest {

    /**
     * 任务ID
     */
    @Schema(description = "任务ID")
    private String jobId;

    /**
     * 节点ID
     */
    @Schema(description = "节点ID")
    private String nodeId;

    /**
     * 结果文件ID
     */
    @Schema(description = "结果文件ID")
    private String domainDataId;
} 