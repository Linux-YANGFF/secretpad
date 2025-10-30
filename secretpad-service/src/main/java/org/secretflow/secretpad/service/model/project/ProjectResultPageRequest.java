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

package org.secretflow.secretpad.service.model.project;

import org.secretflow.secretpad.service.model.common.SecretPadPageRequest;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * Project result page request
 *
 * @author yangfangfan
 * @date 2025/09/23
 */
@Getter
@Setter
@ToString
public class ProjectResultPageRequest extends SecretPadPageRequest {

    @Schema(description = "node id")
    private String nodeId;

    /**
     * Project name for search
     */
    @Schema(description = "project name for search")
    private String projectName;

    /**
     * Project type filter (MODELING, PRIVACY_COMPUTING)
     */
    @Schema(description = "project type filter")
    private String projectType;
}