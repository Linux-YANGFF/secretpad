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

package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.persistence.entity.SysRoleResourceRelDO;
import org.secretflow.secretpad.persistence.entity.SysUserPermissionRelDO;
import org.secretflow.secretpad.persistence.repository.SysRoleResourceRelRepository;
import org.secretflow.secretpad.persistence.repository.SysUserPermissionRelRepository;
import org.secretflow.secretpad.service.MenuPermissionService;
import org.secretflow.secretpad.service.RolePermissionService;
import org.secretflow.secretpad.common.enums.PermissionOperationTypeEnum;
import org.secretflow.secretpad.common.util.UserContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Role permission service implementation class
 * Based on the existing sys_user_permission_rel table to implement user role permission management
 *
 * @author yangfangfan
 * @date 2025/07/30
 */
@Service
public class RolePermissionServiceImpl implements RolePermissionService {
    
    @Autowired
    private SysUserPermissionRelRepository userPermissionRelRepository;
    
    @Autowired
    private SysRoleResourceRelRepository roleResourceRelRepository;
    
    @Autowired
    private MenuPermissionService menuPermissionService;
    
    // Predefined role templates
    private static final Map<String, Set<String>> ROLE_TEMPLATES = new HashMap<>();

    static {
        // Modeling Engineer Template - focused on federated modeling
        ROLE_TEMPLATES.put("MODELING_ENGINEER", Set.of(
            ApiResourceCodeConstants.MENU_PROJECT_CENTER,
            ApiResourceCodeConstants.MENU_FEDERATED_MODELING,
            ApiResourceCodeConstants.GRAPH_CREATE,
            ApiResourceCodeConstants.GRAPH_DELETE,
            ApiResourceCodeConstants.GRAPH_UPDATE,
            ApiResourceCodeConstants.GRAPH_DETAIL,
            ApiResourceCodeConstants.GRAPH_NODE_OUTPUT,
            ApiResourceCodeConstants.GRAPH_START,
            ApiResourceCodeConstants.GRAPH_STOP,
            ApiResourceCodeConstants.PRJ_CREATE,
            ApiResourceCodeConstants.PRJ_UPDATE,
            ApiResourceCodeConstants.PRJ_ARCHIVE
        ));

        // Data Analyst Template - focused on data management
        ROLE_TEMPLATES.put("DATA_ANALYST", Set.of(
            ApiResourceCodeConstants.MENU_DATA_MANAGEMENT,
            ApiResourceCodeConstants.MENU_MY_DATA,
            ApiResourceCodeConstants.MENU_EXTERNAL_DATA,
            ApiResourceCodeConstants.DATA_CREATE,
            ApiResourceCodeConstants.DATATABLE_DELETE,
            ApiResourceCodeConstants.DATATABLE_CREATE,
            ApiResourceCodeConstants.DATATABLE_GET,
            ApiResourceCodeConstants.DATATABLE_LIST,
            ApiResourceCodeConstants.DATA_UPLOAD
        ));

        // Project Manager Template - project and collaboration management
        ROLE_TEMPLATES.put("PROJECT_MANAGER", Set.of(
            ApiResourceCodeConstants.MENU_PROJECT_CENTER,
            ApiResourceCodeConstants.MENU_COOPERATION_NODE,
            ApiResourceCodeConstants.MENU_MESSAGE_CENTER,
            ApiResourceCodeConstants.PRJ_CREATE,
            ApiResourceCodeConstants.PRJ_UPDATE,
            ApiResourceCodeConstants.PRJ_DELETE,
            ApiResourceCodeConstants.PRJ_ARCHIVE,
            ApiResourceCodeConstants.NODE_CREATE,
            ApiResourceCodeConstants.NODE_UPDATE,
            ApiResourceCodeConstants.NODE_DELETE,
            ApiResourceCodeConstants.APPROVAL_CREATE,
            ApiResourceCodeConstants.APPROVAL_STATUS
        ));

        // System Monitor Template - system monitoring and logs
        ROLE_TEMPLATES.put("SYSTEM_MONITOR", Set.of(
            ApiResourceCodeConstants.MENU_LOG_CENTER,
            ApiResourceCodeConstants.SYSTEM_METRICS_CURRENT,
            ApiResourceCodeConstants.SYSTEM_METRICS_HISTORY,
            ApiResourceCodeConstants.GRAPH_NODE_LOGS,
            ApiResourceCodeConstants.FI_JOB_LOGS,
            ApiResourceCodeConstants.FI_JOB_DETAIL_LOGS,
            ApiResourceCodeConstants.PSI_JOB_DETAIL_LOGS
        ));
    }
    
    /**
     * Read-only role code collection
     * These roles can only perform read operations
     */
    private static final Set<String> READ_ONLY_ROLES = Set.of(
        "READ_ONLY_ADMIN"
    );
    
    /**
     * Read-write role code collection
     * These roles have read and write permissions, including various administrators and professional roles
     */
    private static final Set<String> READ_WRITE_ROLES = Set.of(
        // Super administrator (usually excluded at the upper layer, but defined here for consistency)
        "ADMIN",             // Super administrator
        "INSTITUTION_ADMIN", // Institution administrator
        
        // Functional administrator (has read and write permissions)
        "DATA_ADMIN",        // Data administrator
        
        // Node administrator (has read and write permissions)
        "EDGE_NODE",         // Edge node administrator
        "EDGE_USER",         // Edge user administrator
        "P2P_NODE",          // P2P node administrator
        
        // Professional role (has read and write permissions)
        "MODELING_ENGINEER"  // Modeling engineer
    );
    
    /**
     * Get the permission operation type of a user
     * 
     * @param userName User name
     * @return Permission operation type
     */
    @Override
    public PermissionOperationTypeEnum getUserPermissionOperationType(String userName) {
        // Directly use roleCode from UserContext instead of querying sys_user_permission_rel
        String roleCode = UserContext.getUser().getRoleCode();
        
        if (roleCode == null || roleCode.isEmpty()) {
            // If there is no role code, default to read-write permissions (backward compatibility)
            return PermissionOperationTypeEnum.READ_WRITE;
        }
        
        // Permission judgment logic:
        // 1. If it's a read-write role, return read-write permissions
        if (READ_WRITE_ROLES.contains(roleCode)) {
            return PermissionOperationTypeEnum.READ_WRITE;
        }
        
        // 2. If it's a read-only role, return read-only permissions
        if (READ_ONLY_ROLES.contains(roleCode)) {
            return PermissionOperationTypeEnum.READ_ONLY;
        }
        
        // 3. If there are no explicit role definitions, default to read-write permissions (backward compatibility)
        return PermissionOperationTypeEnum.READ_WRITE;
    }
    
    @Override
    public boolean isReadOnlyUser(String userId) {
        return getUserPermissionOperationType(userId) == PermissionOperationTypeEnum.READ_ONLY;
    }
    
    @Override
    public void setUserPermissionOperationType(String userId, PermissionOperationTypeEnum operationType) {
        // This method can be used to dynamically set the user's permission type
        // The actual implementation may require modifying the role assignments in the database
        // This is not implemented here because the permission type is mainly controlled by roles
        // TODO: Implement dynamic permission type setting
        throw new UnsupportedOperationException("Dynamic permission type setting is not implemented yet");
    }
    
    /**
     * Check if the user has a read-only role
     * 
     * @param userRoles User role collection
     * @return Whether the user has a read-only role
     */
    private boolean hasReadOnlyRole(Set<String> userRoles) {
        return userRoles.stream().anyMatch(READ_ONLY_ROLES::contains);
    }
    
    /**
     * Check if the user has a read-write role
     * 
     * @param userRoles User role collection
     * @return Whether the user has a read-write role
     */
    private boolean hasReadWriteRole(Set<String> userRoles) {
        return userRoles.stream().anyMatch(READ_WRITE_ROLES::contains);
    }
    
    // Batch operations implementation
    
    @Override
    @Transactional
    public void assignRoleTemplate(String roleCode, String templateName) {
        Set<String> templatePermissions = ROLE_TEMPLATES.get(templateName);
        if (CollectionUtils.isEmpty(templatePermissions)) {
            throw new IllegalArgumentException("Unknown role template: " + templateName);
        }

        batchAssignPermissions(roleCode, new ArrayList<>(templatePermissions));
    }

    @Override
    @Transactional
    public void batchAssignPermissions(String roleCode, List<String> resourceCodes) {
        if (CollectionUtils.isEmpty(resourceCodes)) {
            return;
        }

        List<SysRoleResourceRelDO> roleResourceRels = new ArrayList<>();
        for (String resourceCode : resourceCodes) {
            SysRoleResourceRelDO rel = new SysRoleResourceRelDO();
            SysRoleResourceRelDO.UPK upk = new SysRoleResourceRelDO.UPK();
            upk.setRoleCode(roleCode);
            upk.setResourceCode(resourceCode);
            rel.setUpk(upk);
            roleResourceRels.add(rel);
        }

        roleResourceRelRepository.saveAll(roleResourceRels);
    }

    @Override
    @Transactional
    public void batchRemovePermissions(String roleCode, List<String> resourceCodes) {
        if (CollectionUtils.isEmpty(resourceCodes)) {
            return;
        }

        for (String resourceCode : resourceCodes) {
            SysRoleResourceRelDO.UPK upk = new SysRoleResourceRelDO.UPK();
            upk.setRoleCode(roleCode);
            upk.setResourceCode(resourceCode);
            roleResourceRelRepository.deleteById(upk);
        }
    }

    @Override
    public Set<String> getMenuPermissions(String menuCode) {
        return menuPermissionService.getSubPermissions(menuCode);
    }

    @Override
    @Transactional
    public void assignMenuPermissions(String roleCode, String menuCode) {
        Set<String> menuPermissions = getMenuPermissions(menuCode);
        if (!CollectionUtils.isEmpty(menuPermissions)) {
            batchAssignPermissions(roleCode, new ArrayList<>(menuPermissions));
        }
    }

    @Override
    @Transactional
    public void removeMenuPermissions(String roleCode, String menuCode) {
        Set<String> menuPermissions = getMenuPermissions(menuCode);
        if (!CollectionUtils.isEmpty(menuPermissions)) {
            batchRemovePermissions(roleCode, new ArrayList<>(menuPermissions));
        }
    }

    @Override
    public List<String> getAvailableTemplates() {
        return new ArrayList<>(ROLE_TEMPLATES.keySet());
    }

    @Override
    public Set<String> getTemplatePermissions(String templateName) {
        Set<String> permissions = ROLE_TEMPLATES.get(templateName);
        return permissions != null ? new HashSet<>(permissions) : new HashSet<>();
    }
}