package org.secretflow.secretpad.service.model.fi;

import lombok.Builder;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FiJobStatusRequest {

    /**
     * 联合预测任务ID列表
     */
    @NotEmpty(message = "jobIds不能为空")
    private List<String> jobIds;
}
