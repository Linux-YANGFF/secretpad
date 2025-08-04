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
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.service.UserService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.model.auth.UserCreateRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdatePwdRequest;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.errorcode.AuthErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.constant.role.RoleCodeConstants;
import org.secretflow.secretpad.persistence.repository.SysUserPermissionRelRepository;
import org.secretflow.secretpad.persistence.entity.SysUserPermissionRelDO;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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
@Tag(name = "用户管理", description = "用户信息查询和密码管理功能")
public class UserController {

    @Autowired
    private UserService userService;
    
    @Autowired
    private EnvService envService;
    
    @Autowired
    private SysUserPermissionRelRepository userPermissionRelRepository;

    /**
     * query user info
     *
     * @return successful SecretPadResponse with user name
     */
    @PostMapping(value = "/get")
    @Operation(summary = "获取用户信息", description = "查询当前登录用户的基本信息")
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
    @Operation(summary = "修改用户密码", description = "用户修改自己的登录密码")
    @ApiResource(code = ApiResourceCodeConstants.USER_UPDATE_PWD)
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
    @Operation(summary = "删除用户", description = "根据用户名删除用户")
    @ApiResource(code = ApiResourceCodeConstants.USER_DELETE)
    public SecretPadResponse<Boolean> delete(@RequestBody String userName) {
        userService.delete(userName);
        userPermissionRelRepository.deleteByUpkUserKey(userName);
        return SecretPadResponse.success(Boolean.TRUE);
    }

    /**
     * Create user
     *
     * @param userCreateRequest
     * @return successful SecretPadResponse
     */
    @PostMapping(value = "/create")
    @Operation(summary = "创建用户", description = "根据部署模式和角色权限创建新用户")
    @ApiResource(code = ApiResourceCodeConstants.USER_CREATE)
    public SecretPadResponse<Boolean> createUser(@Valid @RequestBody UserCreateRequest userCreateRequest) {
        log.info("Received user create request: {}", userCreateRequest.getName());
        // 验证角色权限
        validateRolePermission(userCreateRequest.getRoleCode());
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
    
    /**
     * 验证角色创建权限
     * 权限层级：ADMIN（超级管理员）> INSTITUTION_ADMIN（机构管理员）> 其他角色
     * 1. ADMIN可以创建所有角色用户
     * 2. INSTITUTION_ADMIN可以创建除ADMIN和INSTITUTION_ADMIN外的其他角色用户
     * 3. 其他角色只能创建MODELING_ENGINEER用户
     */
    private void validateRolePermission(String roleCode) {
        UserContextDTO currentUser = UserContext.getUser();
        String userName = currentUser.getName();
        Set<String> currentUserRoles = getUserRoles(userName);
        
        log.info("Current user roles: {}, attempting to create user with role: {}", currentUserRoles, roleCode);
        
        // 超级管理员可以创建所有角色用户
        if (currentUserRoles.contains(RoleCodeConstants.ADMIN)) {
            log.info("Super admin creating user with role: {}", roleCode);
            return;
        }
        
        // 机构管理员可以创建除ADMIN和INSTITUTION_ADMIN外的其他角色用户
        if (currentUserRoles.contains(RoleCodeConstants.INSTITUTION_ADMIN)) {
            if (RoleCodeConstants.ADMIN.equals(roleCode) || RoleCodeConstants.INSTITUTION_ADMIN.equals(roleCode)) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, 
                    "机构管理员不能创建超级管理员或机构管理员用户");
            }
            log.info("Institution admin creating user with role: {}", roleCode);
            return;
        }
        
        // 其他角色只能创建建模工程师用户
        if (!RoleCodeConstants.MODELING_ENGINEER.equals(roleCode)) {
            throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, 
                "当前用户只能创建建模工程师用户");
        }
        log.info("Regular user creating modeling engineer with role: {}", roleCode);
    }
    
    /**
     * 获取用户的角色集合
     * @param userName 用户名
     * @return 用户角色集合
     */
    private Set<String> getUserRoles(String userName) {
        List<SysUserPermissionRelDO> userPermissions = userPermissionRelRepository.findByName(userName);
        return userPermissions.stream()
                .map(permission -> permission.getUpk().getTargetCode())
                .collect(Collectors.toSet());
    }

}
