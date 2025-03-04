package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

@Repository
public interface CommonDatatableConfigRepository extends BaseRepository<CommonDatatableConfigDO, CommonDatatableConfigDO.UPK> {
    
    @Query("from CommonDatatableConfigDO p where p.upk.datatableId = :datatableId and p.isDeleted = false")
    Optional<CommonDatatableConfigDO> findByDatatableId(
        @Param("datatableId") String datatableId);
}
