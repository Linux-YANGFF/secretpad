package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PsiJobStatusVO {
    private String jobId;
    private String status;
    private String errMsg;
    private Date startTime;
    private Date finishedTime;
    private Double progress; // 0-100
} 