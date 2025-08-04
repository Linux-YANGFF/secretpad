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

package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.service.MenuPermissionService;
import org.secretflow.secretpad.service.RolePermissionService;

import org.secretflow.secretpad.common.dto.SecretPadResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * Hierarchical Permission Management Controller
 * Provides APIs for hierarchical permission management
 *
 * @author secretpad
 * @date 2023/12/01
 */
@Slf4j
@RestController
@RequestMapping("/api/v1alpha1/hierarchical-permission")
@RequiredArgsConstructor
@Tag(name = "HierarchicalPermissionController")
public class HierarchicalPermissionController {

    private final MenuPermissionService menuPermissionService;
    private final RolePermissionService rolePermissionService;

    /**
     * Get menu hierarchy for current user
     *
     * @return menu hierarchy tree
     */
    @ResponseBody
    @PostMapping("/menu/hierarchy")
    @Operation(summary = "Get menu hierarchy")
    @ApiResource(code = ApiResourceCodeConstants.MENU_HOME)
    public SecretPadResponse<List<MenuPermissionService.MenuHierarchyVO>> getMenuHierarchy() {
        return SecretPadResponse.success(menuPermissionService.getMenuHierarchy());
    }

    /**
     * Get effective permissions for a user
     *
     * @param username username
     * @return effective permissions including inherited ones
     */
    @ResponseBody
    @PostMapping("/user/effective-permissions")
    @Operation(summary = "Get user effective permissions")
    @ApiResource(code = ApiResourceCodeConstants.USER_GET)
    public SecretPadResponse<Set<String>> getEffectivePermissions(@RequestParam String username) {
        return SecretPadResponse.success(menuPermissionService.getEffectivePermissions(username));
    }

    /**
     * Get sub-permissions for a menu
     *
     * @param menuCode menu code
     * @return sub-permissions
     */
    @ResponseBody
    @PostMapping("/menu/sub-permissions")
    @Operation(summary = "Get menu sub-permissions")
    @ApiResource(code = ApiResourceCodeConstants.MENU_HOME)
    public SecretPadResponse<Set<String>> getSubPermissions(@RequestParam String menuCode) {
        return SecretPadResponse.success(menuPermissionService.getSubPermissions(menuCode));
    }

    /**
     * Get available role templates
     *
     * @return available role templates
     */
    @ResponseBody
    @PostMapping("/role/templates")
    @Operation(summary = "Get available role templates")
    @ApiResource(code = ApiResourceCodeConstants.USER_GET)
    public SecretPadResponse<List<String>> getAvailableTemplates() {
        return SecretPadResponse.success(rolePermissionService.getAvailableTemplates());
    }

    /**
     * Get permissions for a role template
     *
     * @param templateName template name
     * @return template permissions
     */
    @ResponseBody
    @PostMapping("/role/template-permissions")
    @Operation(summary = "Get role template permissions")
    @ApiResource(code = ApiResourceCodeConstants.USER_GET)
    public SecretPadResponse<Set<String>> getTemplatePermissions(@RequestParam String templateName) {
        return SecretPadResponse.success(rolePermissionService.getTemplatePermissions(templateName));
    }

    /**
     * Assign role template to user
     *
     * @param request assign role template request
     * @return success response
     */
    @ResponseBody
    @PostMapping("/role/assign-template")
    @Operation(summary = "Assign role template to user")
    @ApiResource(code = ApiResourceCodeConstants.USER_CREATE)
    public SecretPadResponse<Void> assignRoleTemplate(@Valid @RequestBody AssignRoleTemplateRequest request) {
        rolePermissionService.assignRoleTemplate(request.getUserId(), request.getTemplateName());
        return SecretPadResponse.success();
    }

    /**
     * Batch assign permissions to user
     *
     * @param request batch assign permissions request
     * @return success response
     */
    @ResponseBody
    @PostMapping("/permission/batch-assign")
    @Operation(summary = "Batch assign permissions to user")
    @ApiResource(code = ApiResourceCodeConstants.USER_CREATE)
    public SecretPadResponse<Void> batchAssignPermissions(@Valid @RequestBody BatchAssignPermissionsRequest request) {
        rolePermissionService.batchAssignPermissions(request.getUserId(), new ArrayList<>(request.getPermissions()));
        return SecretPadResponse.success();
    }

    /**
     * Batch remove permissions from user
     *
     * @param request batch remove permissions request
     * @return success response
     */
    @ResponseBody
    @PostMapping("/permission/batch-remove")
    @Operation(summary = "Batch remove permissions from user")
    @ApiResource(code = ApiResourceCodeConstants.USER_DELETE)
    public SecretPadResponse<Void> batchRemovePermissions(@Valid @RequestBody BatchRemovePermissionsRequest request) {
        rolePermissionService.batchRemovePermissions(request.getUserId(), new ArrayList<>(request.getPermissions()));
        return SecretPadResponse.success();
    }

    /**
     * Get menu permissions for user
     *
     * @param userId user ID
     * @return menu permissions
     */
    @ResponseBody
    @PostMapping("/menu/user-permissions")
    @Operation(summary = "Get user menu permissions")
    @ApiResource(code = ApiResourceCodeConstants.USER_GET)
    public SecretPadResponse<Set<String>> getMenuPermissions(@RequestParam String menuCode) {
        return SecretPadResponse.success(rolePermissionService.getMenuPermissions(menuCode));
    }

    /**
     * Assign menu permissions to user
     *
     * @param request assign menu permissions request
     * @return success response
     */
    @ResponseBody
    @PostMapping("/menu/assign-permissions")
    @Operation(summary = "Assign menu permissions to user")
    @ApiResource(code = ApiResourceCodeConstants.USER_CREATE)
    public SecretPadResponse<Void> assignMenuPermissions(@Valid @RequestBody AssignMenuPermissionsRequest request) {
        rolePermissionService.assignMenuPermissions(request.getUserId(), request.getMenuCode());
        return SecretPadResponse.success();
    }

    /**
     * Remove menu permissions from user
     *
     * @param request remove menu permissions request
     * @return success response
     */
    @ResponseBody
    @PostMapping("/menu/remove-permissions")
    @Operation(summary = "Remove menu permissions from user")
    @ApiResource(code = ApiResourceCodeConstants.USER_DELETE)
    public SecretPadResponse<Void> removeMenuPermissions(@Valid @RequestBody RemoveMenuPermissionsRequest request) {
        rolePermissionService.removeMenuPermissions(request.getUserId(), request.getMenuCode());
        return SecretPadResponse.success();
    }

    // Request DTOs
    public static class AssignRoleTemplateRequest {
        private String userId;
        private String templateName;
        
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        public String getTemplateName() { return templateName; }
        public void setTemplateName(String templateName) { this.templateName = templateName; }
    }

    public static class BatchAssignPermissionsRequest {
        private String userId;
        private Set<String> permissions;
        
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        public Set<String> getPermissions() { return permissions; }
        public void setPermissions(Set<String> permissions) { this.permissions = permissions; }
    }

    public static class BatchRemovePermissionsRequest {
        private String userId;
        private Set<String> permissions;
        
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        public Set<String> getPermissions() { return permissions; }
        public void setPermissions(Set<String> permissions) { this.permissions = permissions; }
    }

    public static class AssignMenuPermissionsRequest {
        private String userId;
        private String menuCode;
        
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        public String getMenuCode() { return menuCode; }
        public void setMenuCode(String menuCode) { this.menuCode = menuCode; }
    }

    public static class RemoveMenuPermissionsRequest {
        private String userId;
        private String menuCode;
        
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        public String getMenuCode() { return menuCode; }
        public void setMenuCode(String menuCode) { this.menuCode = menuCode; }
    }
}