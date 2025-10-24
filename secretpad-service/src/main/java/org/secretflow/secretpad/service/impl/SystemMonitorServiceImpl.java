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

import org.secretflow.secretpad.persistence.model.ResultKind;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.ProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.ProjectResultRepository;
import org.secretflow.secretpad.persistence.repository.PsiProjectJobRepository;
import org.secretflow.secretpad.service.SystemMonitorService;
import org.secretflow.secretpad.service.cache.SystemMetricsCache;
import org.secretflow.secretpad.service.model.system.ResultStatisticsRequest;
import org.secretflow.secretpad.service.model.system.ResultStatisticsVO;
import org.secretflow.secretpad.service.model.system.SystemMetricsHistoryVO;
import org.secretflow.secretpad.service.model.system.SystemMetricsRequest;
import org.secretflow.secretpad.service.model.system.SystemMetricsVO;
import org.secretflow.secretpad.service.model.system.TaskStatisticsRequest;
import org.secretflow.secretpad.service.model.system.TaskStatisticsVO;
import org.secretflow.secretpad.service.util.SystemMonitorUtil;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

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
    private final PsiProjectJobRepository psiProjectJobRepository;
    private final FiProjectJobRepository fiProjectJobRepository;
    private final ProjectJobRepository projectJobRepository;
    private final ProjectResultRepository projectResultRepository;

    @Override
    public SystemMetricsVO getCurrentMetrics() {
        try {
            // 首先尝试从缓存获取最新数据
            SystemMetricsVO latestCachedMetrics = metricsCache.getLatestMetrics();
            long currentTime = System.currentTimeMillis();
            
            // 如果缓存中有数据且是最近5秒内的，直接返回（避免频繁采集）
            if (latestCachedMetrics != null && 
                (currentTime - latestCachedMetrics.getTimestamp()) < 5000) {
                return latestCachedMetrics;
            }
            
            // 实时采集最新数据
            SystemMetricsVO currentMetrics = SystemMonitorUtil.getCurrentMetrics();
            return currentMetrics;
        } catch (Exception e) {
            log.error("获取当前系统监控指标失败", e);
            // 返回默认的错误指标
            return createErrorMetrics();
        }
    }

    @Override
    public SystemMetricsHistoryVO getMetricsHistory(SystemMetricsRequest request) {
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
            
            return historyVO;
        } catch (Exception e) {
            log.error("获取历史系统监控数据失败，请求参数: {}", request, e);
            // 返回空的历史数据
            return createEmptyHistory(request);
        }
    }

    @Override
    public List<TaskStatisticsVO> getTaskStatistics(TaskStatisticsRequest request) {
        try {
            // 验证时间范围（最长3个月）
            long daysBetween = ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate());
            if (daysBetween > 90) {
                throw new IllegalArgumentException("查询时间范围不能超过3个月");
            }
            
            // 转换开始和结束日期为时间戳（毫秒）和字符串格式
            LocalDateTime startDateTime = LocalDateTime.of(request.getStartDate(), LocalTime.MIN);
            LocalDateTime endDateTime = LocalDateTime.of(request.getEndDate(), LocalTime.MAX);
            
            // PSI和FI表需要毫秒时间戳
            long startTimeMillis = startDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            long endTimeMillis = endDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            
            // Project表需要字符串格式
            String startTimeStr = startDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            String endTimeStr = endDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            
            // 并行查询各种任务类型的统计数据
            List<Object[]> psiResults = psiProjectJobRepository.countTasksByDateRange(startTimeMillis, endTimeMillis);
            List<Object[]> fiResults = fiProjectJobRepository.countTasksByDateRange(startTimeMillis, endTimeMillis);
            List<Object[]> projectResults = projectJobRepository.countTasksByDateRange(startTimeStr, endTimeStr);
            
            // 将查询结果转换为Map（日期 -> 数量）
            Map<LocalDate, Integer> psiCountMap = convertToDateCountMap(psiResults);
            Map<LocalDate, Integer> fiCountMap = convertToDateCountMap(fiResults);
            Map<LocalDate, Integer> projectCountMap = convertToDateCountMap(projectResults);
            
            // 生成完整的日期范围，包含没有任务的日期
            List<TaskStatisticsVO> result = new ArrayList<>();
            LocalDate currentDate = request.getStartDate();
            
            while (!currentDate.isAfter(request.getEndDate())) {
                int psiCount = psiCountMap.getOrDefault(currentDate, 0);
                int fiCount = fiCountMap.getOrDefault(currentDate, 0);
                int projectCount = projectCountMap.getOrDefault(currentDate, 0);
                
                TaskStatisticsVO vo = TaskStatisticsVO.builder()
                        .date(currentDate)
                        .psiTaskCount(psiCount)
                        .fiTaskCount(fiCount)
                        .projectTaskCount(projectCount)
                        .build();
                        
                result.add(vo);
                currentDate = currentDate.plusDays(1);
            }
            
            return result;
            
        } catch (Exception e) {
            log.error("获取任务统计数据失败", e);
            
            // 出现异常时返回空的统计数据，保证接口可用性
            List<TaskStatisticsVO> emptyResult = new ArrayList<>();
            LocalDate currentDate = request.getStartDate();
            
            while (!currentDate.isAfter(request.getEndDate())) {
                TaskStatisticsVO vo = TaskStatisticsVO.builder()
                        .date(currentDate)
                        .psiTaskCount(0)
                        .fiTaskCount(0)
                        .projectTaskCount(0)
                        .build();
                        
                emptyResult.add(vo);
                currentDate = currentDate.plusDays(1);
            }
            
            return emptyResult;
        }
    }
    
    /**
     * 将数据库查询结果转换为日期->数量的Map
     * @param results 数据库查询结果，格式为[日期字符串, 数量]
     * @return 日期到数量的映射
     */
    private Map<LocalDate, Integer> convertToDateCountMap(List<Object[]> results) {
        Map<LocalDate, Integer> countMap = new HashMap<>();
        
        for (Object[] result : results) {
            try {
                if (result.length >= 2 && result[0] != null && result[1] != null) {
                    String dateStr = result[0].toString();
                    Number countNumber = (Number) result[1];
                    int count = countNumber.intValue();
                    
                    // 解析日期字符串（格式：yyyy-MM-dd）
                    LocalDate date = LocalDate.parse(dateStr);
                    countMap.put(date, count);
                    
                }
            } catch (Exception e) {
                log.warn("解析任务统计数据失败: {}", Arrays.toString(result), e);
            }
        }
        
        return countMap;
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

    @Override
    public List<ResultStatisticsVO> getResultStatistics(ResultStatisticsRequest request) {
        try {
            long daysBetween = ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate());
            if (daysBetween > 90) {
                throw new IllegalArgumentException("查询时间范围不能超过3个月");
            }
            
            LocalDateTime startDateTime = LocalDateTime.of(request.getStartDate(), LocalTime.MIN);
            LocalDateTime endDateTime = LocalDateTime.of(request.getEndDate(), LocalTime.MAX);
            
            String startTimeStr = startDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            String endTimeStr = endDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            
            List<Object[]> fedTableResults = projectResultRepository.countResultsByDateRangeAndKind(
                    startTimeStr, endTimeStr, ResultKind.FedTable.name());
            List<Object[]> modelResults = projectResultRepository.countResultsByDateRangeAndKind(
                    startTimeStr, endTimeStr, ResultKind.Model.name());
            List<Object[]> ruleResults = projectResultRepository.countResultsByDateRangeAndKind(
                    startTimeStr, endTimeStr, ResultKind.Rule.name());
            List<Object[]> reportResults = projectResultRepository.countResultsByDateRangeAndKind(
                    startTimeStr, endTimeStr, ResultKind.Report.name());
            List<Object[]> readDataResults = projectResultRepository.countResultsByDateRangeAndKind(
                    startTimeStr, endTimeStr, ResultKind.READ_DATA.name());
            
            Map<LocalDate, Integer> fedTableMap = convertToDateCountMap(fedTableResults);
            Map<LocalDate, Integer> modelMap = convertToDateCountMap(modelResults);
            Map<LocalDate, Integer> ruleMap = convertToDateCountMap(ruleResults);
            Map<LocalDate, Integer> reportMap = convertToDateCountMap(reportResults);
            Map<LocalDate, Integer> readDataMap = convertToDateCountMap(readDataResults);
            
            List<ResultStatisticsVO> result = new ArrayList<>();
            LocalDate currentDate = request.getStartDate();
            
            while (!currentDate.isAfter(request.getEndDate())) {
                ResultStatisticsVO vo = ResultStatisticsVO.builder()
                        .date(currentDate)
                        .fedTableCount(fedTableMap.getOrDefault(currentDate, 0))
                        .modelCount(modelMap.getOrDefault(currentDate, 0))
                        .ruleCount(ruleMap.getOrDefault(currentDate, 0))
                        .reportCount(reportMap.getOrDefault(currentDate, 0))
                        .readDataCount(readDataMap.getOrDefault(currentDate, 0))
                        .build();
                        
                result.add(vo);
                currentDate = currentDate.plusDays(1);
            }
            
            return result;
            
        } catch (Exception e) {
            log.error("获取结果统计数据失败", e);
            
            List<ResultStatisticsVO> emptyResult = new ArrayList<>();
            LocalDate currentDate = request.getStartDate();
            
            while (!currentDate.isAfter(request.getEndDate())) {
                ResultStatisticsVO vo = ResultStatisticsVO.builder()
                        .date(currentDate)
                        .fedTableCount(0)
                        .modelCount(0)
                        .ruleCount(0)
                        .reportCount(0)
                        .readDataCount(0)
                        .build();
                        
                emptyResult.add(vo);
                currentDate = currentDate.plusDays(1);
            }
            
            return emptyResult;
        }
    }
} 