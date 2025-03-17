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
    
    @Query("from PsiProjectJobDO p where p.upk.jobId = :jobId")
    Optional<PsiProjectJobDO> findByJobId(String jobId);
    
    @Query("from PsiProjectJobDO p where p.upk.projectId = :projectId")
    List<PsiProjectJobDO> findByProjectId(String projectId);
    
    @Query("update PsiProjectJobDO set status = :status, gmtModified = :now where upk.jobId = :jobId")
    void updateStatus(@Param("jobId") String jobId, @Param("status") String status, @Param("now") Date now);
    
    @Query("update PsiProjectJobDO set status = :status, errMsg = :errMsg, " +
           "finishedTime = :finishedTime, gmtModified = :now where upk.jobId = :jobId")
    void updateStatusWithError(@Param("jobId") String jobId, @Param("status") String status, 
                              @Param("errMsg") String errMsg, @Param("finishedTime") Date finishedTime,
                              @Param("now") Date now);
} 