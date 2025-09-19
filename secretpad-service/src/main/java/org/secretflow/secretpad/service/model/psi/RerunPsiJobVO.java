package org.secretflow.secretpad.service.model.psi;

import lombok.Builder;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

/**
 * Rerun PSI job view object
 *
 * @author yangfangfan
 * @date 2025/01/15
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class RerunPsiJobVO {

    /**
     * Original job id
     */
    private String originalJobId;

    /**
     * New job id
     */
    private String newJobId;

    /**
     * New job name
     */
    private String name;

    /**
     * Job description
     */
    private String description;
}