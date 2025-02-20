package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.PsiDatatableDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

@Repository
public interface PsiDatatableRepository extends BaseRepository<PsiDatatableDO, PsiDatatableDO.UPK> {
    
    @Query("from PsiDatatableDO p where p.upk.datatableId = :datatableId and p.upk.nodeId = :nodeId and p.isDeleted = false")
    Optional<PsiDatatableDO> findByDatatableIdAndNodeId(
            @Param("datatableId") String datatableId, 
            @Param("nodeId") String nodeId);
} 