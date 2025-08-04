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
 * Permission operation type enum
 * Used to define the types of operations that a user role can perform
 *
 * @author yangfangfan
 * @date 2025/07/30
 */
public enum PermissionOperationTypeEnum {
    
    /**
     * Read-only permission - can only perform read operations such as query, get, etc.
     */
    READ_ONLY("read_only", "Read-only permission"),
    
    /**
     * Read-write permission - can perform all read and write operations
     */
    READ_WRITE("read_write", "Read-write permission"),
    
    /**
     * All permission - includes all operation permissions (compatible with existing systems)
     */
    ALL("all", "All permission");
    
    private final String code;
    private final String description;
    
    PermissionOperationTypeEnum(String code, String description) {
        this.code = code;
        this.description = description;
    }
    
    public String getCode() {
        return code;
    }
    
    public String getDescription() {
        return description;
    }
    
    /**
     * Check if the permission allows the specified API operation type
     * 
     * @param apiOperationType API operation type
     * @return true if allowed, false otherwise
     */
    public boolean allowsOperation(ApiOperationTypeEnum apiOperationType) {
        switch (this) {
            case READ_ONLY:
                return apiOperationType == ApiOperationTypeEnum.read;
            case READ_WRITE:
            case ALL:
                return true;
            default:
                return false;
        }
    }
}