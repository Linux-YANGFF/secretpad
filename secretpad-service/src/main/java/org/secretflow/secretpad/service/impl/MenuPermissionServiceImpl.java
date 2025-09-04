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

import org.secretflow.secretpad.persistence.entity.SysResourceDO;
import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.persistence.repository.SysResourceRepository;
import org.secretflow.secretpad.persistence.repository.UserAccountsRepository;
import org.secretflow.secretpad.service.MenuPermissionService;
import org.secretflow.secretpad.service.SysResourcesBizService;
import org.secretflow.secretpad.common.enums.PermissionUserTypeEnum;
import org.secretflow.secretpad.common.enums.ResourceTypeEnum;
import org.secretflow.secretpad.common.util.UserContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.*;
import java.util.stream.Collectors;
import org.springframework.util.CollectionUtils;

/**
 * Menu Permission Service Implementation
 *
 * @author yangfangfan
 * @date 2025/01/20
 */
@Service
@Slf4j
public class MenuPermissionServiceImpl implements MenuPermissionService {

    @Autowired
    private SysResourceRepository sysResourceRepository;

    @Autowired
    private SysResourcesBizService sysResourcesBizService;

    @Autowired
    private UserAccountsRepository userAccountsRepository;

    // Cache for menu hierarchy to improve performance
    private volatile Map<String, Set<String>> menuSubPermissionsCache;
    private volatile Map<String, SysResourceDO> resourceCache;

    @Override
    public Set<String> getEffectivePermissions(String userId) {
        // Get user's role code from accounts table
        Optional<AccountsDO> userOpt = userAccountsRepository.findByName(userId);
        if (!userOpt.isPresent()) {
            log.debug("User {} not found", userId);
            return new HashSet<>();
        }
        
        AccountsDO user = userOpt.get();
        
        String roleCode = user.getRoleCode();
        if (roleCode == null) {
            log.debug("User {} has no role code", userId);
            return new HashSet<>();
        }
        
        log.debug("User {} has role code: {}", userId, roleCode);
        
        // Get role's direct API permissions
        Set<String> apiPermissions = sysResourcesBizService.queryResourceCodeByRoleCode(
            roleCode, ResourceTypeEnum.API);
        
        // Get role's direct MENU permissions
        Set<String> menuPermissions = sysResourcesBizService.queryResourceCodeByRoleCode(
            roleCode, ResourceTypeEnum.MENU);
        
        log.debug("Role {} API permissions: {}", roleCode, apiPermissions);
        log.debug("Role {} MENU permissions: {}", roleCode, menuPermissions);
        
        // Combine all direct permissions
        Set<String> directPermissions = new HashSet<>();
        if (!CollectionUtils.isEmpty(apiPermissions)) {
            directPermissions.addAll(apiPermissions);
        }
        if (!CollectionUtils.isEmpty(menuPermissions)) {
            directPermissions.addAll(menuPermissions);
        }
        
        if (CollectionUtils.isEmpty(directPermissions)) {
            log.debug("No direct permissions found for role {}", roleCode);
            return new HashSet<>();
        }

        Set<String> effectivePermissions = new HashSet<>(directPermissions);

        // Expand menu permissions to include sub-permissions
        for (String permission : directPermissions) {
            Set<String> subPermissions = getSubPermissions(permission);
            effectivePermissions.addAll(subPermissions);
        }
        
        log.debug("User {} effective permissions: {}", userId, effectivePermissions);
        return effectivePermissions;
    }

    @Override
    public Set<String> getSubPermissions(String menuCode) {
        initializeCacheIfNeeded();
        return menuSubPermissionsCache.getOrDefault(menuCode, new HashSet<>());
    }

    @Override
    public boolean hasApiPermission(String userId, String apiCode) {
        Set<String> effectivePermissions = getEffectivePermissions(userId);
        
        // Check direct API permission
        if (effectivePermissions.contains(apiCode)) {
            return true;
        }

        // Check if user has parent menu permissions recursively
        initializeCacheIfNeeded();
        return hasParentPermission(apiCode, effectivePermissions);
    }

    /**
     * Recursively check if user has permission through parent hierarchy
     * @param resourceCode the resource code to check
     * @param effectivePermissions user's effective permissions
     * @return true if user has permission through parent hierarchy
     */
    private boolean hasParentPermission(String resourceCode, Set<String> effectivePermissions) {
        SysResourceDO resource = resourceCache.get(resourceCode);
        if (resource == null || resource.getParentId() == null) {
            return false;
        }

        String parentId = resource.getParentId();
        
        // Check if user has direct permission to parent
        if (effectivePermissions.contains(parentId)) {
            return true;
        }

        // Recursively check parent's parent
        return hasParentPermission(parentId, effectivePermissions);
    }

    @Override
    public List<MenuHierarchyVO> getMenuHierarchy() {
        List<SysResourceDO> allResources = sysResourceRepository.findAll();
        
        // Filter menu resources using ResourceTypeEnum
        List<SysResourceDO> menuResources = allResources.stream()
                .filter(resource -> ResourceTypeEnum.MENU.equals(resource.getResourceType()))
                .sorted(Comparator.comparing(SysResourceDO::getResourceCode))
                .collect(Collectors.toList());

        // Build hierarchy tree
        Map<String, MenuHierarchyVO> menuMap = new HashMap<>();
        List<MenuHierarchyVO> rootMenus = new ArrayList<>();

        // Create menu VOs
        for (SysResourceDO resource : menuResources) {
            MenuHierarchyVO menuVO = new MenuHierarchyVO(
                    resource.getResourceCode(),
                    resource.getResourceName(),
                    resource.getParentId()
            );
            menuMap.put(resource.getResourceCode(), menuVO);
        }

        // Build parent-child relationships
        for (MenuHierarchyVO menu : menuMap.values()) {
            if (menu.getParentCode() == null) {
                // Root menu
                rootMenus.add(menu);
            } else {
                // Child menu
                MenuHierarchyVO parent = menuMap.get(menu.getParentCode());
                if (parent != null) {
                    if (parent.getChildren() == null) {
                        parent.setChildren(new ArrayList<>());
                    }
                    parent.getChildren().add(menu);
                }
            }
        }

        return rootMenus;
    }

    /**
     * Initialize cache for menu hierarchy and resource mapping
     */
    private void initializeCacheIfNeeded() {
        if (menuSubPermissionsCache == null || resourceCache == null) {
            synchronized (this) {
                if (menuSubPermissionsCache == null || resourceCache == null) {
                    buildCache();
                }
            }
        }
    }

    /**
     * Build cache for menu sub-permissions and resource mapping
     */
    private void buildCache() {
        List<SysResourceDO> allResources = sysResourceRepository.findAll();
        
        Map<String, Set<String>> tempMenuSubPermissions = new HashMap<>();
        Map<String, SysResourceDO> tempResourceCache = new HashMap<>();

        // Build resource cache
        for (SysResourceDO resource : allResources) {
            tempResourceCache.put(resource.getResourceCode(), resource);
        }

        // Build menu sub-permissions cache
        for (SysResourceDO resource : allResources) {
            String parentId = resource.getParentId();
            if (parentId != null) {
                tempMenuSubPermissions.computeIfAbsent(parentId, k -> new HashSet<>())
                        .add(resource.getResourceCode());
            }
        }

        // For ALL menu permissions, include all descendant permissions
        for (SysResourceDO resource : allResources) {
            if (ResourceTypeEnum.MENU.equals(resource.getResourceType())) {
                Set<String> allDescendants = new HashSet<>();
                collectAllDescendants(resource.getResourceCode(), tempMenuSubPermissions, allDescendants);
                tempMenuSubPermissions.put(resource.getResourceCode(), allDescendants);
            }
        }

        this.menuSubPermissionsCache = tempMenuSubPermissions;
        this.resourceCache = tempResourceCache;
    }

    /**
     * Recursively collect all descendant permissions for a menu
     */
    private void collectAllDescendants(String menuCode, Map<String, Set<String>> menuSubPermissions, Set<String> allDescendants) {
        Set<String> directChildren = menuSubPermissions.get(menuCode);
        if (directChildren != null) {
            for (String child : directChildren) {
                allDescendants.add(child);
                collectAllDescendants(child, menuSubPermissions, allDescendants);
            }
        }
    }

    @Override
    public Object getHierarchicalPermissions(String userId) {
        initializeCacheIfNeeded();
        
        // Get user's effective permissions
        Set<String> effectivePermissions = getEffectivePermissions(userId);
        
        if (CollectionUtils.isEmpty(effectivePermissions)) {
            return new HashMap<>();
        }
        
        Map<String, Object> result = new HashMap<>();
        Set<String> apiOnlyPermissions = new HashSet<>();
        
        // Get all first-level menus from cache
        Set<String> allFirstLevelMenus = new HashSet<>();
        for (SysResourceDO resource : resourceCache.values()) {
            if (ResourceTypeEnum.MENU.equals(resource.getResourceType()) && resource.getParentId() == null) {
                allFirstLevelMenus.add(resource.getResourceCode());
            }
        }
        
        // Process each first-level menu
        for (String firstLevelMenu : allFirstLevelMenus) {
            if (effectivePermissions.contains(firstLevelMenu)) {
                // User has the first-level menu permission directly
                Object menuStructure = buildMenuStructure(firstLevelMenu);
                result.put(firstLevelMenu, menuStructure);
            } else {
                // Check if user has any sub-permissions under this first-level menu
                Set<String> subPermissions = getSubPermissions(firstLevelMenu);
                Set<String> userSubPermissions = subPermissions.stream()
                    .filter(effectivePermissions::contains)
                    .collect(Collectors.toSet());
                
                if (!userSubPermissions.isEmpty()) {
                    // User has some sub-permissions but not the menu permission itself
                    // Check if these are menu permissions or API permissions
                    Set<String> subMenuPermissions = new HashSet<>();
                    Set<String> subApiPermissions = new HashSet<>();
                    
                    for (String subPermission : userSubPermissions) {
                        SysResourceDO subResource = resourceCache.get(subPermission);
                        if (subResource != null) {
                            if (ResourceTypeEnum.MENU.equals(subResource.getResourceType())) {
                                subMenuPermissions.add(subPermission);
                            } else if (ResourceTypeEnum.API.equals(subResource.getResourceType())) {
                                subApiPermissions.add(subPermission);
                            }
                        }
                    }
                    
                    // If user has sub-menu permissions, build partial menu structure
                    if (!subMenuPermissions.isEmpty()) {
                        Map<String, Object> partialMenuStructure = new HashMap<>();
                        for (String subMenu : subMenuPermissions) {
                            partialMenuStructure.put(subMenu, "ALL");
                        }
                        result.put(firstLevelMenu, partialMenuStructure);
                    }
                    
                    // Add API permissions to the API-only list
                    apiOnlyPermissions.addAll(subApiPermissions);
                }
            }
        }
        
        // Add standalone API permissions (not under any menu)
        for (String permission : effectivePermissions) {
            SysResourceDO resource = resourceCache.get(permission);
            if (resource != null && ResourceTypeEnum.API.equals(resource.getResourceType()) && resource.getParentId() == null) {
                apiOnlyPermissions.add(permission);
            }
        }
        
        // Add _apis field if there are API-only permissions
        if (!apiOnlyPermissions.isEmpty()) {
            result.put("_apis", new ArrayList<>(apiOnlyPermissions));
        }
        
        return result;
    }
    
    /**
     * Build menu structure for a first-level menu
     * @param firstLevelMenu the first-level menu code
     * @return menu structure with sub-menus set to "ALL"
     */
    private Object buildMenuStructure(String firstLevelMenu) {
        Set<String> subMenus = new HashSet<>();
        
        // Get all sub-menus under this first-level menu
        for (SysResourceDO resource : resourceCache.values()) {
            if (ResourceTypeEnum.MENU.equals(resource.getResourceType()) && 
                firstLevelMenu.equals(resource.getParentId())) {
                subMenus.add(resource.getResourceCode());
            }
        }
        
        if (subMenus.isEmpty()) {
            // If no sub-menus, return "ALL"
            return "ALL";
        } else {
            // If has sub-menus, return structure with each sub-menu set to "ALL"
            Map<String, Object> menuStructure = new HashMap<>();
            for (String subMenu : subMenus) {
                menuStructure.put(subMenu, "ALL");
            }
            return menuStructure;
        }
    }
    
    private Object processFirstLevelMenuNew(String firstLevelMenu, Set<String> effectivePermissions) {
        // Get all sub-permissions for this first-level menu
        Set<String> allSubPermissions = getSubPermissions(firstLevelMenu);
        
        if (allSubPermissions.isEmpty()) {
            return "ALL";
        }
        
        // Check if user has the first-level menu permission directly
        // If so, they should have ALL sub-permissions according to the design
        if (effectivePermissions.contains(firstLevelMenu)) {
            // User has the first-level menu permission, so they have ALL sub-permissions
            // Find all second-level menus and return them as "ALL"
            Map<String, Object> menuStructure = new HashMap<>();
            
            for (String subPermission : allSubPermissions) {
                SysResourceDO subResource = resourceCache.get(subPermission);
                if (subResource != null && ResourceTypeEnum.MENU.equals(subResource.getResourceType())) {
                    menuStructure.put(subPermission, "ALL");
                }
            }
            
            return menuStructure.isEmpty() ? "ALL" : menuStructure;
        }
        
        // If user doesn't have the first-level menu permission directly,
        // check individual permissions
        
        // Separate second-level menus and direct API permissions
        Set<String> secondLevelMenus = new HashSet<>();
        Set<String> directApiPermissions = new HashSet<>();
        
        for (String subPermission : allSubPermissions) {
            SysResourceDO subResource = resourceCache.get(subPermission);
            if (subResource != null) {
                if (ResourceTypeEnum.MENU.equals(subResource.getResourceType())) {
                    secondLevelMenus.add(subPermission);
                } else if (ResourceTypeEnum.API.equals(subResource.getResourceType()) && 
                          firstLevelMenu.equals(subResource.getParentId())) {
                    directApiPermissions.add(subPermission);
                }
            }
        }
        
        // Check each second-level menu
        Map<String, String> secondLevelMenuStatus = new HashMap<>();
        Set<String> allUserApiPermissions = new HashSet<>();
        
        for (String secondLevelMenu : secondLevelMenus) {
            Set<String> secondLevelApiPermissions = getSubPermissions(secondLevelMenu);
            Set<String> userSecondLevelApiPermissions = secondLevelApiPermissions.stream()
                .filter(effectivePermissions::contains)
                .collect(Collectors.toSet());
            
            if (userSecondLevelApiPermissions.size() == secondLevelApiPermissions.size() && !secondLevelApiPermissions.isEmpty()) {
                // User has all permissions for this second-level menu
                secondLevelMenuStatus.put(secondLevelMenu, "ALL");
            } else if (!userSecondLevelApiPermissions.isEmpty()) {
                // User has partial permissions for this second-level menu
                allUserApiPermissions.addAll(userSecondLevelApiPermissions);
            }
        }
        
        // Add direct API permissions under first-level menu
        Set<String> userDirectApiPermissions = directApiPermissions.stream()
            .filter(effectivePermissions::contains)
            .collect(Collectors.toSet());
        allUserApiPermissions.addAll(userDirectApiPermissions);
        
        // Apply the logic:
        // 1. If user has ALL permissions for all second-level menus, return menu structure with ALL
        // 2. If user has partial permissions, return _apis only
        // 3. If user has ALL permissions for some second-level menus but not others, return only the ALL ones
        
        boolean hasAllSecondLevelMenus = secondLevelMenus.size() > 0 && 
            secondLevelMenuStatus.size() == secondLevelMenus.size();
        
        if (hasAllSecondLevelMenus) {
            // Case 1: User has all permissions for all second-level menus
            Map<String, Object> menuStructure = new HashMap<>();
            for (Map.Entry<String, String> entry : secondLevelMenuStatus.entrySet()) {
                menuStructure.put(entry.getKey(), entry.getValue());
            }
            return menuStructure;
        } else if (secondLevelMenuStatus.isEmpty()) {
            // Case 2: User has only partial permissions, return _apis
            if (!allUserApiPermissions.isEmpty()) {
                Map<String, Object> apiResult = new HashMap<>();
                apiResult.put("_apis", allUserApiPermissions);
                return apiResult;
            }
            return null;
        } else {
            // Case 3: User has ALL permissions for some second-level menus but not others
            Map<String, Object> menuStructure = new HashMap<>();
            for (Map.Entry<String, String> entry : secondLevelMenuStatus.entrySet()) {
                menuStructure.put(entry.getKey(), entry.getValue());
            }
            return menuStructure;
        }
    }
    
    private void processSecondLevelMenu(String secondLevelMenu, Set<String> effectivePermissions, Map<String, Object> parentMenuStructure) {
        // Get all API permissions under this second-level menu
        Set<String> apiPermissions = getSubPermissions(secondLevelMenu);
        
        if (apiPermissions.isEmpty()) {
            parentMenuStructure.put(secondLevelMenu, "ALL");
            return;
        }
        
        // Filter API permissions that user actually has
        Set<String> userApiPermissions = apiPermissions.stream()
            .filter(effectivePermissions::contains)
            .collect(Collectors.toSet());
        
        if (!userApiPermissions.isEmpty()) {
            // Always show specific API permissions instead of "ALL"
            parentMenuStructure.put(secondLevelMenu, userApiPermissions);
        }
    }

    /**
     * Clear cache - useful for testing or when resources are updated
     */
    public void clearCache() {
        this.menuSubPermissionsCache = null;
        this.resourceCache = null;
    }
}