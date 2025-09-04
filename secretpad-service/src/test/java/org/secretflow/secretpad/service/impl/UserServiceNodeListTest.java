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

import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.persistence.repository.UserAccountsRepository;
import org.secretflow.secretpad.persistence.repository.SysUserPermissionRelRepository;
import org.secretflow.secretpad.service.model.user.UserListVO;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.common.constant.role.RoleCodeConstants;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Test for node-specific user list methods in UserServiceImpl
 *
 * @author secretpad
 */
@ExtendWith(MockitoExtension.class)
public class UserServiceNodeListTest {

    @Mock
    private UserAccountsRepository userAccountsRepository;

    @Mock
    private SysUserPermissionRelRepository sysUserPermissionRelRepository;

    @Mock
    private ExternalLogService externalLogService;

    @Mock
    private EnvService envService;

    @InjectMocks
    private UserServiceImpl userService;

    private AccountsDO centerAccount;
    private AccountsDO institutionAccount;
    private AccountsDO nodeAccount;

    @BeforeEach
    void setUp() {
        centerAccount = AccountsDO.builder()
                .name("center_user")
                .ownerType(UserOwnerTypeEnum.CENTER)
                .roleCode(RoleCodeConstants.EDGE_USER)
                .ownerId("center")
                .description("Center user")
                .status(true)
                .build();
        centerAccount.setGmtCreate(LocalDateTime.now());

        institutionAccount = AccountsDO.builder()
                .name("institution_dev")
                .ownerType(UserOwnerTypeEnum.EDGE)
                .roleCode(RoleCodeConstants.MODELING_ENGINEER)
                .ownerId("institution1")
                .description("Institution developer")
                .status(true)
                .build();
        institutionAccount.setGmtCreate(LocalDateTime.now());

        nodeAccount = AccountsDO.builder()
                .name("node_user")
                .ownerType(UserOwnerTypeEnum.EDGE)
                .roleCode(RoleCodeConstants.EDGE_USER)
                .ownerId("node1")
                .description("Node user")
                .status(true)
                .build();
        nodeAccount.setGmtCreate(LocalDateTime.now());
    }

    @Test
    void testGetCenterAccountList() {
        // Given
        when(userAccountsRepository.findByOwnerType(UserOwnerTypeEnum.CENTER))
                .thenReturn(Arrays.asList(centerAccount));
        when(sysUserPermissionRelRepository.findByName("center_user"))
                .thenReturn(Collections.emptyList());

        // When
        List<UserListVO> result = userService.getCenterAccountList();

        // Then
        assertNotNull(result);
        assertEquals(1, result.size());
        UserListVO userVO = result.get(0);
        assertEquals("center_user", userVO.getUserName());
        assertEquals("CENTER", userVO.getOwnerType());
        assertEquals("Center user", userVO.getDescription());
        assertTrue(userVO.getStatus());

        verify(userAccountsRepository).findByOwnerType(UserOwnerTypeEnum.CENTER);
    }

    @Test
    void testGetInstitutionDeveloperList() {
        // Given
        when(userAccountsRepository.findByOwnerTypeAndRoleCode(
                UserOwnerTypeEnum.EDGE, RoleCodeConstants.MODELING_ENGINEER))
                .thenReturn(Arrays.asList(institutionAccount));
        when(sysUserPermissionRelRepository.findByName("institution_dev"))
                .thenReturn(Collections.emptyList());

        // When
        List<UserListVO> result = userService.getInstitutionDeveloperList();

        // Then
        assertNotNull(result);
        assertEquals(1, result.size());
        UserListVO userVO = result.get(0);
        assertEquals("institution_dev", userVO.getUserName());
        assertEquals(UserOwnerTypeEnum.EDGE.name(), userVO.getOwnerType());
        assertEquals(RoleCodeConstants.MODELING_ENGINEER, userVO.getRoleCode());
        assertEquals("Institution developer", userVO.getDescription());
        assertTrue(userVO.getStatus());

        verify(userAccountsRepository).findByOwnerTypeAndRoleCode(
                UserOwnerTypeEnum.EDGE, RoleCodeConstants.MODELING_ENGINEER);
    }

    @Test
    void testGetNodeUserList() {
        // Given
        when(envService.getPlatformNodeId()).thenReturn("node1");
        when(userAccountsRepository.findByOwnerId("node1"))
                .thenReturn(Arrays.asList(nodeAccount));
        when(sysUserPermissionRelRepository.findByName("node_user"))
                .thenReturn(Collections.emptyList());

        // When
        List<UserListVO> result = userService.getNodeUserList();

        // Then
        assertNotNull(result);
        assertEquals(1, result.size());
        UserListVO userVO = result.get(0);
        assertEquals("node_user", userVO.getUserName());
        assertEquals(UserOwnerTypeEnum.EDGE.name(), userVO.getOwnerType());
        assertEquals("Node user", userVO.getDescription());
        assertTrue(userVO.getStatus());

        verify(envService).getPlatformNodeId();
        verify(userAccountsRepository).findByOwnerId("node1");
    }

    @Test
    void testGetCenterAccountListEmpty() {
        // Given
        when(userAccountsRepository.findByOwnerType(UserOwnerTypeEnum.CENTER))
                .thenReturn(Collections.emptyList());

        // When
        List<UserListVO> result = userService.getCenterAccountList();

        // Then
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void testGetInstitutionDeveloperListEmpty() {
        // Given
        when(userAccountsRepository.findByOwnerTypeAndRoleCode(
                UserOwnerTypeEnum.EDGE, RoleCodeConstants.MODELING_ENGINEER))
                .thenReturn(Collections.emptyList());

        // When
        List<UserListVO> result = userService.getInstitutionDeveloperList();

        // Then
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void testGetNodeUserListEmpty() {
        // Given
        when(envService.getPlatformNodeId()).thenReturn("node1");
        when(userAccountsRepository.findByOwnerId("node1"))
                .thenReturn(Collections.emptyList());

        // When
        List<UserListVO> result = userService.getNodeUserList();

        // Then
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }
}