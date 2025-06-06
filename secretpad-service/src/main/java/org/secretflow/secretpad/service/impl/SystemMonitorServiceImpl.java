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

package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.service.SystemMonitorService;
import org.secretflow.secretpad.service.cache.SystemMetricsCache;
import org.secretflow.secretpad.service.model.system.SystemMetricsHistoryVO;
import org.secretflow.secretpad.service.model.system.SystemMetricsRequest;
import org.secretflow.secretpad.service.model.system.SystemMetricsVO;
import org.secretflow.secretpad.service.util.SystemMonitorUtil;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 系统监控服务实现
 *
 * @author yangfangfan
 * @date 2025/06/06
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemMonitorServiceImpl implements SystemMonitorService {

    private final SystemMetricsCache metricsCache;

    @Override
    public SystemMetricsVO getCurrentMetrics() {
        log.debug("获取当前系统监控指标");
        
        try {
            // 首先尝试从缓存获取最新数据
            SystemMetricsVO latestCachedMetrics = metricsCache.getLatestMetrics();
            long currentTime = System.currentTimeMillis();
            
            // 如果缓存中有数据且是最近5秒内的，直接返回（避免频繁采集）
            if (latestCachedMetrics != null && 
                (currentTime - latestCachedMetrics.getTimestamp()) < 5000) {
                log.debug("返回缓存中的最新监控数据，时间戳: {}", latestCachedMetrics.getTimestamp());
                return latestCachedMetrics;
            }
            
            // 实时采集最新数据
            SystemMetricsVO currentMetrics = SystemMonitorUtil.getCurrentMetrics();
            log.debug("实时采集系统监控指标完成，CPU使用率: {}%, 内存使用率: {}%", 
                    currentMetrics.getCpuUsage(), currentMetrics.getMemoryUsage());
            
            return currentMetrics;
        } catch (Exception e) {
            log.error("获取当前系统监控指标失败", e);
            // 返回默认的错误指标
            return createErrorMetrics();
        }
    }

    @Override
    public SystemMetricsHistoryVO getMetricsHistory(SystemMetricsRequest request) {
        log.debug("获取历史系统监控数据，请求参数: {}", request);
        
        try {
            // 计算查询时间范围
            long endTime = System.currentTimeMillis();
            long startTime = endTime - (request.getDuration() * 60 * 1000L); // 转换为毫秒
            
            // 从缓存获取历史数据
            List<SystemMetricsVO> metrics = metricsCache.getMetricsHistory(startTime, endTime);
            
            // 根据采样间隔过滤数据（可选优化）
            if (request.getInterval() > 5) { // 如果请求的间隔大于默认采集间隔5秒
                metrics = filterMetricsByInterval(metrics, request.getInterval());
            }
            
            SystemMetricsHistoryVO historyVO = SystemMetricsHistoryVO.builder()
                    .metrics(metrics)
                    .startTime(startTime)
                    .endTime(endTime)
                    .totalCount(metrics.size())
                    .interval(request.getInterval())
                    .build();
            
            log.debug("获取历史监控数据完成，时间范围: {} - {}, 数据点数量: {}", 
                    startTime, endTime, metrics.size());
            
            return historyVO;
        } catch (Exception e) {
            log.error("获取历史系统监控数据失败，请求参数: {}", request, e);
            // 返回空的历史数据
            return createEmptyHistory(request);
        }
    }

    /**
     * 根据指定间隔过滤监控数据
     *
     * @param metrics  原始监控数据列表
     * @param interval 目标采样间隔（秒）
     * @return 过滤后的监控数据列表
     */
    private List<SystemMetricsVO> filterMetricsByInterval(List<SystemMetricsVO> metrics, int interval) {
        if (metrics.isEmpty() || interval <= 5) {
            return metrics; // 如果间隔小于等于5秒，不进行过滤
        }
        
        return metrics.stream()
                .filter(metric -> {
                    long timestamp = metric.getTimestamp();
                    // 只保留符合间隔要求的数据点
                    return (timestamp / 1000) % interval == 0;
                })
                .toList();
    }

    /**
     * 创建错误情况下的默认指标
     */
    private SystemMetricsVO createErrorMetrics() {
        return SystemMetricsVO.builder()
                .timestamp(System.currentTimeMillis())
                .cpuUsage(0.0)
                .cpuCores(0)
                .memoryUsage(0.0)
                .totalMemory(0L)
                .availableMemory(0L)
                .usedMemory(0L)
                .networkReceiveBytes(0L)
                .networkSendBytes(0L)
                .networkReceivePackets(0L)
                .networkSendPackets(0L)
                .diskReadBytes(0L)
                .diskWriteBytes(0L)
                .diskReads(0L)
                .diskWrites(0L)
                .systemLoad(0.0)
                .build();
    }

    /**
     * 创建空的历史数据响应
     */
    private SystemMetricsHistoryVO createEmptyHistory(SystemMetricsRequest request) {
        long currentTime = System.currentTimeMillis();
        return SystemMetricsHistoryVO.builder()
                .metrics(List.of())
                .startTime(currentTime - (request.getDuration() * 60 * 1000L))
                .endTime(currentTime)
                .totalCount(0)
                .interval(request.getInterval())
                .build();
    }
} 