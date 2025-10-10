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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.constant.role.Constants;
import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.persistence.entity.SysUserPermissionRelDO;
import org.secretflow.secretpad.persistence.repository.UserAccountsRepository;
import org.secretflow.secretpad.persistence.repository.SysUserPermissionRelRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.model.user.UserListVO;
import org.secretflow.secretpad.service.model.user.PageNodeUserRequest;
import org.secretflow.secretpad.service.model.common.SecretPadPageResponse;
import org.secretflow.secretpad.service.model.user.PageCenterAccountRequest;
import org.secretflow.secretpad.service.model.user.PageInstitutionDeveloperRequest;
import org.secretflow.secretpad.persistence.repository.UserAccountsCustomRepository;
import org.secretflow.secretpad.service.model.user.PageInstitutionDeveloperRequest;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Test for UserServiceImpl user list methods
 *
 * @author test
 * @date 2023/12/01
 */
@ExtendWith(MockitoExtension.class)
class UserServiceImplUserListTest {

    @Mock
    private UserAccountsRepository userAccountsRepository;

    @Mock
    private SysUserPermissionRelRepository sysUserPermissionRelRepository;

    @Mock
    private UserAccountsCustomRepository userAccountsCustomRepository;

    @Mock
    private EnvService envService;

    @InjectMocks
    private UserServiceImpl userService;

    @Test
    void testGetCenterAccountList() {
        // Prepare test data
        AccountsDO centerUser = new AccountsDO();
        centerUser.setName("centerUser");
        centerUser.setOwnerType(UserOwnerTypeEnum.CENTER);
        centerUser.setRoleCode("ADMIN");
        centerUser.setDescription("Center admin user");
        centerUser.setStatus(true);
        centerUser.setGmtCreate(LocalDateTime.now());

        List<AccountsDO> centerUsers = Arrays.asList(centerUser);

        // Mock repository calls
        when(userAccountsRepository.findByOwnerType(UserOwnerTypeEnum.CENTER))
                .thenReturn(centerUsers);
        when(sysUserPermissionRelRepository.findByName("centerUser"))
                .thenReturn(Arrays.asList());

        // Execute test
        SecretPadPageResponse<UserListVO> result = userService.getCenterAccountList(new PageCenterAccountRequest());

        // Verify results
        // Then
        assertNotNull(result);
        assertNotNull(result.getList());
        assertEquals(1, result.getList().size());
        assertEquals(1L, result.getTotal());
        UserListVO userVO = result.getList().get(0);
        assertEquals("centerUser", userVO.getUserName());
        assertEquals(UserOwnerTypeEnum.CENTER.name(), userVO.getOwnerType());
        assertEquals("ADMIN", userVO.getRoleCode());
        assertEquals("Center admin user", userVO.getDescription());
        assertTrue(userVO.getStatus());
    }

    @Test
    void testGetInstitutionDeveloperList() {
        // Prepare test data
        AccountsDO edgeUser = new AccountsDO();
        edgeUser.setName("edgeUser");
        edgeUser.setOwnerType(UserOwnerTypeEnum.EDGE);
        edgeUser.setRoleCode(Constants.MODELING_ENGINEER);
        edgeUser.setDescription("Edge modeling engineer");
        edgeUser.setStatus(true);
        edgeUser.setGmtCreate(LocalDateTime.now());

        List<AccountsDO> edgeUsers = Arrays.asList(edgeUser);

        // Mock repository calls
        when(userAccountsRepository.findByOwnerTypeAndRoleCode(
                UserOwnerTypeEnum.EDGE, Constants.MODELING_ENGINEER))
                .thenReturn(edgeUsers);
        when(sysUserPermissionRelRepository.findByName("edgeUser"))
                .thenReturn(Arrays.asList());

        // Execute test
        SecretPadPageResponse<UserListVO> result = userService.getInstitutionDeveloperList(new PageInstitutionDeveloperRequest());

        // Verify results
        assertNotNull(result);
        assertNotNull(result.getList());
        assertEquals(1, result.getList().size());
        assertEquals("edgeUser", result.getList().get(0).getUserName());
        assertEquals("EDGE", result.getList().get(0).getOwnerType());
        assertEquals(Constants.MODELING_ENGINEER, result.getList().get(0).getRoleCode());
        assertEquals("Edge modeling engineer", result.getList().get(0).getDescription());
        assertTrue(result.getList().get(0).getStatus());
        assertEquals(1L, result.getTotal());
    }

    @Test
    void testGetNodeUserList() {
        // Prepare test data
        String nodeId = "node123";
        AccountsDO nodeUser = new AccountsDO();
        nodeUser.setName("nodeUser");
        nodeUser.setOwnerType(UserOwnerTypeEnum.P2P);
        nodeUser.setRoleCode("P2P_NODE");
        nodeUser.setDescription("P2P node user");
        nodeUser.setStatus(true);
        nodeUser.setGmtCreate(LocalDateTime.now());

        List<AccountsDO> nodeUsers = Arrays.asList(nodeUser);

        // Mock service calls
        when(envService.getPlatformNodeId()).thenReturn(nodeId);
        when(userAccountsRepository.findByOwnerId(nodeId))
                .thenReturn(nodeUsers);
        when(sysUserPermissionRelRepository.findByName("nodeUser"))
                .thenReturn(Arrays.asList());

        // Execute test
        SecretPadPageResponse<UserListVO> result = userService.getNodeUserList(new PageNodeUserRequest());

        // Verify results
        assertNotNull(result);
        assertNotNull(result.getList());
        assertEquals(1, result.getList().size());
        assertEquals("nodeUser", result.getList().get(0).getUserName());
        assertEquals("P2P", result.getList().get(0).getOwnerType());
        assertEquals("P2P_NODE", result.getList().get(0).getRoleCode());
        assertEquals("P2P node user", result.getList().get(0).getDescription());
        assertTrue(result.getList().get(0).getStatus());
    }
}