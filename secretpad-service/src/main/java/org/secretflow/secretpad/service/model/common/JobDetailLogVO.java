package org.secretflow.secretpad.service.model.common;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class JobDetailLogVO {
    private String jobId;
    private String state;
    private String errMsg;
    private String taskId;
    private String taskState;
    private String taskErrMsg;
    private List<PartyLogVO> partyLogs;
}