package org.secretflow.secretpad.service.model.graph;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 启动通用任务VO
 * 
 * @author yangfangfan
 * @date 2025/03/18
 */
@Data
@AllArgsConstructor
public class StartCommonJobVO {
    /**
     * job ID
     */
    private String jobId;
    /**
     * task ID
     */
    private String taskId;
}
