package org.secretflow.secretpad.service.model.common;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 任务状态视图对象
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobStatusVO {
    private String jobId;
    private String status;
    private String errMsg;
    private Date startTime;
    private Date finishedTime;
    private Double progress; // 0-100
} 