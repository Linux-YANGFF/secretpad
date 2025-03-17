package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonProjectApprovalConfigDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 通用任务审批配置仓库
 */
@Repository
public interface CommonProjectApprovalConfigRepository extends BaseRepository<CommonProjectApprovalConfigDO, Integer> {
    
    /**
     * 根据投票ID查询
     */
    @Query("from CommonProjectApprovalConfigDO d where d.voteId=:voteId")
    Optional<CommonProjectApprovalConfigDO> findByVoteId(@Param("voteId") String voteId);
    
    /**
     * 根据任务ID查询
     */
    @Query("from CommonProjectApprovalConfigDO d where d.jobId=:jobId")
    Optional<CommonProjectApprovalConfigDO> findByJobId(@Param("jobId") String jobId);

    /** 
     * 根据任务ID查询列表
     */
    @Query("from CommonProjectApprovalConfigDO d where d.jobId=:jobId and d.type=:type order by d.gmtCreate desc")
    List<CommonProjectApprovalConfigDO> findByJobIdAndType(@Param("jobId") String jobId, @Param("type") String type);
    
    /**
     * 根据项目ID查询列表
     */
    @Query("from CommonProjectApprovalConfigDO d where d.projectId=:projectId order by d.gmtCreate desc")
    List<CommonProjectApprovalConfigDO> findByProjectId(@Param("projectId") String projectId);
} 