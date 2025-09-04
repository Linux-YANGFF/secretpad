package org.secretflow.secretpad.service.configuration;

import org.secretflow.secretpad.service.job.JobChain;
import org.secretflow.secretpad.service.job.chain.AbstractJobHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Job configuration
 * 
 * @author yangfangfan
 * @date 2025/01/03
 */
@Configuration
public class JobConfiguration {
    
    /**
     * Create JobChain bean for PSI jobs
     */
    @Bean
    public JobChain psiJobChain(List<AbstractJobHandler> jobHandlers) {
        return new JobChain(jobHandlers);
    }
}