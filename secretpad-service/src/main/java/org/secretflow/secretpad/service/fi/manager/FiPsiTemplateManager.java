package org.secretflow.secretpad.service.fi.manager;

import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiPsiTemplateDO;
import org.secretflow.secretpad.persistence.repository.FiPsiTemplateRepository;
import org.secretflow.secretpad.service.constant.DatatableConstants;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 联合预测PSI模板管理器
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Component
public class FiPsiTemplateManager {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(FiPsiTemplateManager.class);
    
    @Autowired
    private FiPsiTemplateRepository fiPsiTemplateRepository;
    
    /**
     * 获取默认的PSI模板
     *
     * @return 默认模板
     */
    public FiPsiTemplateDO getDefaultTemplate() {
        return fiPsiTemplateRepository.findDefault()
                .orElseThrow(() -> SecretpadException.of(SystemErrorCode.UNKNOWN_ERROR, "找不到默认的PSI模板配置"));
    }
    
    /**
     * 根据模板ID获取模板
     *
     * @param templateId 模板ID
     * @return 模板
     */
    public FiPsiTemplateDO getTemplateById(Long templateId) {
        return fiPsiTemplateRepository.findById(templateId)
                .orElseThrow(() -> SecretpadException.of(SystemErrorCode.UNKNOWN_ERROR, "找不到指定的PSI模板配置"));
    }
    
    /**
     * 获取所有可用的模板
     *
     * @return 模板列表
     */
    public List<FiPsiTemplateDO> getAllTemplates() {
        return fiPsiTemplateRepository.findAllActive();
    }
    
    /**
     * 根据名称获取模板
     *
     * @param name 模板名称
     * @return 模板
     */
    public FiPsiTemplateDO getTemplateByName(String name) {
        return fiPsiTemplateRepository.findByName(name)
                .orElseThrow(() -> SecretpadException.of(SystemErrorCode.UNKNOWN_ERROR, "找不到指定名称的PSI模板配置"));
    }
    
    /**
     * 获取默认的联合预测PSI引擎类型
     * 
     * @return 引擎类型
     */
    public String getDefaultEngineType() {
        return DatatableConstants.FI_PSI_ENGINE_TYPE;
    }
} 