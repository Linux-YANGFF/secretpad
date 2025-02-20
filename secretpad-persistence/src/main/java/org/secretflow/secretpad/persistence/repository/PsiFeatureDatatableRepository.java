package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.PsiFeatureDatatableDO;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

@Repository
public interface PsiFeatureDatatableRepository extends BaseRepository<PsiFeatureDatatableDO, PsiFeatureDatatableDO.UPK> {
    
    @Query("from PsiFeatureDatatableDO p where p.upk.featureTableId = :featureTableId and p.upk.nodeId = :nodeId and p.isDeleted = false")
    Optional<PsiFeatureDatatableDO> findByFeatureTableIdAndNodeId(
        @Param("featureTableId") String featureTableId, 
        @Param("nodeId") String nodeId);
}
