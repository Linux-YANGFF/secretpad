package org.secretflow.secretpad.persistence.model;

import lombok.Getter;

/**
 * 通用任务操作枚举
 * 适用于PSI、匿踪查询、联合预测等多种任务类型
 */
@Getter
public enum CommonJobOperationEnum {
    
    /**
     * 同意任务
     */
    APPROVE("approve", "同意"),
    
    /**
     * 拒绝任务
     */
    REJECT("reject", "拒绝"),
    
    /**
     * 暂停任务
     */
    PAUSE("pause", "暂停"),
    
    /**
     * 继续任务
     */
    RESUME("resume", "继续"),
    
    /**
     * 取消任务
     */
    CANCEL("cancel", "取消"),
    
    /**
     * 删除任务
     */
    DELETE("delete", "删除"),
    
    /**
     * 查看日志
     */
    VIEW_LOGS("viewLogs", "查看日志"),
    
    /**
     * 下载结果
     */
    DOWNLOAD_RESULT("downloadResult", "下载结果");
    
    private final String code;
    private final String displayName;
    
    CommonJobOperationEnum(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }
} 