package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.FiDatatableDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * FI数据表Repository
 */
@Repository
public interface FiDatatableRepository extends BaseRepository<FiDatatableDO, FiDatatableDO.UPK> {

    /**
     * 根据节点ID和授权节点ID查询FI数据表
     *
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被授权节点ID
     * @return FI数据表列表
     */
    @Query("select p from FiDatatableDO p where p.upk.nodeId = :nodeId and p.upk.grantNodeId = :grantNodeId and p.isDeleted = false")
    List<FiDatatableDO> findByNodeIdAndGrantNodeId(
        @Param("nodeId") String nodeId,
        @Param("grantNodeId") String grantNodeId
    );
    
    /**
     * 查询特定数据表对特定节点的授权
     *
     * @param datatableId 数据表ID
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被授权节点ID
     * @return 可选的FI数据表DO
     */
    @Query("select p from FiDatatableDO p where p.upk.datatableId = :datatableId and p.upk.nodeId = :nodeId and p.upk.grantNodeId = :grantNodeId and p.isDeleted = false")
    Optional<FiDatatableDO> findByDatatableIdAndNodeIdAndGrantNodeId(
        @Param("datatableId") String datatableId,
        @Param("nodeId") String nodeId,
        @Param("grantNodeId") String grantNodeId
    );

    /**       
     * 根据数据表ID列表和授权节点ID查询FI数据表
     *
     * @param datatableIds 数据表ID列表
     * @param grantNodeId 授权节点ID
     * @return FI数据表列表
     */
    @Query("select p from FiDatatableDO p where p.upk.datatableId in :datatableIds and p.upk.grantNodeId = :grantNodeId and p.isDeleted = false")
    List<FiDatatableDO> findByDatatableIdsAndGrantNodeId(
        @Param("datatableIds") List<String> datatableIds,
        @Param("grantNodeId") String grantNodeId
    );

    @Query("from FiDatatableDO p where p.upk.datatableId = :datatableId and p.upk.nodeId = :nodeId and p.upk.grantNodeId != :grantNodeId and p.isDeleted = false")
    List<FiDatatableDO> findOtherAuths(
            @Param("datatableId") String datatableId, 
            @Param("nodeId") String nodeId,
            @Param("grantNodeId") String grantNodeId);

    @Query("from FiDatatableDO p where p.upk.datatableId = :datatableId and p.upk.nodeId = :nodeId and p.isDeleted = false")
    List<FiDatatableDO> findAllByDatatableIdAndNodeId(
            @Param("datatableId") String datatableId, 
            @Param("nodeId") String nodeId);
    
    /**
     * 判断是否存在除指定授权节点外的其他授权
     *
     * @param datatableId 数据表ID
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被排除的授权节点ID
     * @return 存在返回true，否则返回false
     */
    @Query("SELECT CASE WHEN COUNT(f) > 0 THEN true ELSE false END FROM FiDatatableDO f " +
           "WHERE f.upk.datatableId = :datatableId AND f.upk.nodeId = :nodeId AND f.upk.grantNodeId != :grantNodeId")
    boolean existsOtherAuthsExcept(@Param("datatableId") String datatableId, 
                                  @Param("nodeId") String nodeId, 
                                  @Param("grantNodeId") String grantNodeId);
                                  
    /**
     * 根据节点ID查询其授权给其他节点的所有FI数据表
     *
     * @param nodeId 数据所属节点ID
     * @return FI数据表列表
     */
    @Query("from FiDatatableDO p where p.upk.nodeId = :nodeId and p.isDeleted = false")
    List<FiDatatableDO> findByNodeId(
            @Param("nodeId") String nodeId);
}
