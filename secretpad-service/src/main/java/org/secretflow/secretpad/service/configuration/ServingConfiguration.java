package org.secretflow.secretpad.service.configuration;

import org.secretflow.secretpad.service.serving.ServingChain;
import org.secretflow.secretpad.service.serving.chain.AbstractServingHandler;
import org.secretflow.secretpad.service.serving.event.ServingEventProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.List;

/**
 * 服务配置类 - 注册和配置联合预测服务相关组件
 *
 * @author yangfangfan
 * @date 2025/05/15
 */
@Configuration
@EnableAsync
@EnableScheduling
public class ServingConfiguration {
    
    /**
     * 对服务处理器进行排序
     */
    @Bean
    public List<AbstractServingHandler> sortedServingHandlers(List<AbstractServingHandler> handlers) {
        AnnotationAwareOrderComparator.sort(handlers);
        return handlers;
    }
    
    /**
     * 创建ServingChain bean
     */
    @Bean
    public ServingChain servingChain(List<AbstractServingHandler> servingHandlers) {
        return new ServingChain(servingHandlers);
    }

    @Bean
    public ServingEventProcessor servingEventProcessor() {
        return new ServingEventProcessor();
    }
} 