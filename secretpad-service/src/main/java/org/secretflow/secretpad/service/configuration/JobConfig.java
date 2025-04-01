package org.secretflow.secretpad.service.configuration;

import org.secretflow.secretpad.service.job.chain.AbstractJobHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;

import java.util.List;

/**
 * 任务配置类
 * 
 * @author yangfangfan
 * @date 2025/03/18
 */
@Configuration
public class JobConfig {
    
    /**
     * 对任务处理器进行排序
     */
    @Bean
    public List<AbstractJobHandler> sortedJobHandlers(List<AbstractJobHandler> handlers) {
        AnnotationAwareOrderComparator.sort(handlers);
        return handlers;
    }
}