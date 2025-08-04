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

package org.secretflow.secretpad.common.enums;

/**
 * API operation type enum
 * Used to distinguish read and write permissions of APIs
 *
 * @author yangfangfan
 * @date 2025/07/30
 */
public enum ApiOperationTypeEnum {
    
    /**
     * Read operation - query, get data, etc. that does not modify system state
     */
    read("READ", "Read operation"),
    
    /**
     * Write operation - create, update, delete, etc. that modifies system state
     */
    write("write", "Write operation");
    
    private final String code;
    private final String description;
    
    ApiOperationTypeEnum(String code, String description) {
        this.code = code;
        this.description = description;
    }
    
    public String getCode() {
        return code;
    }
    
    public String getDescription() {
        return description;
    }
}