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

import java.util.List;
import java.util.Set;

/**
 * Menu Permission Service for hierarchical permission management
 *
 * @author yangfangfan
 * @date 2025/01/20
 */
public interface MenuPermissionService {

    /**
     * Get effective permissions for a user including inherited permissions
     * This method will expand menu permissions to include all sub-permissions
     *
     * @param userId user ID
     * @return set of effective permission codes
     */
    Set<String> getEffectivePermissions(String userId);

    /**
     * Get all sub-permissions for a given menu permission
     * For first-level menu: returns all second-level menus and API permissions
     * For second-level menu: returns all API permissions
     *
     * @param menuCode menu permission code
     * @return set of sub-permission codes
     */
    Set<String> getSubPermissions(String menuCode);

    /**
     * Check if a user has permission to access a specific API
     * This method checks in the following order:
     * 1. Direct API permission
     * 2. Second-level menu permission
     * 3. First-level menu permission
     *
     * @param userId user ID
     * @param apiCode API permission code
     * @return true if user has permission
     */
    boolean hasApiPermission(String userId, String apiCode);

    /**
     * Get menu hierarchy tree
     *
     * @return list of menu hierarchy with parent-child relationships
     */
    List<MenuHierarchyVO> getMenuHierarchy();

    /**
     * Get hierarchical permissions structure for a user
     * Returns permissions organized by menu hierarchy for frontend consumption
     *
     * @param userId user ID
     * @return hierarchical permission structure as Object (Map/String)
     */
    Object getHierarchicalPermissions(String userId);

    /**
     * Menu hierarchy value object
     */
    class MenuHierarchyVO {
        private String code;
        private String name;
        private String parentCode;
        private List<MenuHierarchyVO> children;

        // Constructors
        public MenuHierarchyVO() {}

        public MenuHierarchyVO(String code, String name, String parentCode) {
            this.code = code;
            this.name = name;
            this.parentCode = parentCode;
        }

        // Getters and Setters
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public String getParentCode() { return parentCode; }
        public void setParentCode(String parentCode) { this.parentCode = parentCode; }

        public List<MenuHierarchyVO> getChildren() { return children; }
        public void setChildren(List<MenuHierarchyVO> children) { this.children = children; }
    }
}