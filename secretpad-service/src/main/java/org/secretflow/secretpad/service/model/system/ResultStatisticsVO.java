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
 * 结果统计响应数据
 *
 * @author yangfangfan
 * @date 2025/10/24
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "结果统计响应数据")
public class ResultStatisticsVO {

    /**
     * 统计日期
     */
    @Schema(description = "统计日期")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    /**
     * FedTable结果数量
     */
    @Schema(description = "FedTable结果数量")
    private Integer fedTableCount;

    /**
     * Model结果数量
     */
    @Schema(description = "Model结果数量")
    private Integer modelCount;

    /**
     * Rule结果数量
     */
    @Schema(description = "Rule结果数量")
    private Integer ruleCount;

    /**
     * Report结果数量
     */
    @Schema(description = "Report结果数量")
    private Integer reportCount;

    /**
     * ReadData结果数量
     */
    @Schema(description = "ReadData结果数量")
    private Integer readDataCount;

    /**
     * 总结果数量
     */
    @Schema(description = "总结果数量")
    public Integer getTotalResultCount() {
        return (fedTableCount != null ? fedTableCount : 0) +
               (modelCount != null ? modelCount : 0) +
               (ruleCount != null ? ruleCount : 0) +
               (reportCount != null ? reportCount : 0) +
               (readDataCount != null ? readDataCount : 0);
    }
}

