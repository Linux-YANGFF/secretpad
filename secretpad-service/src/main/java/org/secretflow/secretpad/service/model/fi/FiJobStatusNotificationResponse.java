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
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * FI job status notification response
 *
 * @author yangfangfan
 * @date 2025/09/09
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "FI job status notification response")
public class FiJobStatusNotificationResponse {

    @Schema(description = "Success flag")
    private boolean success;

    @Schema(description = "Response message")
    private String message;

    public static FiJobStatusNotificationResponse success() {
        return new FiJobStatusNotificationResponse(true, "Status notification received successfully");
    }

    public static FiJobStatusNotificationResponse error(String message) {
        return new FiJobStatusNotificationResponse(false, message);
    }
}