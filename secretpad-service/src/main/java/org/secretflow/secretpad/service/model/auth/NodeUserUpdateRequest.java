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

package org.secretflow.secretpad.service.model.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * Node user update request for complete user information update
 *
 * @author yangfangfan
 * @date 2025/09/29
 */
@Setter
@Getter
@ToString
public class NodeUserUpdateRequest {

    /**
     * Node ID
     */
    @Schema(description = "node id")
    private String nodeId;

    /**
     * User name
     */
    @Schema(description = "user name")
    @NotBlank
    private String name;

    /**
     * Password hash
     */
    @Schema(description = "password hash")
    private String passwordHash;

    /**
     * User description
     */
    @Schema(description = "user description")
    private String description;

    /**
     * Role code
     */
    @Schema(description = "role code")
    private String roleCode;

    /**
     * User status
     */
    @Schema(description = "user status")
    private Boolean status;
}