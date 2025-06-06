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

import jakarta.validation.constraints.Min;
import lombok.*;

/**
 * 系统监控历史数据查询请求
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
public class SystemMetricsRequest {

    /**
     * 查询时间段长度（分钟），默认60分钟
     */
    @Min(value = 1, message = "时间段长度至少为1分钟")
    @Builder.Default
    private Integer duration = 60;

    /**
     * 数据采样间隔（秒），默认5秒，最小1秒
     */
    @Min(value = 1, message = "采样间隔至少为1秒") 
    @Builder.Default
    private Integer interval = 5;
} 