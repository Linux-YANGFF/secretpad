package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface CommonProjectJobTaskLogRepository extends BaseRepository<CommonProjectJobTaskLogDO, Long> {
    
    /**
     * 根据任务ID查询日志，按创建时间升序排序
     */
    @Query("from CommonProjectJobTaskLogDO d where d.upk.jobId=:jobId and d.isDeleted=:isDeleted order by d.gmtCreate asc")
    List<CommonProjectJobTaskLogDO> findByJobIdAndIsDeletedOrderByGmtCreateAsc(@Param("jobId") String jobId, @Param("isDeleted") Boolean isDeleted);
    
    /**
     * 根据项目ID和任务ID查询日志，按创建时间升序排序
     */
    @Query("from CommonProjectJobTaskLogDO d where d.upk.projectId=:projectId and d.upk.jobId=:jobId and d.isDeleted=:isDeleted order by d.gmtCreate asc")
    List<CommonProjectJobTaskLogDO> findByProjectIdAndJobIdAndIsDeletedOrderByGmtCreateAsc(
            @Param("projectId") String projectId, @Param("jobId") String jobId, @Param("isDeleted") Boolean isDeleted);
    
    /**
     * 按照日志级别查询特定任务的日志
     */
    @Query("from CommonProjectJobTaskLogDO d where d.upk.jobId=:jobId and d.logLevel=:logLevel and d.isDeleted=:isDeleted order by d.gmtCreate asc")
    List<CommonProjectJobTaskLogDO> findByJobIdAndLogLevelAndIsDeletedOrderByGmtCreateAsc(
            @Param("jobId") String jobId, @Param("logLevel") String logLevel, @Param("isDeleted") Boolean isDeleted);
    
    /**
     * 默认查询方法（兼容旧版本）
     */
    default List<CommonProjectJobTaskLogDO> findByJobIdOrderByGmtCreateAsc(String jobId) {
        return findByJobIdAndIsDeletedOrderByGmtCreateAsc(jobId, false);
    }
} 