package org.secretflow.secretpad.service.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import lombok.Data;

@Configuration
@ConfigurationProperties(prefix = "log.writer")
@Data
public class TaskLogConfig {
    /**
     * 最大重试次数
     */
    private int retryMaxAttempts = 3;

    /**
     * 重试初始间隔（毫秒）
     */
    private long retryInitialInterval = 1000;

    /**
     * 批量写入大小
     */
    private int batchSize = 100;

    /**
     * 检查间隔（毫秒）
     */
    private long checkInterval = 5000;

    /**
     * 初始延迟（毫秒）
     */
    private long initialDelay = 10000;

    /**
     * 单次写入超时时间（毫秒）
     */
    private long writeTimeout = 30000;
}