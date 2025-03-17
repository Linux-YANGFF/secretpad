package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.PsiJobConfigDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * PSI 任务配置仓库接口
 *
 * @author yangfangfan
 * @date 2025/03/10
 */
@Repository
public interface PsiJobConfigRepository extends BaseRepository<PsiJobConfigDO, PsiJobConfigDO.UPK> {
    
    /**
     * 根据任务ID查找PSI任务配置
     *
     * @param jobId 任务ID
     * @return PSI任务配置
     */
    @Query("from PsiJobConfigDO p where p.upk.jobId = :jobId and p.isDeleted = false")
    Optional<PsiJobConfigDO> findByJobId(@Param("jobId") String jobId);
    
    /**
     * 根据任务ID列表批量查询PSI任务配置
     *
     * @param jobIds 任务ID列表
     * @return PSI任务配置列表
     */
    @Query("from PsiJobConfigDO p where p.upk.jobId in :jobIds and p.isDeleted = false")
    List<PsiJobConfigDO> findByJobIdIn(@Param("jobIds") List<String> jobIds);
    
    /**
     * 根据任务ID删除PSI任务配置（逻辑删除）
     *
     * @param jobId 任务ID
     */
    @Query("UPDATE PsiJobConfigDO p SET p.isDeleted = true WHERE p.upk.jobId = :jobId")
    void softDeleteByJobId(@Param("jobId") String jobId);
}