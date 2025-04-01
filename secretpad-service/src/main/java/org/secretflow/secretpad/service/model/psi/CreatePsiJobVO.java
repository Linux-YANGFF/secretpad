package org.secretflow.secretpad.service.model.psi;

import lombok.Builder;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

/**
 * Create psi job view object
 *
 * @author yangfangfan
 * @date 2025/03/10
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CreatePsiJobVO {

    /**
     * Job name
     */
    private String name;

    /**
     * Job id
     */
    private String jobId;
}
