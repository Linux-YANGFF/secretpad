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

package org.secretflow.secretpad.service;

import org.secretflow.secretpad.service.model.system.ResultStatisticsRequest;
import org.secretflow.secretpad.service.model.system.ResultStatisticsVO;
import org.secretflow.secretpad.service.model.system.SystemMetricsHistoryVO;
import org.secretflow.secretpad.service.model.system.SystemMetricsRequest;
import org.secretflow.secretpad.service.model.system.SystemMetricsVO;
import org.secretflow.secretpad.service.model.system.TaskStatisticsRequest;
import org.secretflow.secretpad.service.model.system.TaskStatisticsVO;

import java.util.List;

/**
 * 系统监控服务接口
 *
 * @author yangfangfan
 * @date 2025/06/06
 */
public interface SystemMonitorService {

    /**
     * 获取当前系统监控指标
     *
     * @return 当前系统监控指标
     */
    SystemMetricsVO getCurrentMetrics();

    /**
     * 获取历史系统监控数据
     *
     * @param request 查询请求参数
     * @return 历史监控数据
     */
    SystemMetricsHistoryVO getMetricsHistory(SystemMetricsRequest request);

    /**
     * 获取任务统计数据
     *
     * @param request 任务统计请求参数
     * @return 任务统计数据列表
     */
    List<TaskStatisticsVO> getTaskStatistics(TaskStatisticsRequest request);

    /**
     * 获取结果统计数据
     *
     * @param request 结果统计请求参数
     * @return 结果统计数据列表
     */
    List<ResultStatisticsVO> getResultStatistics(ResultStatisticsRequest request);
} 