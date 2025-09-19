/*
 * Copyright 2023 Ant Group Co., Ltd.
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

package org.secretflow.secretpad.service.model.fi;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import jakarta.validation.constraints.NotBlank;

/**
 * FI job status notification request from edge node to center node
 *
 * @author yangfangfan
 * @date 2025/09/09
 */
@Getter
@Setter
@Schema(description = "FI job status notification request")
public class FiJobStatusNotificationRequest {

    @NotBlank
    @Schema(description = "Job ID", required = true)
    private String jobId;

    @NotBlank
    @Schema(description = "Node ID of the edge node", required = true)
    private String nodeId;

    @NotBlank
    @Schema(description = "Job status (SUCCEED/FAILED)", required = true)
    private String status;

    @Schema(description = "Error message if job failed")
    private String errorMessage;

    @Schema(description = "Additional execution details")
    private String details;
}