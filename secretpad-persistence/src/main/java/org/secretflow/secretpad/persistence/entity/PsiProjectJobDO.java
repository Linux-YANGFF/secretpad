package org.secretflow.secretpad.persistence.entity;

import java.io.Serializable;
import java.io.Serial;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * PSI项目任务实体类
 *
 * @author yangfangfan
 * @date 2025/03/12
 */
@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "psi_project_job")
@ToString
public class PsiProjectJobDO extends BaseAggregationRoot<PsiProjectJobDO> {
    
    @EmbeddedId
    private UPK upk;
    
    @Column(name = "name", nullable = false)
    private String name;
    
    @Column(name = "description")
    private String description;
    
    @Column(name = "status", nullable = false)
    private String status;
    
    @Column(name = "err_msg")
    private String errMsg;
    
    @Column(name = "start_time")
    private LocalDateTime startTime;
    
    @Column(name = "finished_time")
    private LocalDateTime finishedTime;

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @EqualsAndHashCode
    @Embeddable
    @ToString
    public static class UPK implements Serializable {
        @Serial
        private static final long serialVersionUID = 291568296509217012L;

        @Column(name = "job_id", nullable = false)
        private String jobId;

        @Column(name = "project_id", nullable = false)
        private String projectId;
        
    }
}