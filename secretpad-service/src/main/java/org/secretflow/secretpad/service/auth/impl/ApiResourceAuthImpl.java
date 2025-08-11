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
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.service.MenuPermissionService;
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

    @Override
    public boolean check(String resourceCode) {
        String username = UserContext.getUser().getName();
        
        // Check if user has ALL_INTERFACE_RESOURCE permission (super admin)
        if (UserContext.getUser().containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE)) {
            return true;
        }
        
        // Check if user has ALL_INTERFACE_RESOURCE_INSTITUTION permission (institution admin)
        if (UserContext.getUser().containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_INSTITUTION)) {
            return true;
        }
        
        // Check direct resource permission first
        if (UserContext.getUser().containInterfaceResource(resourceCode)) {
            return true;
        }
        
        // Use hierarchical permission checking
        return menuPermissionService.hasApiPermission(username, resourceCode);
    }


}