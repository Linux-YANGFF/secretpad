package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Repository
public interface CommonProjectJobTaskLogRepository extends BaseRepository<CommonProjectJobTaskLogDO, Long> {
    
    /**
     * 根据任务ID查询日志
     */
    @Query(value = "SELECT d.* FROM common_project_job_task_log d WHERE d.job_id = :jobId", nativeQuery = true)
    List<CommonProjectJobTaskLogDO> findByJobIdNative(@Param("jobId") String jobId);
    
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