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
 * PSI job log processing strategy
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Slf4j
@Component
public class PsiJobLogStrategy implements JobLogStrategy {
    
    @Autowired
    private ProjectJobLogService projectJobLogService;
    
    /**
     * PSI job status log configuration
     */
    private enum PsiStatusLogConfig {
        RUNNING("PSI task started execution", ProjectJobLogService.LogLevel.INFO),
        SUCCEED("PSI task executed successfully and completed", ProjectJobLogService.LogLevel.INFO),
        FAILED("PSI task execution failed", ProjectJobLogService.LogLevel.ERROR);
        
        private final String messageTemplate;
        private final String logLevel;
        
        PsiStatusLogConfig(String messageTemplate, String logLevel) {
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
                event -> PsiStatusLogConfig.RUNNING.getMessageTemplate());
        MESSAGE_GENERATORS.put(CommonJobStatusEnum.SUCCEED, 
                event -> PsiStatusLogConfig.SUCCEED.getMessageTemplate());
        MESSAGE_GENERATORS.put(CommonJobStatusEnum.FAILED, 
                event -> {
                    String errMsg = event.getErrMsg();
                    String baseMessage = PsiStatusLogConfig.FAILED.getMessageTemplate();
                    return errMsg == null || errMsg.isEmpty() ? 
                            baseMessage + ": Unknown error" : 
                            baseMessage + ": " + errMsg;
                });
    }
    
    @Override
    public String getSupportedJobType() {
        return "PSI";
    }
    
    @Override
    public void processStatusChange(JobStatusChangeEvent event) {
        String jobId = event.getJobId();
        String projectId = event.getProjectId();
        String toStatus = event.getToStatus();
        
        try {
            CommonJobStatusEnum statusEnum = CommonJobStatusEnum.valueOf(toStatus);
            PsiStatusLogConfig config = PsiStatusLogConfig.valueOf(toStatus);
            
            // Generate log message using strategy pattern
            Function<JobStatusChangeEvent, String> messageGenerator = MESSAGE_GENERATORS.get(statusEnum);
            if (messageGenerator == null) {
                log.debug("No log message generator found for PSI job status: {}", toStatus);
                return;
            }
            
            String logMessage = messageGenerator.apply(event);
            String logLevel = config.getLogLevel();
            
            // Record to internal log storage
            projectJobLogService.addJobLog(logLevel, jobId, projectId, logMessage);
            
            log.debug("PSI job log recorded: jobId={}, status={}, message={}", jobId, toStatus, logMessage);
            
        } catch (IllegalArgumentException e) {
            log.debug("Unsupported PSI job status for logging: {}", toStatus);
        }
    }
}
