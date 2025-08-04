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

package org.secretflow.secretpad.service.auth.impl;

import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.constant.role.RoleCodeConstants;
import org.secretflow.secretpad.common.enums.ApiOperationTypeEnum;
import org.secretflow.secretpad.common.enums.PermissionOperationTypeEnum;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.service.MenuPermissionService;
import org.secretflow.secretpad.service.RolePermissionService;
import org.secretflow.secretpad.service.auth.ApiResourceAuth;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Unified API Resource Authorization Implementation
 * Supports hierarchical permission checking with menu inheritance
 * This is the default and only implementation for API resource authorization
 *
 * @author secretpad
 * @date 2023/12/01
 */
@Service
public class ApiResourceAuthImpl implements ApiResourceAuth {

    @Autowired
    private MenuPermissionService menuPermissionService;
    
    @Autowired
    private RolePermissionService rolePermissionService;

    @Override
    public boolean check(String resourceCode) {
        String username = UserContext.getUser().getName();
        
        // Check if user has ALL_INTERFACE_RESOURCE permission (super admin)
        if (UserContext.getUser().containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE)) {
            return true;
        }
        
        // Check if user has ALL_INTERFACE_RESOURCE_INSTITUTION permission (institution admin)
        if (UserContext.getUser().containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_INSTITUTION)) {
            // Institution admin has all permissions except creating/deleting same-level admins
            if (isAdminManagementResource(resourceCode)) {
                return false;
            }
            return true;
        }
        
        // Check if user has ALL_INTERFACE_RESOURCE_READ permission (read-only admin)
        if (UserContext.getUser().containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_READ)) {
            // Read-only admin can access all resources but with read-only operations
            return true;
        }
        
        // Check direct resource permission first
        if (UserContext.getUser().containInterfaceResource(resourceCode)) {
            return true;
        }
        
        // Use hierarchical permission checking
        return menuPermissionService.hasApiPermission(username, resourceCode);
    }

    @Override
    public boolean checkOperationType(String resourceCode, ApiOperationTypeEnum operationType) {
        // First check basic resource permission
        if (!check(resourceCode)) {
            return false;
        }
        
        // Users with ALL_INTERFACE_RESOURCE permission have all operation permissions (super admin)
        if (UserContext.getUser().containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE)) {
            return true;
        }
        
        // Users with ALL_INTERFACE_RESOURCE_INSTITUTION permission (institution admin)
        if (UserContext.getUser().containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_INSTITUTION)) {
            // Institution admin has all operation permissions except admin management
            if (isAdminManagementResource(resourceCode)) {
                return false;
            }
            return true;
        }
        
        // Users with ALL_INTERFACE_RESOURCE_READ permission (read-only admin)
        if (UserContext.getUser().containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_READ)) {
            // Read-only admin can only perform read operations
            return operationType == ApiOperationTypeEnum.read;
        }
        
        // Get user's permission operation type based on role
        PermissionOperationTypeEnum userPermissionType = getUserPermissionOperationType();
        
        // Check if user's permission allows this operation type
        return userPermissionType.allowsOperation(operationType);
    }
    
    /**
     * Get user's permission operation type based on role and deployment mode
     * 
     * @return permission operation type
     */
    private PermissionOperationTypeEnum getUserPermissionOperationType() {
        String userName = UserContext.getUser().getName();
        return rolePermissionService.getUserPermissionOperationType(userName);
    }

    /**
     * Check if the resource is related to admin management
     * Institution admin cannot create/delete same-level admins
     * 
     * @param resourceCode resource code
     * @return true if it's admin management resource
     */
    private boolean isAdminManagementResource(String resourceCode) {
        if (resourceCode == null) {
            return false;
        }
        
        // User creation operations
        if (ApiResourceCodeConstants.USER_CREATE.equals(resourceCode) ||
            ApiResourceCodeConstants.REMOTE_USER_CREATE.equals(resourceCode) ||
            ApiResourceCodeConstants.NODE_USER_CREATE.equals(resourceCode)) {
            return true;
        }
        
        // Admin and role management related resources
        return resourceCode.contains("ADMIN_MANAGE") || resourceCode.contains("ROLE_MANAGE");
    }
}