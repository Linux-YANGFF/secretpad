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
import org.secretflow.secretpad.persistence.repository.UserAccountsCustomRepository;
import org.secretflow.secretpad.persistence.repository.SysUserPermissionRelRepository;
import org.secretflow.secretpad.service.model.user.PageCenterAccountRequest;
import org.secretflow.secretpad.service.model.user.PageInstitutionDeveloperRequest;
import org.secretflow.secretpad.service.model.user.PageNodeUserRequest;
import org.secretflow.secretpad.service.model.user.UserListVO;
import org.secretflow.secretpad.service.model.common.SecretPadPageResponse;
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
    private UserAccountsCustomRepository userAccountsCustomRepository;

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
        PageCenterAccountRequest request = new PageCenterAccountRequest();
        request.setPage(1);
        request.setSize(10);
        
        when(userAccountsCustomRepository.pageQueryCenterAccounts(
                eq(null), eq(null), eq(null), eq(null), eq(request.of())))
                .thenReturn(Arrays.asList(centerAccount));
        when(userAccountsCustomRepository.countCenterAccounts(
                eq(null), eq(null), eq(null), eq(null)))
                .thenReturn(1L);
        when(sysUserPermissionRelRepository.findByName("center_user"))
                .thenReturn(Collections.emptyList());

        // When
        SecretPadPageResponse<UserListVO> result = userService.getCenterAccountList(request);

        // Then
        assertNotNull(result);
        assertNotNull(result.getList());
        assertEquals(1, result.getList().size());
        assertEquals(1L, result.getTotal());
        UserListVO userVO = result.getList().get(0);
        assertEquals("center_user", userVO.getUserName());
        assertEquals("CENTER", userVO.getOwnerType());
        assertEquals("Center user", userVO.getDescription());
        assertTrue(userVO.getStatus());

        verify(userAccountsCustomRepository).pageQueryCenterAccounts(
                eq(null), eq(null), eq(null), eq(null), eq(request.of()));
        verify(userAccountsCustomRepository).countCenterAccounts(
                eq(null), eq(null), eq(null), eq(null));
    }

    @Test
    void testGetInstitutionDeveloperList() {
        // Given
        PageInstitutionDeveloperRequest request = new PageInstitutionDeveloperRequest();
        request.setPage(1);
        request.setSize(10);
        
        when(userAccountsCustomRepository.pageQueryInstitutionDevelopers(
                eq(null), eq(null), eq(null), eq(null), eq(request.of())))
                .thenReturn(Arrays.asList(institutionAccount));
        when(userAccountsCustomRepository.countInstitutionDevelopers(
                eq(null), eq(null), eq(null), eq(null)))
                .thenReturn(1L);
        when(sysUserPermissionRelRepository.findByName("institution_dev"))
                .thenReturn(Collections.emptyList());

        // When
        SecretPadPageResponse<UserListVO> result = userService.getInstitutionDeveloperList(request);

        // Then
        assertNotNull(result);
        assertNotNull(result.getList());
        assertEquals(1, result.getList().size());
        assertEquals(1L, result.getTotal());
        UserListVO userVO = result.getList().get(0);
        assertEquals("institution_dev", userVO.getUserName());
        assertEquals(UserOwnerTypeEnum.EDGE.name(), userVO.getOwnerType());
        assertEquals(RoleCodeConstants.MODELING_ENGINEER, userVO.getRoleCode());
        assertEquals("Institution developer", userVO.getDescription());
        assertTrue(userVO.getStatus());

        verify(userAccountsCustomRepository).pageQueryInstitutionDevelopers(
                eq(null), eq(null), eq(null), eq(null), eq(request.of()));
        verify(userAccountsCustomRepository).countInstitutionDevelopers(
                eq(null), eq(null), eq(null), eq(null));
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
        SecretPadPageResponse<UserListVO> result = userService.getNodeUserList(new PageNodeUserRequest());

        // Then
        assertNotNull(result);
        assertNotNull(result.getList());
        assertEquals(1, result.getList().size());
        UserListVO userVO = result.getList().get(0);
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
        PageCenterAccountRequest request = new PageCenterAccountRequest();
        request.setPage(1);
        request.setSize(10);
        
        when(userAccountsCustomRepository.pageQueryCenterAccounts(
                eq(null), eq(null), eq(null), eq(null), eq(request.of())))
                .thenReturn(Collections.emptyList());
        when(userAccountsCustomRepository.countCenterAccounts(
                eq(null), eq(null), eq(null), eq(null)))
                .thenReturn(0L);

        // When
        SecretPadPageResponse<UserListVO> result = userService.getCenterAccountList(request);

        // Then
        assertNotNull(result);
        assertNotNull(result.getList());
        assertTrue(result.getList().isEmpty());
        assertEquals(0L, result.getTotal());
    }

    @Test
    void testGetInstitutionDeveloperListEmpty() {
        // Given
        PageInstitutionDeveloperRequest request = new PageInstitutionDeveloperRequest();
        request.setPage(1);
        request.setSize(10);
        
        when(userAccountsCustomRepository.pageQueryInstitutionDevelopers(
                eq(null), eq(null), eq(null), eq(null), eq(request.of())))
                .thenReturn(Collections.emptyList());
        when(userAccountsCustomRepository.countInstitutionDevelopers(
                eq(null), eq(null), eq(null), eq(null)))
                .thenReturn(0L);

        // When
        SecretPadPageResponse<UserListVO> result = userService.getInstitutionDeveloperList(request);

        // Then
        assertNotNull(result);
        assertNotNull(result.getList());
        assertTrue(result.getList().isEmpty());
        assertEquals(0L, result.getTotal());
    }

    @Test
    void testGetNodeUserListEmpty() {
        // Given
        when(envService.getPlatformNodeId()).thenReturn("node1");
        when(userAccountsRepository.findByOwnerId("node1"))
                .thenReturn(Collections.emptyList());

        // When
        SecretPadPageResponse<UserListVO> result = userService.getNodeUserList(new PageNodeUserRequest());

        // Then
        assertNotNull(result);
        assertNotNull(result.getList());
        assertTrue(result.getList().isEmpty());
    }
}