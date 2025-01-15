
package org.secretflow.secretpad.persistence.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public class ProjectJobTaskLogWithStatusDO {
    private ProjectJobTaskLogDO log;
    private String status;
    private String lable;
}