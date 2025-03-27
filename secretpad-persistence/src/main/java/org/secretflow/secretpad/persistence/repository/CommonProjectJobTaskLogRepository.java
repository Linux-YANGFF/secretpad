package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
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
     * 更新日志删除状态
     */
    @Query("update CommonProjectJobTaskLogDO d set d.deletedByNodes = :deletedByNodes, d.gmtModified = :now " +
           "where d.jobId = :jobId")
    void updateDeletedByNodesByJobId(
        @Param("jobId") String jobId, 
        @Param("deletedByNodes") String deletedByNodes, 
        @Param("now") LocalDateTime now
    );
} 