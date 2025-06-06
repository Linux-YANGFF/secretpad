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

/**
 * 系统监控指标数据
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
public class SystemMetricsVO {

    /**
     * 时间戳（毫秒）
     */
    @Schema(description = "时间戳（毫秒）")
    private Long timestamp;

    /**
     * CPU使用率（百分比）
     */
    @Schema(description = "CPU使用率（百分比）")
    private Double cpuUsage;

    /**
     * 内存使用率（百分比）
     */
    @Schema(description = "内存使用率（百分比）")
    private Double memoryUsage;

    /**
     * 内存总量（字节）
     */
    @Schema(description = "内存总量（字节）")
    private Long totalMemory;

    /**
     * 可用内存（字节）
     */
    @Schema(description = "可用内存（字节）")
    private Long availableMemory;

    /**
     * 已使用内存（字节）
     */
    @Schema(description = "已使用内存（字节）")
    private Long usedMemory;

    /**
     * 网络接收字节数（字节/秒）
     */
    @Schema(description = "网络接收字节数（字节/秒）")
    private Long networkReceiveBytes;

    /**
     * 网络发送字节数（字节/秒）
     */
    @Schema(description = "网络发送字节数（字节/秒）")
    private Long networkSendBytes;

    /**
     * 网络接收包数（包/秒）
     */
    @Schema(description = "网络接收包数（包/秒）")
    private Long networkReceivePackets;

    /**
     * 网络发送包数（包/秒）
     */
    @Schema(description = "网络发送包数（包/秒）")
    private Long networkSendPackets;

    /**
     * 磁盘读取字节数（字节/秒）
     */
    @Schema(description = "磁盘读取字节数（字节/秒）")
    private Long diskReadBytes;

    /**
     * 磁盘写入字节数（字节/秒）
     */
    @Schema(description = "磁盘写入字节数（字节/秒）")
    private Long diskWriteBytes;

    /**
     * 磁盘读取次数（次/秒）
     */
    @Schema(description = "磁盘读取次数（次/秒）")
    private Long diskReads;

    /**
     * 磁盘写入次数（次/秒）
     */
    @Schema(description = "磁盘写入次数（次/秒）")
    private Long diskWrites;

    /**
     * 系统负载（1分钟平均负载）
     */
    @Schema(description = "系统负载（1分钟平均负载）")
    private Double systemLoad;

    /**
     * CPU核心数
     */
    @Schema(description = "CPU核心数")
    private Integer cpuCores;
} 