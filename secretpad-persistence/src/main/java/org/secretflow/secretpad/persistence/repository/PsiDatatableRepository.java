package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.PsiDatatableDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

@Repository
public interface PsiDatatableRepository extends BaseRepository<PsiDatatableDO, PsiDatatableDO.UPK> {

    @Query("from PsiDatatableDO p where p.upk.datatableId = :datatableId and p.upk.nodeId = :nodeId and p.isDeleted = false")
    Optional<PsiDatatableDO> findByDtIdAndNodeId(
            @Param("datatableId") String datatableId, 
            @Param("nodeId") String nodeId);
    
    @Query("from PsiDatatableDO p where p.upk.datatableId = :datatableId and p.upk.nodeId = :nodeId and p.upk.grantNodeId = :grantNodeId and p.isDeleted = false")
    Optional<PsiDatatableDO> findByDtIdAndNodeIdAndGrandId(
            @Param("datatableId") String datatableId, 
            @Param("nodeId") String nodeId,
            @Param("grantNodeId") String grantNodeId);

    @Query("from PsiDatatableDO p where p.upk.datatableId = :datatableId and p.upk.nodeId = :nodeId and p.upk.grantNodeId != :grantNodeId and p.isDeleted = false")
    List<PsiDatatableDO> findOtherAuths(
            @Param("datatableId") String datatableId, 
            @Param("nodeId") String nodeId,
            @Param("grantNodeId") String grantNodeId);

    @Query("from PsiDatatableDO p where p.upk.datatableId = :datatableId and p.upk.nodeId = :nodeId and p.isDeleted = false")
    List<PsiDatatableDO> findAllByDatatableIdAndNodeId(
            @Param("datatableId") String datatableId, 
            @Param("nodeId") String nodeId);

    @Query("from PsiDatatableDO p where p.upk.nodeId = :nodeId and p.isDeleted = false")
    List<PsiDatatableDO> findByNodeId(
            @Param("nodeId") String nodeId);

    @Query("select p from PsiDatatableDO p where p.upk.datatableId in :datatableIds and p.upk.grantNodeId = :grantNodeId and p.isDeleted = false")
    List<PsiDatatableDO> findByDatatableIdsAndGrantNodeId(
        @Param("datatableIds") List<String> datatableIds,
        @Param("grantNodeId") String grantNodeId
    );

    /**
     * 根据节点ID和授权节点ID查询数据表
     * 
     * @param nodeId 节点ID
     * @param grantNodeId 授权节点ID
     * @return 数据表列表
     */
    @Query("from PsiDatatableDO p where p.upk.nodeId = :nodeId and p.upk.grantNodeId = :grantNodeId and p.isDeleted = false")
    List<PsiDatatableDO> findByNodeIdAndGrantNodeId(
            @Param("nodeId") String nodeId,
            @Param("grantNodeId") String grantNodeId
    );
            
} 