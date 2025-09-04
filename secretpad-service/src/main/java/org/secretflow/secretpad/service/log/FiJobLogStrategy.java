package org.secretflow.secretpad.service.log;

import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.service.ProjectJobLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Federated inference job log processing strategy
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Slf4j
@Component
public class FiJobLogStrategy implements JobLogStrategy {
    
    @Autowired
    private ProjectJobLogService projectJobLogService;
    
    /**
     * FI job status log configuration
     */
    private enum FiStatusLogConfig {
        RUNNING("Federated inference task started execution", ProjectJobLogService.LogLevel.INFO),
        FI_PSI_COMPLETED("Federated inference PSI phase completed, entering model inference phase", ProjectJobLogService.LogLevel.INFO),
        SUCCEED("Federated inference task executed successfully and completed", ProjectJobLogService.LogLevel.INFO),
        FAILED("Federated inference task execution failed", ProjectJobLogService.LogLevel.ERROR);
        
        private final String messageTemplate;
        private final String logLevel;
        
        FiStatusLogConfig(String messageTemplate, String logLevel) {
            this.messageTemplate = messageTemplate;
            this.logLevel = logLevel;
        }
        
        public String getMessageTemplate() {
            return messageTemplate;
        }
        
        public String getLogLevel() {
            return logLevel;
        }
    }
    
    /**
     * Status message generators map
     */
    private static final Map<CommonJobStatusEnum, Function<JobStatusChangeEvent, String>> MESSAGE_GENERATORS = 
            new EnumMap<>(CommonJobStatusEnum.class);
    
    static {
        MESSAGE_GENERATORS.put(CommonJobStatusEnum.RUNNING, 
                event -> FiStatusLogConfig.RUNNING.getMessageTemplate());
        MESSAGE_GENERATORS.put(CommonJobStatusEnum.FI_PSI_COMPLETED, 
                event -> FiStatusLogConfig.FI_PSI_COMPLETED.getMessageTemplate());
        MESSAGE_GENERATORS.put(CommonJobStatusEnum.SUCCEED, 
                event -> FiStatusLogConfig.SUCCEED.getMessageTemplate());
        MESSAGE_GENERATORS.put(CommonJobStatusEnum.FAILED, 
                event -> {
                    String errMsg = event.getErrMsg();
                    String cleanErrorMsg = cleanErrorMessage(errMsg);
                    String baseMessage = FiStatusLogConfig.FAILED.getMessageTemplate();
                    return baseMessage + ": " + cleanErrorMsg;
                });
    }
    
    @Override
    public String getSupportedJobType() {
        return "FI";
    }
    
    @Override
    public void processStatusChange(JobStatusChangeEvent event) {
        String jobId = event.getJobId();
        String projectId = event.getProjectId();
        String toStatus = event.getToStatus();
        
        try {
            CommonJobStatusEnum statusEnum = CommonJobStatusEnum.valueOf(toStatus);
            FiStatusLogConfig config = FiStatusLogConfig.valueOf(toStatus);
            
            // Generate log message using strategy pattern
            Function<JobStatusChangeEvent, String> messageGenerator = MESSAGE_GENERATORS.get(statusEnum);
            if (messageGenerator == null) {
                log.debug("No log message generator found for FI job status: {}", toStatus);
                return;
            }
            
            String logMessage = messageGenerator.apply(event);
            String logLevel = config.getLogLevel();
            
            // Record to internal log storage
            projectJobLogService.addJobLog(logLevel, jobId, projectId, logMessage);
            
            log.debug("FI job log recorded: jobId={}, status={}, message={}", jobId, toStatus, logMessage);
            
        } catch (IllegalArgumentException e) {
            log.debug("Unsupported FI job status for logging: {}", toStatus);
        }
    }
    
    /**
     * Clean error message by removing redundant prefixes
     * 
     * @param errorMsg original error message
     * @return cleaned error message
     */
    private static String cleanErrorMessage(String errorMsg) {
        if (errorMsg == null || errorMsg.isEmpty()) {
            return "Unknown error";
        }
        
        // Remove common redundant prefixes
        String[] prefixesToRemove = {
            "执行联合预测失败: ",
            "联合预测任务执行失败: ",
            "联合预测任务处理失败: ",
            "任务提交失败: ",
            "执行流式联合预测失败: ",
            "Prediction batch failed: ",
            "Federated inference task execution failed: ",
            "Task submission failed: "
        };
        
        String cleanMessage = errorMsg;
        for (String prefix : prefixesToRemove) {
            if (cleanMessage.startsWith(prefix)) {
                cleanMessage = cleanMessage.substring(prefix.length());
                // Recursively remove nested prefixes
                return cleanErrorMessage(cleanMessage);
            }
        }
        
        return cleanMessage;
    }
}