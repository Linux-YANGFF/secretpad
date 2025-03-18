package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.CommonProjectJobTaskLogDO;

import java.util.List;

/**
 * 项目任务日志服务接口
 * 提供任务相关日志记录功能
 */
public interface ProjectJobLogService {
    
    /**
     * 任务阶段常量定义
     */
    interface TaskPhase {
        /** 任务创建阶段 */
        String CREATION = "CREATION";
        /** 任务审批阶段 */
        String APPROVAL = "APPROVAL";
        /** 任务执行阶段 */
        String EXECUTION = "EXECUTION";
    }
    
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
    void addJobLog(String jobId, String projectId, String logMessage, 
                  String logLevel, String taskPhase, String partyId);
    
    /**
     * 添加普通信息日志
     * 
     * @param jobId 任务ID
     * @param projectId 项目ID
     * @param logMessage 日志消息
     */
    void addJobLog(String jobId, String projectId, String logMessage);
    
    /**
     * 添加带任务阶段的普通信息日志
     * 
     * @param jobId 任务ID
     * @param projectId 项目ID
     * @param logMessage 日志消息
     * @param taskPhase 任务阶段
     */
    void addJobLog(String jobId, String projectId, String logMessage, String taskPhase);
    
    /**
     * 添加警告日志
     * 
     * @param jobId 任务ID
     * @param projectId 项目ID
     * @param logMessage 日志消息
     */
    void addJobWarningLog(String jobId, String projectId, String logMessage);
    
    /**
     * 添加错误日志
     * 
     * @param jobId 任务ID
     * @param projectId 项目ID
     * @param logMessage 日志消息
     */
    void addJobErrorLog(String jobId, String projectId, String logMessage);
    
    /**
     * 添加多方参与的任务日志
     * 
     * @param jobId 任务ID
     * @param projectId 项目ID
     * @param logMessage 日志消息
     * @param partyId 参与方ID
     */
    void addJobLogWithParty(String jobId, String projectId, String logMessage, String partyId);
    
    /**
     * 获取任务的所有日志
     * 
     * @param jobId 任务ID
     * @return 任务日志列表
     */
    List<CommonProjectJobTaskLogDO> getJobLogs(String jobId);
    
    /**
     * 获取任务的特定级别日志
     * 
     * @param jobId 任务ID
     * @param logLevel 日志级别
     * @return 任务日志列表
     */
    List<CommonProjectJobTaskLogDO> getJobLogsByLevel(String jobId, String logLevel);
} 