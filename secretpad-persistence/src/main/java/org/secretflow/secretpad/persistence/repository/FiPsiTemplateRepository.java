package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.FiPsiTemplateDO;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 联合预测PSI参数模板仓库接口
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Repository
public interface FiPsiTemplateRepository extends BaseRepository<FiPsiTemplateDO, Long> {
    
    /**
     * 查找默认模板
     * @return 默认模板
     */
    @Query("from FiPsiTemplateDO t where t.isDefault = true and t.isDeleted = false")
    Optional<FiPsiTemplateDO> findDefault();
    
    /**
     * 根据名称查找模板
     * @param name 模板名称
     * @return 模板信息
     */
    @Query("from FiPsiTemplateDO t where t.name = :name and t.isDeleted = false")
    Optional<FiPsiTemplateDO> findByName(@Param("name") String name);
    
    /**
     * 查找所有未删除的模板
     * @return 模板列表
     */
    @Query("from FiPsiTemplateDO t where t.isDeleted = false order by t.isDefault desc, t.gmtCreate asc")
    List<FiPsiTemplateDO> findAllActive();
    
} 