package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.FiJobConfigDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 联合预测任务配置仓库接口
 *
 * @author yangfangfan
 * @date 2025/04/14
 */
@Repository
public interface FiJobConfigRepository extends BaseRepository<FiJobConfigDO, FiJobConfigDO.UPK> {
    
    /**
     * 根据任务ID查找联合预测任务配置
     * @param jobId 任务ID
     * @return 联合预测任务配置
     */
    @Query("from FiJobConfigDO p where p.upk.jobId = :jobId")
    Optional<FiJobConfigDO> findByJobId(@Param("jobId") String jobId);
    
    /**
     * 根据任务ID列表批量查询联合预测任务配置
     * @param jobIds 任务ID列表
     * @return 联合预测任务配置列表
     */
    @Query("from FiJobConfigDO p where p.upk.jobId in :jobIds")
    List<FiJobConfigDO> findByJobIdIn(@Param("jobIds") List<String> jobIds);
    
} 