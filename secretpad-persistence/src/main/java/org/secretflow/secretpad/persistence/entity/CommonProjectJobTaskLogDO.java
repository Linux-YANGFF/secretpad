package org.secretflow.secretpad.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import java.util.List;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.io.Serial;

@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "common_project_job_task_log")
@ToString
public class CommonProjectJobTaskLogDO extends BaseAggregationRoot<CommonProjectJobTaskLogDO> {

    @EmbeddedId
    private UPK upk;

    @Column(name = "log_level", nullable = false)
    private String logLevel;

    @Column(name = "log_time", nullable = false)
    private LocalDateTime logTime;

    @Column(name = "log_message", columnDefinition = "TEXT", nullable = false)
    private String logMessage;
    
    @Column(name = "initiator_id", nullable = false)
    private String initiatorId;

    @Column(name = "task_phase")
    private String taskPhase;
    
    @Column(name = "party_id")
    private String partyId;

    @Override
    public String getNodeId() {
        return initiatorId;
    }

    @Override
    public List<String> getNodeIds() {
        return Arrays.asList(initiatorId, partyId);
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @EqualsAndHashCode
    @Embeddable
    @ToString
    public static class UPK {
        @Serial
        private static final long serialVersionUID = 291568296509217012L;

        @Column(name = "job_id", nullable = false)
        private String jobId;

        @Column(name = "project_id", nullable = false)
        private String projectId;
    }
} 