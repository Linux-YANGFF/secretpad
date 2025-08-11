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
 * User update request
 *
 * @author yang
 * @date 2025/08/6
 */
@Setter
@Getter
@ToString
public class UserUpdateRequest {
    /**
     * User name
     */
    @Schema(description = "user name")
    @NotBlank
    private String name;

    /**
     * User role code
     */
    @Schema(description = "user role code")
    private String roleCode;

    /**
     * User description
     */
    @Schema(description = "user description")
    private String description;

    /**
     * User status
     */
    @Schema(description = "user status")
    private Boolean status;

    /**
     * User password hash
     */
    @Schema(description = "user password hash")
    private String passwordHash;
}