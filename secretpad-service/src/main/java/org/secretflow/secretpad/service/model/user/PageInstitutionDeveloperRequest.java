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

package org.secretflow.secretpad.service.model.user;

import org.secretflow.secretpad.service.model.common.SecretPadPageRequest;

import lombok.Getter;
import lombok.Setter;

/**
 * Page institution developer request for pagination and filtering
 *
 * @author yangfangfan
 * @date 2025/01/15
 */
@Getter
@Setter
public class PageInstitutionDeveloperRequest extends SecretPadPageRequest {

    /**
     * Filter by user name (fuzzy search)
     */
    private String name;

    /**
     * Filter by full name (fuzzy search)
     */
    private String fullName;

    /**
     * Filter by user status (true: enabled, false: disabled)
     */
    private Boolean status;

    /**
     * Filter by role code
     */
    private String roleCode;
}