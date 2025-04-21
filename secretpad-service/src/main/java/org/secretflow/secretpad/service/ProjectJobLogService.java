package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;

import java.util.List;

/**
 * 项目任务日志服务接口
 * 提供任务相关日志记录功能
 */
public interface ProjectJobLogService {
    
    /**
     * 日志级别常量定义
     */
    interface LogLevel {
        /** 调试级别 */
        String DEBUG = "DEBUG";
        /** 信息级别 */ 
        String INFO = "INFO";
        /** 警告级别 */
        String WARN = "WARN";
        /** 错误级别 */
        String ERROR = "ERROR";
    }
    
    /**
     * 添加任务日志（完整参数版本）
     * 
     * @param jobId 任务ID
     * @param projectId 项目ID
     * @param logMessage 日志消息
     * @param logLevel 日志级别（DEBUG, INFO, WARN, ERROR）
     * @param taskPhase 任务阶段（CREATION, APPROVAL, EXECUTION）
     * @param partyId 参与方ID（可选）
     */
    void addJobLog(String logLevel, String jobId, String projectId, String logMessage);
    
    /**
     * 获取任务的所有日志
     * 
     * @param jobId 任务ID
     * @return 任务日志列表
     */
    List<CommonProjectJobTaskLogDO> getJobLogs(String jobId);
    
    /**
     * 删除任务的所有日志（逻辑删除）
     * 
     * @param jobId 任务ID
     * @return 删除的日志数量
     */
    void deleteJobLogs(String jobId);
} 