package org.secretflow.secretpad.service.log;

import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 联合预测任务日志处理策略
 */
@Slf4j
@Component
public class FiJobLogStrategy implements JobLogStrategy {
    
    @Autowired
    private ProjectJobLogService projectJobLogService;
    
    @Override
    public String getSupportedJobType() {
        return "FI";
    }
    
    @Override
    public void processStatusChange(JobStatusChangeEvent event) {
        String jobId = event.getJobId();
        String projectId = event.getProjectId();
        String toStatus = event.getToStatus();
        
        // 根据状态生成日志内容
        String logMessage;
        String logLevel;
        
        // 处理不同状态
        if (CommonJobStatusEnum.RUNNING.name().equals(toStatus)) {
            logMessage = "联合预测任务开始执行";
            logLevel = ProjectJobLogService.LogLevel.INFO;
        } else if (CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(toStatus)) {
            logMessage = "联合预测PSI阶段已完成，进入模型推理阶段";
            logLevel = ProjectJobLogService.LogLevel.INFO;
        } else if (CommonJobStatusEnum.SUCCEED.name().equals(toStatus)) {
            logMessage = "联合预测任务执行成功，已完成";
            logLevel = ProjectJobLogService.LogLevel.INFO;
        } else if (CommonJobStatusEnum.FAILED.name().equals(toStatus)) {
            String errMsg = event.getErrMsg();
            // 简化错误信息，去除重复的前缀
            String cleanErrorMsg = cleanErrorMessage(errMsg);
            logMessage = "联合预测任务执行失败: " + cleanErrorMsg;
            logLevel = ProjectJobLogService.LogLevel.ERROR;
        } else {
            // 其他状态不记录日志
            return;
        }
        
        // 记录到内部日志存储
        projectJobLogService.addJobLog(logLevel, jobId, projectId, logMessage);  
    }
    
    /**
     * 清理错误信息，去除重复的前缀
     */
    private String cleanErrorMessage(String errorMsg) {
        if (errorMsg == null || errorMsg.isEmpty()) {
            return "未知错误";
        }
        
        // 去除常见的重复前缀
        String[] prefixesToRemove = {
            "执行联合预测失败: ",
            "联合预测任务执行失败: ",
            "联合预测任务处理失败: ",
            "任务提交失败: ",
            "执行流式联合预测失败: ",
            "Prediction batch failed: "
        };
        
        String cleanMessage = errorMsg;
        for (String prefix : prefixesToRemove) {
            if (cleanMessage.startsWith(prefix)) {
                cleanMessage = cleanMessage.substring(prefix.length());
                // 递归去除多层嵌套的前缀
                return cleanErrorMessage(cleanMessage);
            }
        }
        
        return cleanMessage;
    }
} 