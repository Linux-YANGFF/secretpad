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

package org.secretflow.secretpad.service.model.system;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.util.List;

/**
 * 系统监控历史数据响应
 *
 * @author yangfangfan
 * @date 2025/06/06
 */
@Builder
@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
@ToString
public class SystemMetricsHistoryVO {

    /**
     * 历史监控数据列表（按时间戳升序排列）
     */
    @Schema(description = "历史监控数据列表（按时间戳升序排列）")
    private List<SystemMetricsVO> metrics;

    /**
     * 数据起始时间（毫秒时间戳）
     */
    @Schema(description = "数据起始时间（毫秒时间戳）")
    private Long startTime;

    /**
     * 数据结束时间（毫秒时间戳）
     */
    @Schema(description = "数据结束时间（毫秒时间戳）")
    private Long endTime;

    /**
     * 总数据点数量
     */
    @Schema(description = "总数据点数量")
    private Integer totalCount;

    /**
     * 采样间隔（秒）
     */
    @Schema(description = "采样间隔（秒）")
    private Integer interval;
} 