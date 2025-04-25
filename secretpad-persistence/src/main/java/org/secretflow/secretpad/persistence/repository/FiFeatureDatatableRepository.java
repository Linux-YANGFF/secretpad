package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.FiFeatureDatatableDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * FI特征数据表Repository
 */
@Repository
public interface FiFeatureDatatableRepository extends BaseRepository<FiFeatureDatatableDO, FiFeatureDatatableDO.UPK> {
    
    /**
     * 根据节点ID和授权节点ID查询FI特征数据表
     *
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被授权节点ID
     * @return FI特征数据表列表
     */
    @Query("select p from FiFeatureDatatableDO p where p.upk.nodeId = :nodeId and p.upk.grantNodeId = :grantNodeId and p.isDeleted = false")
    List<FiFeatureDatatableDO> findByNodeIdAndGrantNodeId(
        @Param("nodeId") String nodeId,
        @Param("grantNodeId") String grantNodeId
    );
    
    /**
     * 查询特定特征数据表对特定节点的授权
     *
     * @param featureTableId 特征数据表ID
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被授权节点ID
     * @return 可选的FI特征数据表DO
     */
    @Query("select p from FiFeatureDatatableDO p where p.upk.featureTableId = :featureTableId and p.upk.nodeId = :nodeId and p.upk.grantNodeId = :grantNodeId and p.isDeleted = false")
    Optional<FiFeatureDatatableDO> findByFeatureTableIdAndNodeIdAndGrantNodeId(
        @Param("featureTableId") String featureTableId, 
        @Param("nodeId") String nodeId,
        @Param("grantNodeId") String grantNodeId
    );

    @Query("from FiFeatureDatatableDO p where p.upk.featureTableId = :featureTableId and p.upk.nodeId = :nodeId and p.upk.grantNodeId != :grantNodeId and p.isDeleted = false")
    List<FiFeatureDatatableDO> findOtherFeatureAuths(
        @Param("featureTableId") String featureTableId, 
        @Param("nodeId") String nodeId,
        @Param("grantNodeId") String grantNodeId);

    @Query("from FiFeatureDatatableDO p where p.upk.featureTableId = :featureTableId and p.upk.nodeId = :nodeId and p.isDeleted = false")
    List<FiFeatureDatatableDO> findByFeatureTableIdAndNodeId(
        @Param("featureTableId") String featureTableId, 
        @Param("nodeId") String nodeId);
    
    /**
     * 判断是否存在除指定授权节点外的其他授权
     *
     * @param featureTableId 特征数据表ID
     * @param nodeId 数据所属节点ID
     * @param grantNodeId 被排除的授权节点ID
     * @return 存在返回true，否则返回false
     */
    @Query("SELECT CASE WHEN COUNT(f) > 0 THEN true ELSE false END FROM FiFeatureDatatableDO f " +
           "WHERE f.upk.featureTableId = :featureTableId AND f.upk.nodeId = :nodeId AND f.upk.grantNodeId != :grantNodeId")
    boolean existsOtherAuthsExcept(@Param("featureTableId") String featureTableId, 
                                  @Param("nodeId") String nodeId, 
                                  @Param("grantNodeId") String grantNodeId);
}
