package org.secretflow.secretpad.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 联合预测PSI参数模板实体类
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Entity
@Table(name = "fi_psi_template")
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@ToString
public class FiPsiTemplateDO {
    
    /**
     * 主键ID
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    
    /**
     * 模板名称
     */
    @Column(name = "name", nullable = false)
    private String name;
    
    /**
     * PSI配置JSON
     */
    @Column(name = "config", nullable = false, columnDefinition = "TEXT")
    private String config;
    
    /**
     * 是否默认模板
     */
    @Column(name = "is_default", nullable = false)
    private Boolean isDefault;
    
    /**
     * 删除标记
     */
    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted;
    
    /**
     * 创建时间
     */
    @Column(name = "gmt_create", nullable = false, updatable = false)
    private LocalDateTime gmtCreate;
    
    /**
     * 修改时间
     */
    @Column(name = "gmt_modified", nullable = false)
    private LocalDateTime gmtModified;
    
    /**
     * 创建新的PSI模板实例
     * 
     * @param name 模板名称
     * @param config PSI配置JSON
     * @param isDefault 是否默认模板
     * @return 新的PSI模板实例
     */
    public static FiPsiTemplateDO create(String name, String config, Boolean isDefault) {
        LocalDateTime now = LocalDateTime.now();
        return FiPsiTemplateDO.builder()
                .name(name)
                .config(config)
                .isDefault(isDefault)
                .isDeleted(false)
                .gmtCreate(now)
                .gmtModified(now)
                .build();
    }
} 