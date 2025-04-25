package org.secretflow.secretpad.service;

import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.service.log.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 通用任务日志服务
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Slf4j
@Service
public class CommonJobLogService {
    
    @Autowired
    private ExternalLogService externalLogService;
    
    @Autowired
    private List<JobLogStrategy> logStrategies;
    
    private final Map<String, JobLogStrategy> strategyMap = new HashMap<>();
    
    @PostConstruct
    public void init() {
        // 初始化策略映射
        for (JobLogStrategy strategy : logStrategies) {
            strategyMap.put(strategy.getSupportedJobType(), strategy);
            log.info("已注册任务日志策略: type={}, class={}", 
                    strategy.getSupportedJobType(), strategy.getClass().getSimpleName());
        }
    }
    
    /**
     * 处理任务状态变更事件 - 所有日志记录逻辑集中在这里
     */
    public void processStatusChangeEvent(JobStatusChangeEvent event) {
        String jobType = event.getJobType();
        String jobId = event.getJobId();
        String fromStatus = event.getFromStatus();
        String toStatus = event.getToStatus();
        
        // 同一状态不处理
        if (fromStatus.equals(toStatus)) {
            return;
        }
        
        log.info("处理任务状态变更: type={}, jobId={}, fromStatus={}, toStatus={}", 
                jobType, jobId, fromStatus, toStatus);
        
        // 将字符串转换为枚举
        CommonJobStatusEnum status = CommonJobStatusEnum.valueOf(toStatus);
        switch (status) {
            case RUNNING:
                recordInternalLog(event);
                break;
            case SUCCEED:
            case FAILED:
                recordInternalLog(event);
                recordExternalLog(event);
                break;
            case FI_PSI_COMPLETED:
                recordInternalLog(event);
                break;
            default:
                recordInternalLog(event);
                break;
        }
    }
    
    /**
     * 记录到内部日志库
     */
    private void recordInternalLog(JobStatusChangeEvent event) {
        String jobType = event.getJobType();
        
        // 使用对应的策略处理内部数据库日志
        JobLogStrategy strategy = strategyMap.get(jobType);
        if (strategy != null) {
            try {
                strategy.processStatusChange(event);
            } catch (Exception e) {
                log.error("记录内部日志失败: type={}, jobId={}, error={}", 
                        jobType, event.getJobId(), e.getMessage(), e);
            }
        } else {
            log.warn("未找到对应的任务日志策略: type={}, jobId={}", jobType, event.getJobId());
        }
    }
    
    /**
     * 记录到外部日志系统
     */
    private void recordExternalLog(JobStatusChangeEvent event) {
        String jobType = event.getJobType();
        String jobId = event.getJobId();
        String toStatus = event.getToStatus();
        
        try {
            // 构建日志内容
            JsonObject logContent = new JsonObject();
            logContent.addProperty("jobType", jobType);
            logContent.addProperty("projectId", event.getProjectId());
            logContent.addProperty("jobId", jobId);
            logContent.addProperty("jobName", event.getJobName());
            logContent.addProperty("fromStatus", event.getFromStatus());
            logContent.addProperty("toStatus", toStatus);
            if (event.getErrMsg() != null && !event.getErrMsg().isEmpty()) {
                logContent.addProperty("errMsg", event.getErrMsg());
            }
            
            // 使用外部日志服务写入日志
            externalLogService.logJobStatus(logContent, toStatus);
            log.debug("已记录外部任务日志: type={}, jobId={}, status={}", jobType, jobId, toStatus);
        } catch (Exception e) {
            log.error("写入外部日志失败: type={}, jobId={}, error={}", 
                    jobType, jobId, e.getMessage(), e);
        }
    }
}