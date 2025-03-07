package org.secretflow.secretpad.persistence.entity;

import lombok.Data;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.Where;

import javax.persistence.*;
import java.util.Date;

/**
 * 通用任务实体基类
 */
@Data
@SuperBuilder
@MappedSuperclass
@Where(clause = "is_deleted = 0")
public abstract class AbstractProjectJobDO {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    private String projectId;
    private String jobId;
    private String name;
    private String initiatorNodeId;
    private String partnerNodeId;
    private String hostNodeId;
    private String description;
    private Date startTime;
    
    @Column(columnDefinition = "TEXT")
    private String initiatorConfig;
    
    @Column(columnDefinition = "TEXT")
    private String partnerConfig;
    
    private String status;
    private String errMsg;
    private Date finishedTime;
    private Boolean isDeleted;
    private Date gmtCreate;
    private Date gmtModified;
    
    /**
     * 获取任务类型
     * 子类需要实现此方法返回具体的任务类型
     */
    public abstract String getJobType();
    
    /**
     * 无参构造函数
     */
    public AbstractProjectJobDO() {
        this.isDeleted = false;
    }
} 