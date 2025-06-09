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
import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * 联合预测(FI)项目任务实体类
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Entity
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "fi_project_job")
@ToString
public class FiProjectJobDO extends BaseAggregationRoot<FiProjectJobDO> {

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
               CommonJobStatusEnum.STOPPED.name().equals(this.status) ||
               CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(this.status);
    }
    
    /**
     * 获取任务ID
     */
    public String getJobId() {
        return upk != null ? upk.getJobId() : null;
    }
    
    /**
     * 获取项目ID
     */
    public String getProjectId() {
        return upk != null ? upk.getProjectId() : null;
    }
    
    /**
     * 获取任务描述
     */
    public String getDesc() {
        return description;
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
     * 联合预测任务状态变更事件
     */
    public static class StatusChangeEvent extends ApplicationEvent implements JobStatusChangeEvent {
        private final String fromStatus;
        private final String toStatus;
        private final String errMsg;
        
        public StatusChangeEvent(FiProjectJobDO source, String fromStatus, String toStatus, String errMsg) {
            super(source);
            this.fromStatus = fromStatus;
            this.toStatus = toStatus;
            this.errMsg = errMsg;
        }
        
        @Override
        public FiProjectJobDO getSource() {
            return (FiProjectJobDO) super.getSource();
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
            return "FI";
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