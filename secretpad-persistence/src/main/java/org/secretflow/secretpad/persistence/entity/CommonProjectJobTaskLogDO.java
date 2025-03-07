package org.secretflow.secretpad.persistence.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "common_project_job_task_log")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommonProjectJobTaskLogDO {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(name = "project_id")
    private String projectId;
    
    @Column(name = "job_id")
    private String jobId;
    
    @Column(columnDefinition = "TEXT")
    private String log;
    
    @Column(name = "gmt_create")
    private LocalDateTime gmtCreate;
} 