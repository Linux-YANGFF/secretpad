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

import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.AdminLog;
import org.secretflow.secretpad.common.constant.AdminLogCodeConstants;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.service.UserService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.model.auth.UserCreateRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdatePwdRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdateRequest;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.user.UserListVO;
import org.secretflow.secretpad.service.model.user.PageCenterAccountRequest;
import org.secretflow.secretpad.service.model.user.PageInstitutionDeveloperRequest;
import org.secretflow.secretpad.service.model.user.PageNodeUserRequest;
import org.secretflow.secretpad.service.model.common.SecretPadPageResponse;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.common.annotation.AdminLog;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author beiwei
 * @date 2023/9/13
 */
@Slf4j
@RestController
@RequestMapping(value = "/api/v1alpha1/user")
@Tag(name = "用户管理")
public class UserController {

    @Autowired
    private UserService userService;
    
    @Autowired
    private EnvService envService;

    /**
     * query user info
     *
     * @return successful SecretPadResponse with user name
     */
    @PostMapping(value = "/get")
    @Operation(summary = "获取用户信息")
    @ApiResource(code = ApiResourceCodeConstants.USER_GET)
    public SecretPadResponse<UserContextDTO> get() {
        return SecretPadResponse.success(UserContext.getUser());
    }

    /**
     * Update user pwd by userName
     *
     * @param userUpdatePwdRequest
     * @return {@link SecretPadResponse }<{@link Boolean }>
     */
    @PostMapping(value = "/updatePwd")
    @Operation(summary = "修改用户密码")
    @ApiResource(code = ApiResourceCodeConstants.USER_UPDATE_PWD)
    @AdminLog(value = AdminLogCodeConstants.USER_UPDATE_PASSWORD, messageParams = {"name"})
    public SecretPadResponse<Boolean> updatePwd(@Valid @RequestBody UserUpdatePwdRequest userUpdatePwdRequest) {
        UserContextDTO userContextDTO = UserContext.getUser();
        userUpdatePwdRequest.setName(userContextDTO.getName());
        userService.updatePwd(userUpdatePwdRequest);
        return SecretPadResponse.success(Boolean.TRUE);
    }

    /**
     * Delete user by userName
     *
     * @param userName
     */
    @PostMapping(value = "/delete")
    @Operation(summary = "删除用户")
    @AdminLog(value = AdminLogCodeConstants.USER_DELETE, messageParams = {"userName"})
    @ApiResource(code = ApiResourceCodeConstants.USER_DELETE)
    public SecretPadResponse<Boolean> delete(@RequestBody String userName) {
        userService.delete(userName);
        return SecretPadResponse.success(Boolean.TRUE);
    }

    /**
     * Create user
     *
     * @param userCreateRequest
     * @return successful SecretPadResponse
     */
    @PostMapping(value = "/create")
    @Operation(summary = "创建用户")
    @AdminLog(value = AdminLogCodeConstants.USER_CREATE, messageParams = {"name"})
    @ApiResource(code = ApiResourceCodeConstants.USER_CREATE)
    public SecretPadResponse<Boolean> createUser(@Valid @RequestBody UserCreateRequest userCreateRequest) {
        log.info("Received user create request: {}", userCreateRequest.getName());
        // 验证角色权限
        userService.validateRolePermission(userCreateRequest.getRoleCode());
        log.info("Role permission validated for user: {}, role: {}", userCreateRequest.getName(), userCreateRequest.getRoleCode());
        
        // 自动设置ownerType和ownerId（如果未设置）
        if (userCreateRequest.getOwnerType() == null) {
            if (envService.isCenter()) {
                userCreateRequest.setOwnerType(UserOwnerTypeEnum.CENTER);
            } else if (envService.isEdge()) {
                userCreateRequest.setOwnerType(UserOwnerTypeEnum.EDGE);
            } else if (envService.isAutonomy()) {
                userCreateRequest.setOwnerType(UserOwnerTypeEnum.P2P);
            }
        }
        
        if (userCreateRequest.getOwnerId() == null) {
            userCreateRequest.setOwnerId(envService.getPlatformNodeId());
        }
        
        userService.create(userCreateRequest);
        log.info("User created successfully: {}", userCreateRequest.getName());
        return SecretPadResponse.success(Boolean.TRUE);
    }


    @PostMapping(value = "/centerAccountList")
    @Operation(summary = "获取中心账户列表")
    @ApiResource(code = ApiResourceCodeConstants.USER_LIST)
    public SecretPadResponse<SecretPadPageResponse<UserListVO>> getCenterAccountList(
            @Valid @RequestBody PageCenterAccountRequest request) {
        SecretPadPageResponse<UserListVO> centerAccounts = userService.getCenterAccountList(request);
        return SecretPadResponse.success(centerAccounts);
    }

    @PostMapping(value = "/institutionDeveloperList")
    @Operation(summary = "获取机构开发者列表")
    @ApiResource(code = ApiResourceCodeConstants.USER_LIST)
    public SecretPadResponse<SecretPadPageResponse<UserListVO>> getInstitutionDeveloperList(
            @Valid @RequestBody PageInstitutionDeveloperRequest request) {
        SecretPadPageResponse<UserListVO> institutionDevelopers = userService.getInstitutionDeveloperList(request);
        return SecretPadResponse.success(institutionDevelopers);
    }

    @PostMapping(value = "/nodeUserList")
    @Operation(summary = "获取节点用户列表")
    @ApiResource(code = ApiResourceCodeConstants.USER_LIST)
    public SecretPadResponse<SecretPadPageResponse<UserListVO>> getNodeUserList(
            @Valid @RequestBody PageNodeUserRequest request) {
        SecretPadPageResponse<UserListVO> nodeUsers = userService.getNodeUserList(request);
        return SecretPadResponse.success(nodeUsers);
    }

    /**
     * Update user
     *
     * @param userUpdateRequest user update request
     * @return successful SecretPadResponse
     */
    @PostMapping(value = "/update")
    @Operation(summary = "更新用户信息")
    @AdminLog(value = AdminLogCodeConstants.USER_UPDATE, messageParams = {"name"})
    @ApiResource(code = ApiResourceCodeConstants.USER_UPDATE)
    public SecretPadResponse<Boolean> updateUser(@Valid @RequestBody UserUpdateRequest userUpdateRequest) {
        log.info("Received user update request: {}", userUpdateRequest.getName());
        userService.update(userUpdateRequest);
        log.info("User updated successfully: {}", userUpdateRequest.getName());
        return SecretPadResponse.success(Boolean.TRUE);
    }

}
