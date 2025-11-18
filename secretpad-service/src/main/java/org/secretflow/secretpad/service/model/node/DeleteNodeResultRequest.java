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

package org.secretflow.secretpad.service.model.node;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import jakarta.validation.constraints.NotBlank;

/**
 * Delete node result request
 *
 * @author : your_name
 * @date 2025/10/10
 */
@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeleteNodeResultRequest {

    /**
     * Node id
     */
    @Schema(description = "node id")
    @NotBlank
    private String nodeId;

    /**
     * Domain data id
     */
    @Schema(description = "domain data id")
    @NotBlank
    private String domainDataId;

    /**
     * Project id
     */
    @Schema(description = "project name")
    private String projectName;
}