package org.secretflow.secretpad.service.model.common;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 任务日志视图对象
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobLogsVO {
    private String jobId;
    private String status;
    private List<String> logs;
} 