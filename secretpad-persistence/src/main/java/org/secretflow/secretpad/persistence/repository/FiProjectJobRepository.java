package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Optional;

/**
 * 联合预测任务仓库接口
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Repository
public interface FiProjectJobRepository extends BaseRepository<FiProjectJobDO, FiProjectJobDO.UPK> {
    
    /**
     * 根据任务ID查询任务
     * @param jobId 任务ID
     * @return 任务信息
     */
    @Query("from FiProjectJobDO p where p.upk.jobId = :jobId")
    Optional<FiProjectJobDO> findByJobId(@Param("jobId") String jobId);
    
    /**
     * 根据项目ID查询任务列表
     * @param projectId 项目ID
     * @return 任务列表
     */
    @Query("from FiProjectJobDO p where p.upk.projectId = :projectId")
    List<FiProjectJobDO> findByProjectId(@Param("projectId") String projectId);
    
    /**
     * 根据项目ID和任务名称查询任务
     * @param projectId 项目ID
     * @param name 任务名称
     * @return 任务信息
     */
    @Query("from FiProjectJobDO p where p.upk.projectId = :projectId and p.name = :name")
    Optional<FiProjectJobDO> findByProjectIdAndName(@Param("projectId") String projectId, @Param("name") String name);
    
    /**
     * 根据任务ID删除任务
     * @param jobId 任务ID
     */
    @Query("delete from FiProjectJobDO p where p.upk.jobId = :jobId")
    void deleteByJobId(@Param("jobId") String jobId);
    
    /**
     * 查询所有未被删除的联合预测任务
     * @return 未被删除的联合预测任务列表
     */
    @Query("from FiProjectJobDO p where p.isDeleted = false")
    List<FiProjectJobDO> findAllByIsDeletedFalse();
    
    /**
     * 更新任务状态
     * @param jobId 任务ID
     * @param status 新状态
     * @param now 修改时间
     */
    @Query("update FiProjectJobDO set status = :status, gmtModified = :now where upk.jobId = :jobId")
    void updateStatus(@Param("jobId") String jobId, @Param("status") String status, @Param("now") Date now);

    /**
     * 检查指定项目中是否存在同名任务
     * 
     * @param projectId 项目ID
     * @param name 任务名称
     * @return 是否存在
     */
    @Query("select count(p) > 0 from FiProjectJobDO p where p.upk.projectId = :projectId and p.name = :name")
    boolean existsByUpk_ProjectIdAndName(@Param("projectId") String projectId, @Param("name") String name);
    
    /**
     * 统计指定项目的联合预测任务数量
     * 
     * @param projectId 项目ID
     * @return 任务数量
     */
    @Query("select count(*) from FiProjectJobDO p where p.upk.projectId = :projectId")
    Integer countByProjectId(@Param("projectId") String projectId);
    
    /**
     * 统计指定时间范围内按日期分组的联合预测任务数量
     * start_time字段存储的是毫秒时间戳，需要转换为日期进行统计
     * 使用原生SQL查询以支持SQLite的timestamp转换函数
     * 
     * @param startTimeMillis 开始时间戳（毫秒）
     * @param endTimeMillis 结束时间戳（毫秒）
     * @return 返回格式：[日期, 任务数量] 的数组列表
     */
    @Query(value = "select date(start_time/1000, 'unixepoch') as taskDate, COUNT(DISTINCT job_id) as taskCount " +
           "from fi_project_job p " +
           "where start_time >= :startTimeMillis and start_time <= :endTimeMillis " +
           "and is_deleted = 0 " +
           "group by date(start_time/1000, 'unixepoch') " +
           "order by taskDate", nativeQuery = true)
    List<Object[]> countTasksByDateRange(@Param("startTimeMillis") long startTimeMillis, 
                                        @Param("endTimeMillis") long endTimeMillis);
}