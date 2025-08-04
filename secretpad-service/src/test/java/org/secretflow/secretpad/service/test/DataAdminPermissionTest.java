package org.secretflow.secretpad.service.test;

import org.secretflow.secretpad.service.MenuPermissionService;
import org.secretflow.secretpad.service.impl.MenuPermissionServiceImpl;
import org.secretflow.secretpad.persistence.repository.SysResourceRepository;
import org.secretflow.secretpad.persistence.repository.UserAccountsRepository;
import org.secretflow.secretpad.service.SysResourcesBizService;
import org.secretflow.secretpad.persistence.entity.SysResourceDO;
import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.common.enums.ResourceTypeEnum;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Test class to verify DATA_ADMIN permission structure fix
 */
public class DataAdminPermissionTest {

    @Mock
    private SysResourceRepository sysResourceRepository;
    
    @Mock
    private SysResourcesBizService sysResourcesBizService;
    
    @Mock
    private UserAccountsRepository userAccountsRepository;
    
    private MenuPermissionService menuPermissionService;
    
    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        menuPermissionService = new MenuPermissionServiceImpl();
        
        // Use reflection to inject mocked dependencies
        try {
            java.lang.reflect.Field sysResourceRepoField = MenuPermissionServiceImpl.class.getDeclaredField("sysResourceRepository");
            sysResourceRepoField.setAccessible(true);
            sysResourceRepoField.set(menuPermissionService, sysResourceRepository);
            
            java.lang.reflect.Field sysResourcesBizField = MenuPermissionServiceImpl.class.getDeclaredField("sysResourcesBizService");
            sysResourcesBizField.setAccessible(true);
            sysResourcesBizField.set(menuPermissionService, sysResourcesBizService);
            
            java.lang.reflect.Field userAccountsRepoField = MenuPermissionServiceImpl.class.getDeclaredField("userAccountsRepository");
            userAccountsRepoField.setAccessible(true);
            userAccountsRepoField.set(menuPermissionService, userAccountsRepository);
        } catch (Exception e) {
            throw new RuntimeException("Failed to inject dependencies", e);
        }
    }
    
    @Test
    void testDataAdminHierarchicalPermissions() {
        // Setup test data
        String userId = "data";
        
        // Mock user account
        AccountsDO dataUser = new AccountsDO();
        dataUser.setName("data");
        dataUser.setRoleCode("DATA_ADMIN");
        when(userAccountsRepository.findByName(userId)).thenReturn(Optional.of(dataUser));
        
        // Mock DATA_ADMIN role permissions based on user's SQL data
        Set<String> menuPermissions = new HashSet<>();
        menuPermissions.add("MENU_DATA_MANAGEMENT");
        menuPermissions.add("MENU_COOPERATION_NODE");
        menuPermissions.add("MENU_MESSAGE_CENTER");
        menuPermissions.add("MENU_HOME");
        
        Set<String> apiPermissions = new HashSet<>();
        // Independent API permissions that should go to _apis
        apiPermissions.add("ENV_GET");
        apiPermissions.add("GRAPH_COMM_BATH");
        apiPermissions.add("USER_UPDATE_PWD");
        apiPermissions.add("MESSAGE_PENDING");
        
        when(sysResourcesBizService.queryResourceCodeByRoleCode("DATA_ADMIN", ResourceTypeEnum.MENU))
            .thenReturn(menuPermissions);
        when(sysResourcesBizService.queryResourceCodeByRoleCode("DATA_ADMIN", ResourceTypeEnum.API))
            .thenReturn(apiPermissions);
        
        // Mock resource hierarchy data
        List<SysResourceDO> allResources = createDataManagementResourceHierarchy();
        when(sysResourceRepository.findAll()).thenReturn(allResources);
        
        // Test hierarchical permission structure
        Object result = menuPermissionService.getHierarchicalPermissions(userId);
        
        // Verify the result structure
        assertNotNull(result);
        assertTrue(result instanceof Map);
        
        @SuppressWarnings("unchecked")
        Map<String, Object> resultMap = (Map<String, Object>) result;
        
        // Should contain _apis field with independent API permissions
        assertTrue(resultMap.containsKey("_apis"), 
            "Result should contain _apis field");
        
        @SuppressWarnings("unchecked")
        List<String> apis = (List<String>) resultMap.get("_apis");
        assertTrue(apis.contains("ENV_GET"), "_apis should contain ENV_GET");
        assertTrue(apis.contains("GRAPH_COMM_BATH"), "_apis should contain GRAPH_COMM_BATH");
        assertTrue(apis.contains("USER_UPDATE_PWD"), "_apis should contain USER_UPDATE_PWD");
        assertTrue(apis.contains("MESSAGE_PENDING"), "_apis should contain MESSAGE_PENDING");
        
        // Should contain MENU_DATA_MANAGEMENT with sub-menu structure
        assertTrue(resultMap.containsKey("MENU_DATA_MANAGEMENT"), 
            "Result should contain MENU_DATA_MANAGEMENT");
        
        Object dataManagementValue = resultMap.get("MENU_DATA_MANAGEMENT");
        assertTrue(dataManagementValue instanceof Map, 
            "MENU_DATA_MANAGEMENT should be a Map structure");
        
        @SuppressWarnings("unchecked")
        Map<String, Object> dataManagementMap = (Map<String, Object>) dataManagementValue;
        
        // Should contain MENU_MY_DATA and MENU_EXTERNAL_DATA with "ALL" values
        assertEquals("ALL", dataManagementMap.get("MENU_MY_DATA"), 
            "MENU_MY_DATA should have ALL permissions");
        assertEquals("ALL", dataManagementMap.get("MENU_EXTERNAL_DATA"), 
            "MENU_EXTERNAL_DATA should have ALL permissions");
        
        // Should contain other menu permissions with "ALL" values
        assertEquals("ALL", resultMap.get("MENU_MESSAGE_CENTER"), 
            "MENU_MESSAGE_CENTER should have ALL permissions");
        assertEquals("ALL", resultMap.get("MENU_HOME"), 
            "MENU_HOME should have ALL permissions");
        assertEquals("ALL", resultMap.get("MENU_COOPERATION_NODE"), 
            "MENU_COOPERATION_NODE should have ALL permissions");
        
        // Test passed: DATA_ADMIN hierarchical permissions are correctly structured
    }
    
    private List<SysResourceDO> createDataManagementResourceHierarchy() {
        List<SysResourceDO> resources = new ArrayList<>();
        
        // First level menu
        SysResourceDO dataManagement = new SysResourceDO();
        dataManagement.setResourceCode("MENU_DATA_MANAGEMENT");
        dataManagement.setResourceName("数据管理");
        dataManagement.setResourceType(ResourceTypeEnum.MENU);
        dataManagement.setParentId(null);
        resources.add(dataManagement);
        
        // Second level menus
        SysResourceDO myData = new SysResourceDO();
        myData.setResourceCode("MENU_MY_DATA");
        myData.setResourceName("我的数据");
        myData.setResourceType(ResourceTypeEnum.MENU);
        myData.setParentId("MENU_DATA_MANAGEMENT");
        resources.add(myData);
        
        SysResourceDO externalData = new SysResourceDO();
        externalData.setResourceCode("MENU_EXTERNAL_DATA");
        externalData.setResourceName("外部数据");
        externalData.setResourceType(ResourceTypeEnum.MENU);
        externalData.setParentId("MENU_DATA_MANAGEMENT");
        resources.add(externalData);
        
        // API resources under MENU_MY_DATA
        String[] myDataApis = {
            "DATATABLE_CREATE", "DATATABLE_DELETE", "DATATABLE_GET", "DATATABLE_LIST",
            "FI_DATATABLE_CREATE", "FI_DATATABLE_DELETE", "FI_DATATABLE_GET", "FI_DATATABLE_LIST"
        };
        
        for (String apiCode : myDataApis) {
            SysResourceDO apiResource = new SysResourceDO();
            apiResource.setResourceCode(apiCode);
            apiResource.setResourceName(apiCode);
            apiResource.setResourceType(ResourceTypeEnum.API);
            apiResource.setParentId("MENU_MY_DATA");
            resources.add(apiResource);
        }
        
        // API resources under MENU_EXTERNAL_DATA
        String[] externalDataApis = {
            "DATATABLE_GRANTED_LIST", "FI_DATATABLE_GRANTED_LIST", "EXTERNAL_DATA_VIEW"
        };
        
        for (String apiCode : externalDataApis) {
            SysResourceDO apiResource = new SysResourceDO();
            apiResource.setResourceCode(apiCode);
            apiResource.setResourceName(apiCode);
            apiResource.setResourceType(ResourceTypeEnum.API);
            apiResource.setParentId("MENU_EXTERNAL_DATA");
            resources.add(apiResource);
        }
        
        // API resources under MENU_MY_DATA (additional ones for testing)
        String[] additionalMyDataApis = {
            "DATA_UPLOAD", "DATA_DOWNLOAD"
        };
        
        for (String apiCode : additionalMyDataApis) {
            SysResourceDO apiResource = new SysResourceDO();
            apiResource.setResourceCode(apiCode);
            apiResource.setResourceName(apiCode);
            apiResource.setResourceType(ResourceTypeEnum.API);
            apiResource.setParentId("MENU_MY_DATA");
            resources.add(apiResource);
        }
        
        // Other first-level menus
        String[] otherMenus = {
            "MENU_COOPERATION_NODE", "MENU_MESSAGE_CENTER", "MENU_HOME"
        };
        
        for (String menuCode : otherMenus) {
            SysResourceDO menuResource = new SysResourceDO();
            menuResource.setResourceCode(menuCode);
            menuResource.setResourceName(menuCode);
            menuResource.setResourceType(ResourceTypeEnum.MENU);
            menuResource.setParentId(null);
            resources.add(menuResource);
        }
        
        // Independent API resources (not under any menu)
        String[] independentApis = {
            "ENV_GET", "GRAPH_COMM_BATH", "USER_UPDATE_PWD", "MESSAGE_PENDING"
        };
        
        for (String apiCode : independentApis) {
            SysResourceDO apiResource = new SysResourceDO();
            apiResource.setResourceCode(apiCode);
            apiResource.setResourceName(apiCode);
            apiResource.setResourceType(ResourceTypeEnum.API);
            apiResource.setParentId(null); // No parent menu
            resources.add(apiResource);
        }
        
        return resources;
    }
}