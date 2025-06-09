package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.converter.SqliteLocalDateTimeConverter;
import org.springframework.context.ApplicationEvent;

import java.io.Serializable;
import java.io.Serial;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * PSI项目任务实体类
 *
 * @author yangfangfan
 * @date 2025/03/12
 */
@Entity
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "psi_project_job")
@ToString
public class PsiProjectJobDO extends BaseAggregationRoot<PsiProjectJobDO> {
    
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    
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
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;
    
    @Column(name = "finished_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime finishedTime;

    public boolean isFinished() {
        return CommonJobStatusEnum.SUCCEED.name().equals(this.status) || 
               CommonJobStatusEnum.FAILED.name().equals(this.status) || 
               CommonJobStatusEnum.STOPPED.name().equals(this.status);
    }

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

    /**
     * PSI任务状态变更事件
     */
    public static class StatusChangeEvent extends ApplicationEvent implements JobStatusChangeEvent {
        private final String fromStatus;
        private final String toStatus;
        private final String errMsg;
        
        public StatusChangeEvent(PsiProjectJobDO source, String fromStatus, String toStatus, String errMsg) {
            super(source);
            this.fromStatus = fromStatus;
            this.toStatus = toStatus;
            this.errMsg = errMsg;
        }
        
        @Override
        public PsiProjectJobDO getSource() {
            return (PsiProjectJobDO) super.getSource();
        }
        
        @Override
        public String getJobId() {
            return getSource().getUpk().getJobId();
        }
        
        @Override
        public String getProjectId() {
            return getSource().getUpk().getProjectId();
        }
        
        @Override
        public String getJobName() {
            return getSource().getName();
        }
        
        @Override
        public String getJobType() {
            return "PSI";
        }
        
        @Override
        public String getFromStatus() {
            return fromStatus;
        }
        
        @Override
        public String getToStatus() {
            return toStatus;
        }
        
        @Override
        public String getErrMsg() {
            return errMsg;
        }
    }
}