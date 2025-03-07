package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.PsiProjectJobDO;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface PsiProjectJobRepository extends BaseRepository<PsiProjectJobDO, Long> {
    
    Optional<PsiProjectJobDO> findByJobId(String jobId);
    
    List<PsiProjectJobDO> findByProjectId(String projectId);
    
    @Modifying
    @Query("update PsiProjectJobDO set status = :status, gmtModified = :now where jobId = :jobId")
    void updateStatus(@Param("jobId") String jobId, @Param("status") String status, @Param("now") Date now);
    
    @Modifying
    @Query("update PsiProjectJobDO set status = :status, errMsg = :errMsg, " +
           "finishedTime = :finishedTime, gmtModified = :now where jobId = :jobId")
    void updateStatusWithError(@Param("jobId") String jobId, @Param("status") String status, 
                              @Param("errMsg") String errMsg, @Param("finishedTime") Date finishedTime,
                              @Param("now") Date now);
} 