package org.secretflow.secretpad.service.job.chain;

import org.secretflow.secretpad.service.job.JobContext;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 任务清理处理器 - 清理上下文资源
 * 
 * @author yangfangfan
 * @date 2025/03/18
 */
@Slf4j
@Component
public class JobCleanupHandler extends AbstractJobHandler {
    
    @Override
    public void doHandler(String jobId) {
        log.debug("清理任务上下文: {}", jobId);
        
        try {
            // 清理上下文
            JobContext.remove();
            
            // 继续处理链
            if (next != null) {
                next.doHandler(jobId);
            }
        } catch (Exception e) {
            log.error("清理任务上下文失败: {}", jobId, e);
            // 即使出错也要清理上下文
            JobContext.remove();
        }
    }
    
    @Override
    public int getOrder() {
        return Integer.MAX_VALUE; // 最后执行
    }
}
