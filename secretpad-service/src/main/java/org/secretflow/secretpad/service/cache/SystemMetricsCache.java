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

package org.secretflow.secretpad.service.cache;

import org.secretflow.secretpad.service.model.system.SystemMetricsVO;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * 系统监控数据缓存组件
 * 使用内存存储时间序列数据，自动清理过期数据
 *
 * @author yangfangfan
 * @date 2025/06/06
 */
@Slf4j
@Component
public class SystemMetricsCache {

    /**
     * 线程安全的有序映射：时间戳 -> 监控数据
     */
    private final ConcurrentSkipListMap<Long, SystemMetricsVO> metricsHistory = new ConcurrentSkipListMap<>();

    /**
     * 默认数据保留时间（毫秒）：2小时
     */
    private static final long DEFAULT_RETENTION_TIME = 2 * 60 * 60 * 1000L;

    /**
     * 添加监控数据点
     *
     * @param metrics 监控数据
     */
    public void addMetrics(SystemMetricsVO metrics) {
        if (metrics == null || metrics.getTimestamp() == null) {
            log.warn("尝试添加无效的监控数据: {}", metrics);
            return;
        }

        long timestamp = metrics.getTimestamp();
        metricsHistory.put(timestamp, metrics);

        // 自动清理过期数据（保留2小时内的数据）
        cleanupExpiredData(timestamp);
        
        log.debug("添加监控数据点，时间戳: {}, 当前缓存大小: {}", timestamp, metricsHistory.size());
    }

    /**
     * 查询指定时间范围内的监控数据
     *
     * @param startTime 开始时间（毫秒时间戳）
     * @param endTime   结束时间（毫秒时间戳）
     * @return 监控数据列表，按时间戳升序排列
     */
    public List<SystemMetricsVO> getMetricsHistory(long startTime, long endTime) {
        if (startTime > endTime) {
            log.warn("查询时间范围无效: startTime={}, endTime={}", startTime, endTime);
            return new ArrayList<>();
        }

        try {
            // 使用subMap获取时间范围内的数据，然后转换为List
            return new ArrayList<>(metricsHistory.subMap(startTime, true, endTime, true).values());
        } catch (Exception e) {
            log.error("查询监控历史数据失败: startTime={}, endTime={}", startTime, endTime, e);
            return new ArrayList<>();
        }
    }

    /**
     * 获取最近指定时长的监控数据
     *
     * @param duration 时长（毫秒）
     * @return 监控数据列表
     */
    public List<SystemMetricsVO> getRecentMetrics(long duration) {
        long endTime = System.currentTimeMillis();
        long startTime = endTime - duration;
        return getMetricsHistory(startTime, endTime);
    }

    /**
     * 获取最新的监控数据
     *
     * @return 最新的监控数据，如果没有数据则返回null
     */
    public SystemMetricsVO getLatestMetrics() {
        try {
            if (metricsHistory.isEmpty()) {
                return null;
            }
            return metricsHistory.lastEntry().getValue();
        } catch (Exception e) {
            log.error("获取最新监控数据失败", e);
            return null;
        }
    }

    /**
     * 获取当前缓存的数据点数量
     *
     * @return 数据点数量
     */
    public int getCacheSize() {
        return metricsHistory.size();
    }

    /**
     * 清空所有缓存数据
     */
    public void clearCache() {
        metricsHistory.clear();
        log.info("已清空所有监控数据缓存");
    }

    /**
     * 清理过期数据
     *
     * @param currentTime 当前时间戳
     */
    private void cleanupExpiredData(long currentTime) {
        try {
            long cutoffTime = currentTime - DEFAULT_RETENTION_TIME;
            
            // 删除cutoffTime之前的所有数据
            var expiredData = metricsHistory.headMap(cutoffTime, false);
            if (!expiredData.isEmpty()) {
                int removedCount = expiredData.size();
                expiredData.clear();
                log.debug("清理了 {} 条过期监控数据，保留时间阈值: {}", removedCount, cutoffTime);
            }
        } catch (Exception e) {
            log.error("清理过期监控数据失败", e);
        }
    }

    /**
     * 获取数据时间范围信息
     *
     * @return 包含最早和最晚时间戳的数组 [earliest, latest]，如果没有数据则返回null
     */
    public long[] getTimeRange() {
        try {
            if (metricsHistory.isEmpty()) {
                return null;
            }
            return new long[]{metricsHistory.firstKey(), metricsHistory.lastKey()};
        } catch (Exception e) {
            log.error("获取数据时间范围失败", e);
            return null;
        }
    }
} 