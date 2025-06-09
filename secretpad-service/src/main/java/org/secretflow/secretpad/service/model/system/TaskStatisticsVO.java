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

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * 任务统计响应数据
 *
 * @author yangfangfan
 * @date 2025/01/22
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "任务统计响应数据")
public class TaskStatisticsVO {

    /**
     * 统计日期
     */
    @Schema(description = "统计日期")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    /**
     * PSI任务数量
     */
    @Schema(description = "PSI任务数量")
    private Integer psiTaskCount;

    /**
     * FI任务数量  
     */
    @Schema(description = "FI任务数量")
    private Integer fiTaskCount;

    /**
     * 联合建模任务数量
     */
    @Schema(description = "联合建模任务数量")
    private Integer projectTaskCount;

    /**
     * 总任务数量
     */
    @Schema(description = "总任务数量")
    public Integer getTotalTaskCount() {
        return (psiTaskCount != null ? psiTaskCount : 0) + 
               (fiTaskCount != null ? fiTaskCount : 0) + 
               (projectTaskCount != null ? projectTaskCount : 0);
    }
} 