package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.time.LocalDateTime;

@Repository
public interface CommonProjectJobTaskLogRepository extends BaseRepository<CommonProjectJobTaskLogDO, Long> {
    
    /**
     * 根据任务ID查询日志，按创建时间升序排序
     */
    @Query("from CommonProjectJobTaskLogDO d where d.projectId=:projectId and d.jobId=:jobId order by d.gmtCreate asc")
    List<CommonProjectJobTaskLogDO> findByProjectIdAndJobIdOrderByGmtCreateAsc(
        @Param("projectId") String projectId, 
        @Param("jobId") String jobId
    );
    
    /**
     * 根据任务ID查询日志，按创建时间升序排序
     */
    @Query("from CommonProjectJobTaskLogDO d where d.jobId=:jobId order by d.gmtCreate asc")
    List<CommonProjectJobTaskLogDO> findByJobIdOrderByGmtCreateAsc(
        @Param("jobId") String jobId
    );
    
    /**
     * 将指定任务ID的所有日志标记为已删除
     * @param jobId 任务ID
     * @param gmtModified 修改时间
     * @return 受影响的记录数
     */
    @Modifying
    @Transactional
    @Query("update CommonProjectJobTaskLogDO d set d.isDeleted = true, d.gmtModified = :gmtModified where d.jobId = :jobId")
    int updateIsDeletedByJobId(
        @Param("jobId") String jobId,
        @Param("gmtModified") LocalDateTime gmtModified
    );
    
    /**
     * 根据任务ID删除日志
     * @param jobId 任务ID
     */
    @Modifying
    @Transactional
    @Query("delete from CommonProjectJobTaskLogDO d where d.jobId = :jobId")
    void deleteByJobId(
        @Param("jobId") String jobId
    );
} 