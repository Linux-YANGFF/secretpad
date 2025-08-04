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

package org.secretflow.secretpad.service;

import org.secretflow.secretpad.common.enums.PermissionOperationTypeEnum;

import java.util.List;
import java.util.Set;

/**
 * Role permission service interface
 * Used to manage the mapping relationship between user roles and permission operation types
 * Includes both individual and batch operations
 *
 * @author yangfangfan
 * @date 2025/07/30
 */
public interface RolePermissionService {
    
    /**
     * Get the permission operation type of a user
     * 
     * @param userId User ID
     * @return Permission operation type
     */
    PermissionOperationTypeEnum getUserPermissionOperationType(String userId);
    
    /**
     * Check if the user is a read-only user
     * 
     * @param userId User ID
     * @return Whether the user is a read-only user
     */
    boolean isReadOnlyUser(String userId);
    
    /**
     * Set the permission operation type of a user
     * 
     * @param userId User ID
     * @param operationType Permission operation type
     */
    void setUserPermissionOperationType(String userId, PermissionOperationTypeEnum operationType);
    
    // Batch operations
    
    /**
     * Assign predefined role template permissions to a role
     *
     * @param roleCode role code
     * @param templateName template name (e.g., "MODELING_ENGINEER", "DATA_ANALYST")
     */
    void assignRoleTemplate(String roleCode, String templateName);

    /**
     * Batch assign permissions to a role
     *
     * @param roleCode role code
     * @param resourceCodes list of resource codes to assign
     */
    void batchAssignPermissions(String roleCode, List<String> resourceCodes);

    /**
     * Batch remove permissions from a role
     *
     * @param roleCode role code
     * @param resourceCodes list of resource codes to remove
     */
    void batchRemovePermissions(String roleCode, List<String> resourceCodes);

    /**
     * Get all permissions associated with a menu
     *
     * @param menuCode menu code
     * @return set of permission codes
     */
    Set<String> getMenuPermissions(String menuCode);

    /**
     * Assign all permissions of a menu to a role
     *
     * @param roleCode role code
     * @param menuCode menu code
     */
    void assignMenuPermissions(String roleCode, String menuCode);

    /**
     * Remove all permissions of a menu from a role
     *
     * @param roleCode role code
     * @param menuCode menu code
     */
    void removeMenuPermissions(String roleCode, String menuCode);

    /**
     * Get list of available role templates
     *
     * @return list of template names
     */
    List<String> getAvailableTemplates();

    /**
     * Get permissions included in a role template
     *
     * @param templateName template name
     * @return set of permission codes
     */
    Set<String> getTemplatePermissions(String templateName);
}