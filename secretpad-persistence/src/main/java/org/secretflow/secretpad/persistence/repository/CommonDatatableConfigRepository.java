package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

/**
 * CommonDatatableConfig repository
 */
@Repository
public interface CommonDatatableConfigRepository extends BaseRepository<CommonDatatableConfigDO, CommonDatatableConfigDO.UPK> {
    
    @Query("from CommonDatatableConfigDO c where c.upk.datatableId = :datatableId and c.isDeleted = false")
    Optional<CommonDatatableConfigDO> findByDatatableId(@Param("datatableId") String datatableId);

    /**
     * Find by node id and datatable id
     */
    @Query("from CommonDatatableConfigDO c where c.upk.nodeId = :nodeId and c.upk.datatableId = :datatableId")
    Optional<CommonDatatableConfigDO> findByNodeIdAndDatatableId(@Param("nodeId") String nodeId, @Param("datatableId") String datatableId);
}
