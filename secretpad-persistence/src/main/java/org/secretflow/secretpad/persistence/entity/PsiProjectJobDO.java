package org.secretflow.secretpad.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.Where;
import org.secretflow.secretpad.common.constant.DomainConstants;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.converter.SqliteLocalDateTimeConverter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * Project job data object
 *
 * @author yangfangfan
 * @date 2025/03/05
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "psi_project_job")
@SQLDelete(sql = "update psi_project_job set is_deleted = 1 where job_id = ? and project_id = ?")
@Where(clause = "is_deleted = 0")
public class PsiProjectJobDO extends BaseAggregationRoot<PsiProjectJobDO>{

    /**
     * Project job unique primary key
     */
    @EmbeddedId
    private ProjectJobDO.UPK upk;

    /**
     * Project job name
     */
    @Column(name = "name", nullable = false, length = 40)
    private String name;

    /**
     * Project graph job status
     * When created, it must be running.
     */
    @Column(name = "status", nullable = false)
    @Builder.Default
    @Enumerated(value = EnumType.STRING)
    private CommonJobStatusEnum status = CommonJobStatusEnum.RUNNING;

    /**
     * Project job finish time
     * NOTE: this time is UTC time
     */
    @Column(name = "finished_time", nullable = true)
    @Convert(converter = SqliteLocalDateTimeConverter.class)
    private LocalDateTime finishedTime;

    /**
     * Project job error message
     */
    @Column(name = "err_msg", nullable = true)
    private String errMsg;

    /**
     * Initiator node id
     */
    @Column(name = "initiator_node_id", nullable = true)
    private String initiatorNodeId;

    /**
     * Partner node id
     */
    @Column(name = "partner_node_id", nullable = true)
    private String partnerNodeId;

    /**
     * Host node id
     */
    @Column(name = "host_node_id", nullable = true)
    private String hostNodeId;

    /**
     * Description
     */
    @Column(name = "description", nullable = true)
    private String description;

    /**
     * Project job start time
     * NOTE: this time is UTC time
     */
    @Column(name = "start_time", nullable = true)
    private LocalDateTime startTime;

    /**
     * Receiver config
     */
    @Column(name = "initiator_config", nullable = true)
    private String initiatorConfig;

    /**
     * Sender config
     */
    @Column(name = "partner_config", nullable = true)
    private String partnerConfig;

    /**
     * Whether the graph job status is finished
     *
     * @return whether finished
     */
    public boolean isFinished() {
        return CommonJobStatusEnum.isFinalStatus(this.status.name());
    }

    /**
     * Stop the graph job and associated tasks
     */
    public void stop(String errMsg) {
        // if job status is not PAUSED then set FAILED
        this.setStatus(CommonJobStatusEnum.CANCELED);
        this.setErrMsg(errMsg);
    }

    /**
     * Pause the graph job and associated tasks
     */
    public void pause() {
        this.setStatus(CommonJobStatusEnum.PAUSED);
    }

    /**
     * Project job unique primary key
     */
    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    public static class UPK implements Serializable {
        /**
         * Project id
         */
        @Column(name = "project_id", nullable = false, length = 64)
        private String projectId = "ezpsi";
        /**
         * Job id
         */
        @Column(name = "job_id", nullable = false, length = 64)
        private String jobId;
    }
}