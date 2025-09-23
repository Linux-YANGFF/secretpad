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

import org.secretflow.secretpad.common.errorcode.AuthErrorCode;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.errorcode.UserErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.enums.PermissionTargetTypeEnum;
import org.secretflow.secretpad.common.enums.PermissionUserTypeEnum;
import org.secretflow.secretpad.common.util.RestTemplateUtil;
import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.persistence.entity.SysUserPermissionRelDO;
import org.secretflow.secretpad.persistence.repository.UserAccountsRepository;
import org.secretflow.secretpad.persistence.repository.UserTokensRepository;
import org.secretflow.secretpad.persistence.repository.SysUserPermissionRelRepository;
import org.secretflow.secretpad.persistence.repository.SysRoleRepository;
import org.secretflow.secretpad.service.UserService;
import org.secretflow.secretpad.service.model.auth.UserCreateRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdatePwdRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdateRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserCreateRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserDeleteRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserUpdateStatusRequest;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.user.UserListVO;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.log.AdminLogParams;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.common.constant.role.RoleCodeConstants;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;

import com.google.common.collect.ImmutableMap;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;
import java.util.HashSet;

/**
 * @author beiwei
 * @date 2023/9/13
 */
@Service
@Slf4j
public class UserServiceImpl implements UserService {

    @Autowired
    private UserAccountsRepository userAccountsRepository;

    @Autowired
    private UserTokensRepository userTokensRepository;

    @Autowired
    private ExternalLogService externalLogService;

    @Autowired
    private EnvService envService;

    @Autowired
    private SysUserPermissionRelRepository sysUserPermissionRelRepository;

    @Autowired
    private SysRoleRepository sysRoleRepository;

    @Value("${secretpad.reset-password-error-max-attempts:5}")
    private Integer resetPasswordMaxAttempts;

    @Value("${secretpad.reset-password-error-lock-time-minutes:60}")
    private Integer resetPasswordLockMinutes;
    
    @Value("${secretpad.gateway}")
    private String gateway;
    
    @Value("${secretpad.center-platform-service}")
    private String centerPlatformService;
    
    private static final String HTTP_PREFIX = "http://";

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(UserCreateRequest request) {
        // 首先检查是否存在活跃用户
        Optional<AccountsDO> activeUserOptional = userAccountsRepository.findByName(request.getName());
        if (activeUserOptional.isPresent()) {
            String warnStr = String.format("Cancel create account. The name(%s) already exists in db.", request.getName());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }
        
        // 检查是否存在软删除的用户
        Optional<AccountsDO> deletedUserOptional = userAccountsRepository.findByName(request.getName());
        if (deletedUserOptional.isPresent()) {
            AccountsDO deletedUser = deletedUserOptional.get();
            if (deletedUser.getIsDeleted()) {
                log.info("Found soft deleted user with same name: {}, will update it with new user info", request.getName());
                // 更新软删除用户的信息为新用户信息
                updateSoftDeletedUser(deletedUser, request);
                return;
            }
        }
        
        // 创建新用户
        AccountsDO accountRequest;
        
        // 在边缘节点创建建模工程师时，需要同步到中心节点
        log.info("Creating user: {}, roleCode: {}, isEdge: {}", request.getName(), request.getRoleCode(), envService.isEdge());
        if (envService.isEdge() && RoleCodeConstants.MODELING_ENGINEER.equals(request.getRoleCode())) {
            log.info("Edge node creating modeling engineer, will sync to center: {}", request.getName());
            syncModelingEngineerToCenter(request);
            
            // 使用工厂方法创建边缘节点用户
            accountRequest = AccountsDO.createEdgeNodeUser(
                request.getName(),
                request.getPasswordHash(),
                envService.getPlatformNodeId(),
                request.getRoleCode(),
                request.getDescription(),
                request.getFullName(),
                request.getStatus()
            );
            log.info("Set local storage attributes for modeling engineer: {}", request.getName());
        } else {
            // 使用工厂方法创建普通用户
            accountRequest = AccountsDO.createNewUser(
                request.getName(),
                request.getPasswordHash(),
                request.getOwnerType(),
                request.getOwnerId(),
                request.getRoleCode(),
                request.getOwnerId(),
                request.getDescription(),
                request.getFullName(),
                request.getStatus()
            );
        }
    
        userAccountsRepository.saveAndFlush(accountRequest);
        log.info("User created successfully: {}", request.getName());
        
        // 保存用户权限关系
        SysUserPermissionRelDO permissionRel = new SysUserPermissionRelDO();
        SysUserPermissionRelDO.UPK upk = new SysUserPermissionRelDO.UPK();
        upk.setUserKey(request.getName());
        upk.setTargetCode(request.getRoleCode());
        permissionRel.setUpk(upk);
        permissionRel.setUserType(PermissionUserTypeEnum.EDGE_USER);
        permissionRel.setTargetType(PermissionTargetTypeEnum.ROLE);
        sysUserPermissionRelRepository.saveAndFlush(permissionRel);
        log.info("User permission relation saved: user={}, role={}", request.getName(), request.getRoleCode());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String userName) {
        Optional<AccountsDO> accountsDOOptional = userAccountsRepository.findByName(userName);
        if (!accountsDOOptional.isPresent()) {
            String warnStr = String.format("Cancel delete account. The name(%s) does not exist in db.", userName);
            log.warn(warnStr);
            throw SecretpadException.of(AuthErrorCode.USER_NOT_FOUND, warnStr);
        }
        
        AccountsDO accountsDO = accountsDOOptional.get();
        
        // Prevent deletion of ADMIN user
        if (RoleCodeConstants.ADMIN.equals(accountsDO.getRoleCode())) {
            String errorStr = String.format("Cannot delete ADMIN user: %s", userName);
            log.warn(errorStr);
            throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, errorStr);
        }
        
        // 验证删除权限
        validateDeletePermission(accountsDO);
        
        // 在边缘节点删除建模工程师时，需要同步删除中心节点
        log.info("Deleting user: {}, roleCode: {}, isEdge: {}", userName, accountsDO.getRoleCode(), envService.isEdge());
        if (envService.isEdge() && RoleCodeConstants.MODELING_ENGINEER.equals(accountsDO.getRoleCode())) {
            log.info("Edge node deleting modeling engineer, will sync delete to center: {}", userName);
            syncDeleteModelingEngineerToCenter(userName);
        }
        
        // 删除用户权限关系
        sysUserPermissionRelRepository.deleteByUpkUserKey(userName);
        log.info("User permission relations deleted: {}", userName);
        
        // 删除用户token
        userTokensRepository.deleteByName(userName);
        log.info("User tokens deleted: {}", userName);
        
        // 删除用户账户
        userAccountsRepository.deleteByName(userName);
        log.info("User deleted successfully: {}", userName);
        
        // 记录删除日志
        externalLogService.adminLog(
                "删除用户",
                "user.delete", 
                AdminLogParams.success(AdminLogParams.OperationType.DELETE, AdminLogParams.Module.USER)
                    .addRequestParam("name", userName)
            );
    }

    /**
     * sync delete modeling engineer to center node
     */
    /**
     * 通用的删除用户同步到中心节点方法（软删除）
     */
    private void syncDeleteUserToCenter(String nodeId, String userName) {
        try {
            NodeUserDeleteRequest nodeUserDeleteRequest = new NodeUserDeleteRequest();
            nodeUserDeleteRequest.setNodeId(nodeId);
            nodeUserDeleteRequest.setName(userName);
            
            String centerUserDeleteUrl = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/deleteUser";
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Syncing delete user to center: {}, URL: {}, Headers: {}", userName, centerUserDeleteUrl, headers);
            SecretPadResponse response = RestTemplateUtil.sendPostJson(centerUserDeleteUrl, nodeUserDeleteRequest, headers, SecretPadResponse.class);
            
            if (response == null) {
                log.error("Received null response when syncing delete user to center");
                throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, "同步删除用户到中心节点失败: 响应为空");
            }
            
            if (response.getStatus() == null || response.getStatus().getCode() != 0) {
                String errorMsg = response.getStatus() != null ? response.getStatus().getMsg() : "未知错误";
                log.error("Failed to sync delete user to center: {}", errorMsg);
                throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, "同步删除用户到中心节点失败: " + errorMsg);
            }
            
            log.info("Successfully synced delete user to center: {}", userName);
        } catch (Exception e) {
            log.error("Error syncing delete user to center", e);
            throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, "同步删除用户到中心节点失败: " + e.getMessage());
        }
    }

    private void syncDeleteModelingEngineerToCenter(String userName) {
        syncDeleteUserToCenter(envService.getPlatformNodeId(), userName);
    }

    /**
     * 通用的用户同步到中心节点方法
     */
    private void syncUserToCenter(String nodeId, String name, String passwordHash, 
                                    String description, String fullName, Boolean status) {
        try {
            NodeUserCreateRequest nodeUserRequest = new NodeUserCreateRequest();
            nodeUserRequest.setNodeId(nodeId);
            nodeUserRequest.setName(name);
            nodeUserRequest.setPasswordHash(passwordHash);
            nodeUserRequest.setDescription(description);
            nodeUserRequest.setFullName(fullName);
            nodeUserRequest.setStatus(status);
            
            String centerUserNodeUrl = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/createUser";
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", "secretpad.hifoxnha.svc");
            
            log.info("Syncing user to center: {}, URL: {}, Headers: {}", name, centerUserNodeUrl, headers);
            SecretPadResponse response = RestTemplateUtil.sendPostJson(centerUserNodeUrl, nodeUserRequest, headers, SecretPadResponse.class);
            
            if (response == null) {
                log.error("Received null response when syncing user to center");
                throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, "同步用户到中心节点失败: 响应为空");
            }
            
            if (response.getStatus() == null || response.getStatus().getCode() != 0) {
                String errorMsg = response.getStatus() != null ? response.getStatus().getMsg() : "未知错误";
                log.error("Failed to sync user to center: {}", errorMsg);
                throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, "同步用户到中心节点失败: " + errorMsg);
            }
            
            log.info("Successfully synced user to center: {}", name);
        } catch (Exception e) {
            log.error("Error syncing user to center", e);
            throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, "同步用户到中心节点失败: " + e.getMessage());
        }
    }

    /**
     * sync modeling engineer to center node
     */
    private void syncModelingEngineerToCenter(UserCreateRequest request) {
        syncUserToCenter(envService.getPlatformNodeId(), request.getName(), request.getPasswordHash(), 
                        request.getDescription(), request.getFullName(), request.getStatus());
    }
    
    /**
     * 更新软删除用户的信息为新用户信息
     *
     * @param deletedUser 软删除的用户
     * @param request 新用户创建请求
     */
    private void updateSoftDeletedUser(AccountsDO deletedUser, UserCreateRequest request) {
        log.info("Updating soft deleted user: {} with new user info", deletedUser.getName());
        
        // 处理边缘节点建模工程师同步逻辑
        if (envService.isEdge() && RoleCodeConstants.MODELING_ENGINEER.equals(request.getRoleCode())) {
            log.info("Edge node updating modeling engineer, will sync to center: {}", request.getName());
            syncModelingEngineerToCenter(request);
            
            // 使用工厂方法更新边缘节点用户信息
            deletedUser.updateEdgeNodeUserInfo(
                request.getPasswordHash(),
                envService.getPlatformNodeId(),
                request.getRoleCode(),
                request.getDescription(),
                request.getFullName(),
                request.getStatus()
            );
            log.info("Set local storage attributes for modeling engineer: {}", request.getName());
        } else {
            // 使用工厂方法更新普通用户信息
            deletedUser.updateUserInfo(
                request.getPasswordHash(),
                request.getOwnerType(),
                request.getOwnerId(),
                request.getRoleCode(),
                request.getOwnerId(),
                request.getDescription(),
                request.getFullName(),
                request.getStatus()
            );
        }
        
        userAccountsRepository.saveAndFlush(deletedUser);
        log.info("Soft deleted user updated successfully: {}", request.getName());
        
        // 更新用户权限关系
        updateUserPermissionForRestoredUser(request.getName(), request.getRoleCode());
    }
    
    /**
     * 为恢复的用户更新权限关系
     *
     * @param userName 用户名
     * @param roleCode 角色代码
     */
    private void updateUserPermissionForRestoredUser(String userName, String roleCode) {
        // 删除旧的权限关系
        sysUserPermissionRelRepository.deleteByUpkUserKey(userName);
        
        // 创建新的权限关系
        SysUserPermissionRelDO permissionRel = new SysUserPermissionRelDO();
        SysUserPermissionRelDO.UPK upk = new SysUserPermissionRelDO.UPK();
        upk.setUserKey(userName);
        upk.setTargetCode(roleCode);
        permissionRel.setUpk(upk);
        permissionRel.setUserType(PermissionUserTypeEnum.EDGE_USER);
        permissionRel.setTargetType(PermissionTargetTypeEnum.ROLE);
        sysUserPermissionRelRepository.saveAndFlush(permissionRel);
        log.info("User permission relation updated for restored user: user={}, role={}", userName, roleCode);
    }

    @Transactional(noRollbackFor = SecretpadException.class)
    @Override
    public void updatePwd(UserUpdatePwdRequest request) {

        AccountsDO userDO = getUserByName(request.getName());
        LocalDateTime currentTime = LocalDateTime.now();
        LocalDateTime gmtPasswdResetRelease = userDO.getGmtPasswdResetRelease();
        Boolean isUnlock = Boolean.FALSE;

        if (Objects.nonNull(gmtPasswdResetRelease)) {
            Duration duration = Duration.between(currentTime, gmtPasswdResetRelease);
            if (duration.toMinutes() > 0) {
                if (userDO.getPasswdResetFailedAttempts() >= resetPasswordMaxAttempts) {
                    Long minutes = duration.toMinutes();
                    throw SecretpadException.of(AuthErrorCode.USER_IS_LOCKED, String.valueOf(minutes));
                }
            } else {
                isUnlock = Boolean.TRUE;
                //release reset password lock
                userDO.setGmtPasswdResetRelease(null);
                userDO.setPasswdResetFailedAttempts(null);
                userDO.setGmtModified(LocalDateTime.now());
                userAccountsRepository.save(userDO);
            }
        }
        if (!StringUtils.equals(request.getNewPasswordHash(), request.getConfirmPasswordHash())) {
            throw SecretpadException.of(UserErrorCode.USER_UPDATE_PASSWORD_ERROR_INCONSISTENT);
        }

        if (StringUtils.equals(request.getOldPasswordHash(), request.getNewPasswordHash())) {
            throw SecretpadException.of(UserErrorCode.USER_UPDATE_PASSWORD_ERROR_SAME);
        }
        //checkPassword success
        if (userDO.getPasswordHash().equals(request.getOldPasswordHash())) {
            //lock invalid
            if (!isUnlock) {
                userDO.setGmtPasswdResetRelease(null);
                userDO.setPasswdResetFailedAttempts(null);
                userDO.setGmtModified(LocalDateTime.now());
                userDO.setPasswordHash(request.getNewPasswordHash());
                userAccountsRepository.save(userDO);
                //after remove need remove user all token
                userTokensRepository.deleteByName(request.getName());
            }
            externalLogService.adminLog(
                "用户密码重置",
                "user.reset_password", 
                AdminLogParams.success(AdminLogParams.OperationType.UPDATE, AdminLogParams.Module.USER)
                    .addRequestParam("name", request.getName())
            );
            return;
        }

        userDO.setPasswdResetFailedAttempts(Objects.isNull(userDO.getPasswdResetFailedAttempts()) ? 1 : userDO.getPasswdResetFailedAttempts() + 1);
        if (userDO.getPasswdResetFailedAttempts() >= resetPasswordMaxAttempts) {
            userDO.setGmtPasswdResetRelease(currentTime.plusMinutes(resetPasswordLockMinutes));
            userLock(userDO);
            throw SecretpadException.of(AuthErrorCode.RESET_PASSWORD_IS_LOCKED, String.valueOf(resetPasswordLockMinutes));
        }
        userLock(userDO);
        throw SecretpadException.of(AuthErrorCode.USER_PASSWORD_ERROR, String.valueOf(resetPasswordMaxAttempts - userDO.getPasswdResetFailedAttempts()));


    }

    @Override
    public AccountsDO getUserByName(String userName) {
        Optional<AccountsDO> userOptional = userAccountsRepository.findByName(userName);
        if (userOptional.isEmpty()) {
            throw SecretpadException.of(AuthErrorCode.USER_NOT_FOUND, "9");
        }
        return userOptional.get();
    }

    @Override
    public AccountsDO queryUserByName(String userName) {
        Optional<AccountsDO> userOptional = userAccountsRepository.findByName(userName);
        return userOptional.orElse(null);
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void userLock(AccountsDO accountsDO) {
        accountsDO.setGmtModified(LocalDateTime.now());
        userAccountsRepository.save(accountsDO);
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void userUnlock(AccountsDO accountsDO) {
        accountsDO.setGmtModified(LocalDateTime.now());
        accountsDO.setLockedInvalidTime(null);
        accountsDO.setFailedAttempts(null);
        userAccountsRepository.save(accountsDO);

    }

    @Override
    public AccountsDO findLockedUser() {
        Optional<AccountsDO> userOptional = userAccountsRepository.findLockedUser();
        return userOptional.orElse(null);
    }

    @Override
    public List<UserListVO> getCenterAccountList() {
        List<AccountsDO> centerUsers = userAccountsRepository.findByOwnerType(UserOwnerTypeEnum.CENTER);
        // 过滤掉ADMIN超级管理员用户
        List<AccountsDO> filteredUsers = centerUsers.stream()
                .filter(user -> !RoleCodeConstants.ADMIN.equals(user.getRoleCode()))
                .collect(java.util.stream.Collectors.toList());
        return convertToUserListVO(filteredUsers);
    }

    @Override
    public List<UserListVO> getInstitutionDeveloperList() {
        List<AccountsDO> institutionDevelopers = userAccountsRepository.findByOwnerTypeAndRoleCode(
                UserOwnerTypeEnum.EDGE, RoleCodeConstants.MODELING_ENGINEER);
        return convertToUserListVO(institutionDevelopers);
    }

    @Override
    public List<UserListVO> getNodeUserList() {
        String currentNodeId = envService.getPlatformNodeId();
        List<AccountsDO> nodeUsers = userAccountsRepository.findByOwnerId(currentNodeId);
        List<AccountsDO> filteredUsers = nodeUsers.stream()
                .filter(user -> !RoleCodeConstants.ADMIN.equals(user.getRoleCode()))
                .collect(java.util.stream.Collectors.toList());
        return convertToUserListVO(filteredUsers);
    }

    /**
     * Convert AccountsDO list to UserListVO list
     *
     * @param accounts list of AccountsDO
     * @return list of UserListVO
     */
    private List<UserListVO> convertToUserListVO(List<AccountsDO> accounts) {
        List<UserListVO> result = new ArrayList<>();
        for (AccountsDO account : accounts) {
            // Filter out ADMIN users from the list
            if (RoleCodeConstants.ADMIN.equals(account.getRoleCode())) {
                continue;
            }
            
            // Get user roles
            List<SysUserPermissionRelDO> userPermissions = sysUserPermissionRelRepository.findByName(account.getName());
            List<String> roles = new ArrayList<>();
            for (SysUserPermissionRelDO permission : userPermissions) {
                 roles.add(permission.getUpk().getTargetCode());
             }

            UserListVO userListVO = UserListVO.builder()
                    .userName(account.getName())
                    .roles(roles)
                    .createTime(account.getGmtCreate())
                    .description(account.getDescription())
                    .fullName(account.getName()) // Use name as fullName
                    .status(account.getStatus())
                    .ownerType(account.getOwnerType().name())
                    .roleCode(account.getRoleCode())
                    .build();
            result.add(userListVO);
        }
        return result;
    }

    @Override
    public Set<String> getUserRoles(String userName) {
        // 直接从user_accounts表查询role_code
        AccountsDO user = queryUserByName(userName);
        Set<String> roles = new HashSet<>();
        if (user != null && user.getRoleCode() != null) {
            roles.add(user.getRoleCode());
        }
        return roles;
    }

    @Override
    public void validateRolePermission(String roleCode) {
        // 首先验证角色代码是否存在
        validateRoleCodeExists(roleCode);
        
        UserContextDTO currentUser = UserContext.getUser();
        String userName = currentUser.getName();
        Set<String> currentUserRoles = getUserRoles(userName);
        
        log.info("Current user roles: {}, attempting to create user with role: {}", currentUserRoles, roleCode);
        
        // 超级管理员可以创建所有角色用户
        if (currentUserRoles.contains(RoleCodeConstants.ADMIN)) {
            log.info("Super admin creating user with role: {}", roleCode);
            return;
        }
        
        // 检查是否具有ALL_INTERFACE_RESOURCE_INSTITUTION权限（系统管理员/机构管理员）
        boolean hasInstitutionAdminPermission = currentUser.containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_INSTITUTION) ||
                                               currentUserRoles.contains(RoleCodeConstants.INSTITUTION_ADMIN);
        
        if (hasInstitutionAdminPermission) {
            // ALL_INTERFACE_RESOURCE_INSTITUTION管理员不能创建同等级或更高级别的用户
            if (RoleCodeConstants.ADMIN.equals(roleCode) || RoleCodeConstants.INSTITUTION_ADMIN.equals(roleCode)) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, 
                    "系统管理员/机构管理员不能创建超级管理员或同等级管理员用户");
            }
            log.info("Institution/System admin creating user with role: {}", roleCode);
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
     * 验证角色代码是否存在于数据库中
     * @param roleCode 角色代码
     */
    private void validateRoleCodeExists(String roleCode) {
        if (StringUtils.isBlank(roleCode)) {
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "角色代码不能为空");
        }
        
        boolean roleExists = sysRoleRepository.existsById(roleCode);
        if (!roleExists) {
            String errorMsg = String.format("角色代码 '%s' 不存在，请使用有效的角色代码", roleCode);
            log.warn("Role validation failed: {}", errorMsg);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, errorMsg);
        }
        
        log.info("Role code validation passed: {}", roleCode);
    }

    /**
     * 验证删除用户的权限
     */
    private void validateDeletePermission(AccountsDO targetUser) {
        UserContextDTO currentUser = UserContext.getUser();
        String currentUserName = currentUser.getName();
        Set<String> currentUserRoles = getUserRoles(currentUserName);
        
        // 超级管理员可以删除除自己外的所有用户
        if (currentUserRoles.contains(RoleCodeConstants.ADMIN)) {
            if (currentUserName.equals(targetUser.getName())) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "不能删除自己的账户");
            }
            return;
        }
        
        // 检查是否具有ALL_INTERFACE_RESOURCE_INSTITUTION权限（系统管理员/机构管理员）
        boolean hasInstitutionAdminPermission = currentUser.containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_INSTITUTION) ||
                                               currentUserRoles.contains(RoleCodeConstants.INSTITUTION_ADMIN);
        
        if (hasInstitutionAdminPermission) {
            // ALL_INTERFACE_RESOURCE_INSTITUTION管理员不能删除同等级或更高级别的用户
            if (RoleCodeConstants.ADMIN.equals(targetUser.getRoleCode()) || 
                RoleCodeConstants.INSTITUTION_ADMIN.equals(targetUser.getRoleCode())) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, 
                    "系统管理员/机构管理员不能删除超级管理员或同等级管理员用户");
            }
            
            // 不能删除自己
            if (currentUserName.equals(targetUser.getName())) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "不能删除自己的账户");
            }
            
            log.info("Institution/System admin deleting user: {}", targetUser.getName());
            return;
        }
        
        // 其他角色不能删除用户
        throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "当前用户没有删除用户的权限");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(UserUpdateRequest userUpdateRequest) {
        String userName = userUpdateRequest.getName();
        log.info("Updating user: {}", userName);
        
        // 查找用户
        AccountsDO user = getUserByName(userName);
        if (user == null) {
            throw SecretpadException.of(AuthErrorCode.USER_NOT_FOUND);
        }
        
        // 检查是否为ADMIN用户，不允许更新
        if ("ADMIN".equals(user.getRoleCode())) {
            String errorStr = String.format("Cannot update ADMIN user: %s", userName);
            log.warn(errorStr);
            throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, errorStr);
        }
        
        // 保存原始角色和状态，用于同步逻辑判断
        String originalRoleCode = user.getRoleCode();
        Boolean originalStatus = user.getStatus();
        
        // 更新用户基本信息
        boolean userUpdated = false;
        if (userUpdateRequest.getDescription() != null) {
            user.setDescription(userUpdateRequest.getDescription());
            userUpdated = true;
        }
        
        if (userUpdateRequest.getStatus() != null) {
            user.setStatus(userUpdateRequest.getStatus());
            userUpdated = true;
        }
        
        if (userUpdateRequest.getPasswordHash() != null) {
            user.setPasswordHash(userUpdateRequest.getPasswordHash());
            userUpdated = true;
        }
        
        if (userUpdateRequest.getRoleCode() != null && !userUpdateRequest.getRoleCode().equals(user.getRoleCode())) {
            // 验证角色权限
            validateRolePermission(userUpdateRequest.getRoleCode());
            
            // 更新用户角色
            user.setRoleCode(userUpdateRequest.getRoleCode());
            userUpdated = true;
            
            // 更新SysUserPermissionRelDO表
            updateUserPermissionRel(userName, userUpdateRequest.getRoleCode());
        }
        
        if (userUpdated) {
            user.setGmtModified(LocalDateTime.now());
            userAccountsRepository.save(user);
            log.info("User updated successfully: {}", userName);
            
            // 处理边缘节点MODELING_ENGINEER用户的同步逻辑
            if (envService.isEdge()) {
                handleModelingEngineerSync(userName, originalRoleCode, userUpdateRequest.getRoleCode(), 
                                         originalStatus, userUpdateRequest.getStatus(), user);
            }
            
            // 记录更新日志
            externalLogService.adminLog(
                "更新用户",
                "user.update", 
                AdminLogParams.success(AdminLogParams.OperationType.UPDATE, AdminLogParams.Module.USER)
                    .addRequestParam("name", userName)
                    .addRequestParam("roleCode", userUpdateRequest.getRoleCode())
                    .addRequestParam("description", userUpdateRequest.getDescription())
                    .addRequestParam("status", userUpdateRequest.getStatus())
            );
        }
    }
    
    /**
     * 处理边缘节点MODELING_ENGINEER用户的同步逻辑
     *
     * @param userName 用户名
     * @param originalRoleCode 原始角色代码
     * @param newRoleCode 新角色代码
     * @param originalStatus 原始状态
     * @param newStatus 新状态
     * @param user 用户对象
     */
    private void handleModelingEngineerSync(String userName, String originalRoleCode, String newRoleCode, 
                                           Boolean originalStatus, Boolean newStatus, AccountsDO user) {
        try {
            // 需求1: 用户角色变更为MODELING_ENGINEER时，中心节点需要同步创建该用户
            if (!RoleCodeConstants.MODELING_ENGINEER.equals(originalRoleCode) && 
                (RoleCodeConstants.MODELING_ENGINEER.equals(newRoleCode) && newRoleCode != null)) {
                log.info("User role changed to MODELING_ENGINEER, syncing to center: {}", userName);
                syncModelingEngineerToCenter(user);
            }
            
            // 需求2: MODELING_ENGINEER用户角色变更为其他管理员时，中心节点需要软删除该用户
            else if (RoleCodeConstants.MODELING_ENGINEER.equals(originalRoleCode) && 
                    !RoleCodeConstants.MODELING_ENGINEER.equals(newRoleCode) && newRoleCode != null) {
                log.info("MODELING_ENGINEER user role changed to other role, soft deleting in center: {}", userName);
                syncSoftDeleteModelingEngineerToCenter(userName);
            }
            
            // 需求3和4: MODELING_ENGINEER用户状态变更时，中心节点需要同步状态
            else if (newStatus != null && !Objects.equals(originalStatus, newStatus)) {
                log.info("MODELING_ENGINEER user status changed, syncing to center: {} from {} to {}", 
                        userName, originalStatus, newStatus);
                syncModelingEngineerStatusToCenter(userName, newStatus);
            }
        } catch (Exception e) {
            log.error("Failed to sync MODELING_ENGINEER user changes to center for user: {}", userName, e);
            // 不抛出异常，避免影响本地用户更新
        }
    }
    
    /**
     * 同步MODELING_ENGINEER用户到中心节点
     *
     * @param user 用户对象
     */
    private void syncModelingEngineerToCenter(AccountsDO user) {
        if (!envService.isEdge()) {
            return;
        }
        
        syncUserToCenter(user.getOwnerId(), user.getName(), user.getPasswordHash(), 
                        user.getDescription(), user.getFullName(), user.getStatus());
    }
    
    /**
     * 软删除中心节点的INSTITUTION_ADMIN用户
     *
     * @param userName 用户名
     */
    private void syncSoftDeleteModelingEngineerToCenter(String userName) {
        if (!envService.isEdge()) {
            return;
        }
        
        // 获取用户信息以获取nodeId
        Optional<AccountsDO> userOpt = userAccountsRepository.findByName(userName);
        if (userOpt.isPresent()) {
            syncDeleteUserToCenter(userOpt.get().getOwnerId(), userName);
        } else {
            log.error("User not found when trying to sync delete to center: {}", userName);
        }
    }
    
    /**
     * 同步MODELING_ENGINEER用户状态到中心节点
     *
     * @param userName 用户名
     * @param status 新状态
     */
    private void syncModelingEngineerStatusToCenter(String userName, Boolean status) {
        if (!envService.isEdge()) {
            return;
        }
        
        try {
            // 获取用户信息以获取nodeId
            Optional<AccountsDO> userOpt = userAccountsRepository.findByName(userName);
            if (!userOpt.isPresent()) {
                log.error("User not found when trying to sync status to center: {}", userName);
                return;
            }
            
            NodeUserUpdateStatusRequest request = new NodeUserUpdateStatusRequest();
            request.setNodeId(userOpt.get().getOwnerId());
            request.setName(userName);
            request.setStatus(status);
            
            String url = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/updateStatus";
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Syncing user status to center: {} -> {}, URL: {}, Headers: {}", userName, status, url, headers);
            SecretPadResponse response = RestTemplateUtil.sendPostJson(url, request, headers, SecretPadResponse.class);
            
            if (response != null && response.getStatus() != null && response.getStatus().getCode() == 0) {
                log.info("Successfully synced MODELING_ENGINEER user status to center: {} -> {}", userName, status);
            } else {
                log.error("Failed to sync MODELING_ENGINEER user status to center: {}, response: {}", userName, response);
            }
        } catch (Exception e) {
            log.error("Error syncing MODELING_ENGINEER user status to center: {}", userName, e);
        }
    }
    
    /**
     * 更新用户权限关系
     *
     * @param userName 用户名
     * @param newRoleCode 新角色代码
     */
    private void updateUserPermissionRel(String userName, String newRoleCode) {
        // 删除旧的权限关系
        sysUserPermissionRelRepository.deleteByUpkUserKey(userName);
        
        // 创建新的权限关系
        SysUserPermissionRelDO.UPK upk = new SysUserPermissionRelDO.UPK();
        upk.setUserKey(userName);
        upk.setTargetCode(newRoleCode);
        
        SysUserPermissionRelDO permissionRel = new SysUserPermissionRelDO();
        permissionRel.setUpk(upk);
        permissionRel.setUserType(PermissionUserTypeEnum.USER);
        permissionRel.setTargetType(PermissionTargetTypeEnum.ROLE);
        permissionRel.setGmtCreate(LocalDateTime.now());
        permissionRel.setGmtModified(LocalDateTime.now());
        
        sysUserPermissionRelRepository.save(permissionRel);
        log.info("Updated user permission relation for user: {}, new role: {}", userName, newRoleCode);
    }

}
