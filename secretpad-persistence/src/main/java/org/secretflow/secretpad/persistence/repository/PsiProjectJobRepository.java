package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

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
     * 根据项目ID查询任务列表（保留原方法向后兼容性）
     * 注意：此方法不考虑节点特定的删除状态
     */
    @Query("from PsiProjectJobDO p where p.upk.projectId = :projectId")
    List<PsiProjectJobDO> findByProjectId(String projectId);
    
    @Query("update PsiProjectJobDO set status = :status, gmtModified = :now where upk.jobId = :jobId")
    void updateStatus(@Param("jobId") String jobId, @Param("status") String status, @Param("now") Date now);
    
    /**
     * 更新任务删除状态
     * @param jobId 任务ID
     * @param deletedByNodes 删除节点JSON数组
     * @param now 更新时间
     */
    @Query("update PsiProjectJobDO set deletedByNodes = :deletedByNodes, gmtModified = :now where upk.jobId = :jobId")
    void updateDeletedByNodes(@Param("jobId") String jobId, @Param("deletedByNodes") String deletedByNodes, @Param("now") Date now);

    /**
     * 检查指定项目中是否存在同名任务
     * 
     * @param projectId 项目ID
     * @param name 任务名称
     * @return 是否存在
     */
    @Query("select count(p) > 0 from PsiProjectJobDO p where p.upk.projectId = :projectId and p.name = :name")
    boolean existsByUpk_ProjectIdAndName(@Param("projectId") String projectId, @Param("name") String name);
} 