package org.secretflow.secretpad.service.configuration;

import org.secretflow.secretpad.service.job.JobChain;
import org.secretflow.secretpad.service.job.chain.AbstractJobHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 任务相关配置类
 * 
 * @author yangfangfan
 * @date 2025/04/14
 */
@Configuration
public class JobConfiguration {
    
    /**
     * 创建JobChain bean，使用不同的bean名称
     */
    @Bean(name = "fiJobChain") // 关键修改：设置一个不同的bean名称
    public JobChain jobChain(List<AbstractJobHandler> jobHandlers) {
        return new JobChain(jobHandlers);
    }
}