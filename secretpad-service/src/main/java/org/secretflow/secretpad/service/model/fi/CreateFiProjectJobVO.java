package org.secretflow.secretpad.service.model.fi;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

/**
 * 创建联合预测任务响应
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateFiProjectJobVO {
    
    /**
     * 任务ID
     */
    @Schema(description = "任务ID")
    private String jobId;
    
    /**
     * 任务名称
     */
    @Schema(description = "任务名称")
    private String name;
    
    /**
     * 任务状态
     */
    @Schema(description = "任务状态")
    private String status;
}
