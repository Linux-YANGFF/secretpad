package org.secretflow.secretpad.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;

/**
 * 项目任务日志实体类
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Data
@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "common_project_job_task_log")
public class CommonProjectJobTaskLogDO{
    
    /**
     * 主键ID（自增）
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id") 
    private Long logId;
    
    /**
     * 项目ID
     */
    @Column(name = "project_id", nullable = false)
    private String projectId;
    
    /**
     * 任务ID
     */
    @Column(name = "job_id", nullable = false)
    private String jobId;
    
    /**
     * 日志级别: INFO, WARN, ERROR
     */
    @Column(name = "log_level")
    private String logLevel;
    
    /**
     * 日志时间
     */
    @Column(name = "log_time")
    private LocalDateTime logTime;
    
    /**
     * 日志内容
     */
    @Column(name = "log_message", columnDefinition = "TEXT")
    private String logMessage;
    
    /**
     * 删除节点JSON数组
     */
    @Column(name = "deleted_by_nodes")
    private String deletedByNodes = "[]";
    
    /**
     * 是否删除标记
     */
    @Column(name = "is_deleted")
    private Boolean isDeleted = false;
    
    /**
     * 创建时间
     */
    @Column(name = "gmt_create", updatable = false)
    @CreatedDate
    private LocalDateTime gmtCreate;
    
    /**
     * 修改时间
     */
    @Column(name = "gmt_modified")
    @LastModifiedDate
    private LocalDateTime gmtModified;
} 