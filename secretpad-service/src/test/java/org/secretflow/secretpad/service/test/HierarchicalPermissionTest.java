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

package org.secretflow.secretpad.service.test;

import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.service.MenuPermissionService;
import org.secretflow.secretpad.service.auth.impl.ApiResourceAuthImpl;
import org.secretflow.secretpad.service.impl.MenuPermissionServiceImpl;
import org.secretflow.secretpad.persistence.repository.SysResourceRepository;
import org.secretflow.secretpad.service.SysResourcesBizService;
import org.secretflow.secretpad.service.RolePermissionService;
import org.secretflow.secretpad.persistence.entity.SysResourceDO;
import org.secretflow.secretpad.common.enums.ResourceTypeEnum;
import org.secretflow.secretpad.common.enums.PermissionUserTypeEnum;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Test for Hierarchical Permission System
 * Validates that users with parent menu permissions can access child API permissions
 *
 * @author secretpad
 * @date 2023/12/01
 */
@SpringBootTest
public class HierarchicalPermissionTest {

    @Mock
    private SysResourceRepository sysResourceRepository;
    
    @Mock
    private SysResourcesBizService sysResourcesBizService;
    
    @Mock
    private RolePermissionService rolePermissionService;
    
    private MenuPermissionService menuPermissionService;
    private ApiResourceAuthImpl apiResourceAuth;
    
    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        
        // Create service instances
        menuPermissionService = new MenuPermissionServiceImpl();
        // Note: In real implementation, dependencies would be injected via @Autowired
        // For testing, we use reflection to set the dependencies
        try {
            java.lang.reflect.Field sysResourceRepositoryField = MenuPermissionServiceImpl.class.getDeclaredField("sysResourceRepository");
            sysResourceRepositoryField.setAccessible(true);
            sysResourceRepositoryField.set(menuPermissionService, sysResourceRepository);
            
            java.lang.reflect.Field sysResourcesBizServiceField = MenuPermissionServiceImpl.class.getDeclaredField("sysResourcesBizService");
            sysResourcesBizServiceField.setAccessible(true);
            sysResourcesBizServiceField.set(menuPermissionService, sysResourcesBizService);
        } catch (Exception e) {
            throw new RuntimeException("Failed to set dependencies", e);
        }
        
        apiResourceAuth = new ApiResourceAuthImpl();
        // Note: In real implementation, these would be injected via @Autowired
        // For testing, we need to manually set the dependencies
    }
    
    @Test
    void testProjectCenterPermissionCanAccessPsiJobCreate() {
        // Setup test data
        String userId = "testUser";
        String apiCode = ApiResourceCodeConstants.PSI_JOB_CREATE;
        
        // Mock user has MENU_PROJECT_CENTER permission
        Set<String> userPermissions = new HashSet<>();
        userPermissions.add("MENU_PROJECT_CENTER");
        
        when(sysResourcesBizService.queryResourceCodeByUsername(
            PermissionUserTypeEnum.USER, ResourceTypeEnum.API, userId))
            .thenReturn(userPermissions);
        
        // Mock resource hierarchy data
        List<SysResourceDO> allResources = createMockResourceHierarchy();
        when(sysResourceRepository.findAll()).thenReturn(allResources);
        
        // Test hierarchical permission checking
        boolean hasPermission = menuPermissionService.hasApiPermission(userId, apiCode);
        
        // Assert that user with MENU_PROJECT_CENTER can access PSI_JOB_CREATE
        assertTrue(hasPermission, 
            "User with MENU_PROJECT_CENTER permission should be able to access PSI_JOB_CREATE");
    }
    
    @Test
    void testMenuPsiPermissionCanAccessPsiJobCreate() {
        // Setup test data
        String userId = "testUser";
        String apiCode = ApiResourceCodeConstants.PSI_JOB_CREATE;
        
        // Mock user has MENU_PSI permission (second level)
        Set<String> userPermissions = new HashSet<>();
        userPermissions.add("MENU_PSI");
        
        when(sysResourcesBizService.queryResourceCodeByUsername(
            PermissionUserTypeEnum.USER, ResourceTypeEnum.API, userId))
            .thenReturn(userPermissions);
        
        // Mock resource hierarchy data
        List<SysResourceDO> allResources = createMockResourceHierarchy();
        when(sysResourceRepository.findAll()).thenReturn(allResources);
        
        // Test hierarchical permission checking
        boolean hasPermission = menuPermissionService.hasApiPermission(userId, apiCode);
        
        // Assert that user with MENU_PSI can access PSI_JOB_CREATE
        assertTrue(hasPermission, 
            "User with MENU_PSI permission should be able to access PSI_JOB_CREATE");
    }
    
    @Test
    void testDirectApiPermission() {
        // Setup test data
        String userId = "testUser";
        String apiCode = ApiResourceCodeConstants.PSI_JOB_CREATE;
        
        // Mock user has direct PSI_JOB_CREATE permission
        Set<String> userPermissions = new HashSet<>();
        userPermissions.add(ApiResourceCodeConstants.PSI_JOB_CREATE);
        
        when(sysResourcesBizService.queryResourceCodeByUsername(
            PermissionUserTypeEnum.USER, ResourceTypeEnum.API, userId))
            .thenReturn(userPermissions);
        
        // Mock resource hierarchy data
        List<SysResourceDO> allResources = createMockResourceHierarchy();
        when(sysResourceRepository.findAll()).thenReturn(allResources);
        
        // Test direct permission checking
        boolean hasPermission = menuPermissionService.hasApiPermission(userId, apiCode);
        
        // Assert that user with direct permission can access the API
        assertTrue(hasPermission, 
            "User with direct PSI_JOB_CREATE permission should be able to access the API");
    }
    
    @Test
    void testNoPermissionDeniesAccess() {
        // Setup test data
        String userId = "testUser";
        String apiCode = ApiResourceCodeConstants.PSI_JOB_CREATE;
        
        // Mock user has no relevant permissions
        Set<String> userPermissions = new HashSet<>();
        userPermissions.add("MENU_DATA_MANAGEMENT"); // Different menu
        
        when(sysResourcesBizService.queryResourceCodeByUsername(
            PermissionUserTypeEnum.USER, ResourceTypeEnum.API, userId))
            .thenReturn(userPermissions);
        
        // Mock resource hierarchy data
        List<SysResourceDO> allResources = createMockResourceHierarchy();
        when(sysResourceRepository.findAll()).thenReturn(allResources);
        
        // Test permission checking
        boolean hasPermission = menuPermissionService.hasApiPermission(userId, apiCode);
        
        // Assert that user without relevant permission cannot access the API
        assertFalse(hasPermission, 
            "User without relevant permissions should not be able to access PSI_JOB_CREATE");
    }
    
    /**
     * Create mock resource hierarchy for testing
     * Hierarchy: MENU_PROJECT_CENTER -> MENU_PSI -> PSI_JOB_CREATE
     */
    private List<SysResourceDO> createMockResourceHierarchy() {
        List<SysResourceDO> resources = new ArrayList<>();
        
        // First level menu
        SysResourceDO projectCenter = new SysResourceDO();
        projectCenter.setResourceCode("MENU_PROJECT_CENTER");
        projectCenter.setResourceName("项目中心");
        projectCenter.setResourceType(ResourceTypeEnum.MENU);
        projectCenter.setParentId(null);
        resources.add(projectCenter);
        
        // Second level menu
        SysResourceDO menuPsi = new SysResourceDO();
        menuPsi.setResourceCode("MENU_PSI");
        menuPsi.setResourceName("隐私求交");
        menuPsi.setResourceType(ResourceTypeEnum.MENU);
        menuPsi.setParentId("MENU_PROJECT_CENTER");
        resources.add(menuPsi);
        
        // API resource
        SysResourceDO psiJobCreate = new SysResourceDO();
        psiJobCreate.setResourceCode(ApiResourceCodeConstants.PSI_JOB_CREATE);
        psiJobCreate.setResourceName("PSI任务创建");
        psiJobCreate.setResourceType(ResourceTypeEnum.API);
        psiJobCreate.setParentId("MENU_PSI");
        resources.add(psiJobCreate);
        
        // Add other menu for negative testing
        SysResourceDO dataManagement = new SysResourceDO();
        dataManagement.setResourceCode("MENU_DATA_MANAGEMENT");
        dataManagement.setResourceName("数据管理");
        dataManagement.setResourceType(ResourceTypeEnum.MENU);
        dataManagement.setParentId(null);
        resources.add(dataManagement);
        
        return resources;
    }
}