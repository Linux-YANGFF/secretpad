/*
 * Copyright 2024 Ant Group Co., Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.secretflow.secretpad.service.schedule;

import org.secretflow.secretpad.service.cache.SystemMetricsCache;
import org.secretflow.secretpad.service.model.system.SystemMetricsVO;
import org.secretflow.secretpad.service.util.SystemMonitorUtil;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 系统监控数据定时采集器
 * 每5秒采集一次系统指标并存储到缓存中
 *
 * @author yangfangfan
 * @date 2025/06/06
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "secretpad.system-monitor.enabled", havingValue = "true", matchIfMissing = true)
public class SystemMetricsCollector {

    private final SystemMetricsCache metricsCache;

    /**
     * 定时采集系统监控数据（每5秒执行一次）
     * 采集频率可通过配置文件调整
     */
    @Scheduled(fixedRate = 5000) // 5秒
    public void collectSystemMetrics() {
        try {
            log.debug("开始采集系统监控数据");
            
            // 采集当前系统指标
            SystemMetricsVO metrics = SystemMonitorUtil.getCurrentMetrics();
            
            if (metrics != null) {
                // 存储到缓存
                metricsCache.addMetrics(metrics);
                
                log.debug("系统监控数据采集完成 - CPU: {}%, 内存: {}%, 缓存大小: {}", 
                        metrics.getCpuUsage(), 
                        metrics.getMemoryUsage(), 
                        metricsCache.getCacheSize());
            } else {
                log.warn("采集到的系统监控数据为空");
            }
        } catch (Exception e) {
            log.error("系统监控数据采集失败", e);
        }
    }

    /**
     * 定时清理缓存统计信息（每小时执行一次）
     */
    @Scheduled(fixedRate = 3600000) // 1小时
    public void logCacheStatistics() {
        try {
            int cacheSize = metricsCache.getCacheSize();
            long[] timeRange = metricsCache.getTimeRange();
            
            if (timeRange != null) {
                long dataSpanHours = (timeRange[1] - timeRange[0]) / (1000 * 60 * 60);
                log.info("系统监控缓存统计 - 数据点数量: {}, 时间跨度: {} 小时, 最早时间: {}, 最新时间: {}", 
                        cacheSize, dataSpanHours, timeRange[0], timeRange[1]);
            } else {
                log.info("系统监控缓存统计 - 数据点数量: {}, 缓存为空", cacheSize);
            }
        } catch (Exception e) {
            log.error("记录缓存统计信息失败", e);
        }
    }
} 