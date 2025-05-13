package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.persistence.converter.SqliteLocalDateTimeConverter;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * 项目任务日志实体类
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Entity
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "common_project_job_task_log")
@ToString
public class CommonProjectJobTaskLogDO extends BaseAggregationRoot<CommonProjectJobTaskLogDO> {
    
    /**
     * 主键ID
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long logId;

    @Column(name = "project_id", nullable = false)
    private String projectId;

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
    @Convert(converter = SqliteLocalDateTimeConverter.class)
    private LocalDateTime logTime;
    
    /**
     * 日志内容
     */
    @Column(name = "log_message", columnDefinition = "TEXT")
    private String logMessage;
    
    
    @Override
    public String getProjectId() {
        return this.projectId;
    }
    
    @Override
    public String getNodeId() {
        // 日志不需要特定节点，返回null表示所有节点都需要同步
        return null;
    }   


} 