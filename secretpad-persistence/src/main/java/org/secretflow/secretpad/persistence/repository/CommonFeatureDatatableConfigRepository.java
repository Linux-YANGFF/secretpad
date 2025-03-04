package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonFeatureDatatableConfigDO;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

@Repository
public interface CommonFeatureDatatableConfigRepository extends BaseRepository<CommonFeatureDatatableConfigDO, CommonFeatureDatatableConfigDO.UPK> {
    @Query("from CommonFeatureDatatableConfigDO p where p.upk.featureTableId = :featureTableId and p.upk.nodeId = :nodeId and p.isDeleted = false")
    Optional<CommonFeatureDatatableConfigDO> findByFeatureTableIdAndNodeId(
        @Param("featureTableId") String featureTableId,
        @Param("nodeId") String nodeId);
}