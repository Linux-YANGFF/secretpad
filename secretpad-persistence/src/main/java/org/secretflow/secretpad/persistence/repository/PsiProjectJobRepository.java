package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface PsiProjectJobRepository extends BaseRepository<PsiProjectJobDO, PsiProjectJobDO.UPK> {
    
    /**
     * 根据任务ID查询任务（保留原方法向后兼容性）
     * 注意：此方法不考虑节点特定的删除状态
     */
    @Query("from PsiProjectJobDO p where p.upk.jobId = :jobId")
    Optional<PsiProjectJobDO> findByJobId(String jobId);
    
    /**
     * 查询所有未被删除的PSI任务
     * @return 未被删除的PSI任务列表
     */
    @Query("from PsiProjectJobDO p where p.isDeleted = false")
    List<PsiProjectJobDO> findAllByIsDeletedFalse();


    /**
     * 根据任务名称查询任务
     * @param name 任务名称
     * @return 任务实体
     */
    @Query("from PsiProjectJobDO p where p.name = :name")
    PsiProjectJobDO findByName(@Param("name") String name);
    
    /**
     * 根据项目ID查询任务列表（保留原方法向后兼容性）
     * 注意：此方法不考虑节点特定的删除状态
     */
    @Query("from PsiProjectJobDO p where p.upk.projectId = :projectId")
    List<PsiProjectJobDO> findByProjectId(String projectId);
    
    @Query("update PsiProjectJobDO set status = :status, gmtModified = :now where upk.jobId = :jobId")
    void updateStatus(@Param("jobId") String jobId, @Param("status") String status, @Param("now") Date now);

    /**
     * 检查指定项目中是否存在同名任务
     * 
     * @param projectId 项目ID
     * @param name 任务名称
     * @return 是否存在
     */
    @Query("select count(p) > 0 from PsiProjectJobDO p where p.upk.projectId = :projectId and p.name = :name")
    boolean existsByUpk_ProjectIdAndName(@Param("projectId") String projectId, @Param("name") String name);
    
    /**
     * 统计指定项目的PSI任务数量
     * 
     * @param projectId 项目ID
     * @return 任务数量
     */
    @Query("select count(*) from PsiProjectJobDO p where p.upk.projectId = :projectId")
    Integer countByProjectId(@Param("projectId") String projectId);
    
    /**
     * 统计指定时间范围内按日期分组的PSI任务数量
     * start_time字段存储的是毫秒时间戳，需要转换为日期进行统计
     * 使用原生SQL查询以支持SQLite的timestamp转换函数
     * 
     * @param startTimeMillis 开始时间戳（毫秒）
     * @param endTimeMillis 结束时间戳（毫秒）
     * @return 返回格式：[日期, 任务数量] 的数组列表
     */
    @Query(value = "select date(start_time/1000, 'unixepoch') as taskDate, COUNT(DISTINCT job_id) as taskCount " +
           "from psi_project_job p " +
           "where start_time >= :startTimeMillis and start_time <= :endTimeMillis " +
           "and is_deleted = 0 " +
           "group by date(start_time/1000, 'unixepoch') " +
           "order by taskDate", nativeQuery = true)
    List<Object[]> countTasksByDateRange(@Param("startTimeMillis") long startTimeMillis, 
                                        @Param("endTimeMillis") long endTimeMillis);
}