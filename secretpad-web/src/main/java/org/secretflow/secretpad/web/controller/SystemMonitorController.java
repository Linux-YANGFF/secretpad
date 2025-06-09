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

package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.service.SystemMonitorService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.system.SystemMetricsHistoryVO;
import org.secretflow.secretpad.service.model.system.SystemMetricsRequest;
import org.secretflow.secretpad.service.model.system.SystemMetricsVO;
import org.secretflow.secretpad.service.model.system.TaskStatisticsRequest;
import org.secretflow.secretpad.service.model.system.TaskStatisticsVO;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 系统监控API控制器
 * 提供宿主机CPU、内存、网络、磁盘等系统指标的查询接口
 *
 * @author yangfangfan
 * @date 2025/06/06
 */
@Slf4j
@RequiredArgsConstructor
@RestController
@RequestMapping(value = "/api/v1alpha1/system")
@Tag(name = "系统监控管理", description = "系统监控相关接口")
public class SystemMonitorController {

    private final SystemMonitorService systemMonitorService;

    /**
     * 获取当前系统监控指标
     *
     * @return 当前系统监控指标数据
     */
    @PostMapping(value = "/metrics/current", consumes = "application/json")
    @Operation(summary = "获取当前系统监控指标", description = "获取宿主机当前的CPU、内存、网络、磁盘等系统指标")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = SystemMetricsVO.class)))
    @ApiResource(code = ApiResourceCodeConstants.SYSTEM_METRICS_CURRENT)
    public SecretPadResponse<SystemMetricsVO> getCurrentMetrics() {
        log.debug("收到获取当前系统监控指标请求");
        
        SystemMetricsVO metrics = systemMonitorService.getCurrentMetrics();
        
        log.debug("获取当前系统监控指标成功 - CPU: {}%, 内存: {}%", 
                metrics.getCpuUsage(), metrics.getMemoryUsage());
        
        return SecretPadResponse.success(metrics);
    }

    /**
     * 获取历史系统监控数据
     *
     * @param request 查询请求参数
     * @return 历史系统监控数据
     */
    @PostMapping(value = "/metrics/history", consumes = "application/json")
    @Operation(summary = "获取历史系统监控数据", description = "获取指定时间范围内的系统监控历史数据")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = SystemMetricsHistoryVO.class)))
    @ApiResource(code = ApiResourceCodeConstants.SYSTEM_METRICS_HISTORY)
    public SecretPadResponse<SystemMetricsHistoryVO> getMetricsHistory(
            @Valid @RequestBody SystemMetricsRequest request) {
        log.debug("收到获取历史系统监控数据请求: {}", request);
        
        SystemMetricsHistoryVO historyData = systemMonitorService.getMetricsHistory(request);
        
        log.debug("获取历史系统监控数据成功 - 时间范围: {} - {}, 数据点数量: {}", 
                historyData.getStartTime(), historyData.getEndTime(), historyData.getTotalCount());
        
        return SecretPadResponse.success(historyData);
    }

    /**
     * 获取每日任务统计数据
     *
     * @param request 任务统计请求参数（可选，如果为空则使用默认7天范围）
     * @return 每日任务统计数据列表，包含时间范围内每一天的PSI、FI、联合建模任务执行次数
     */
    @PostMapping(value = "/task/statistics", consumes = "application/json")
    @Operation(summary = "获取每日任务统计数据", description = "按日期分别统计PSI、FI、联合建模三种任务的每日执行次数，返回时间范围内每一天的独立统计数据")
    @ApiResponse(responseCode = "200", description = "成功",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = TaskStatisticsVO.class)))
    @ApiResource(code = ApiResourceCodeConstants.SYSTEM_METRICS_CURRENT) // 复用现有的权限码
    public SecretPadResponse<List<TaskStatisticsVO>> getTaskStatistics(
            @RequestBody(required = false) TaskStatisticsRequest request) {
        log.debug("收到获取每日任务统计数据请求: {}", request);
        
        // 如果请求为空，使用默认的7天范围
        if (request == null) {
            request = TaskStatisticsRequest.builder()
                    .startDate(LocalDate.now().minusDays(6)) // 7天前
                    .endDate(LocalDate.now()) // 今天
                    .build();
        }
        
        List<TaskStatisticsVO> statistics = systemMonitorService.getTaskStatistics(request);
        
        log.debug("获取每日任务统计数据成功 - 时间范围: {} 到 {}, 返回 {} 天的独立统计数据", 
                request.getStartDate(), request.getEndDate(), statistics.size());
        
        return SecretPadResponse.success(statistics);
    }
} 