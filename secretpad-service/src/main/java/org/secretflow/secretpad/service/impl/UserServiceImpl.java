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
import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.persistence.entity.SysUserPermissionRelDO;
import org.secretflow.secretpad.persistence.repository.UserAccountsRepository;
import org.secretflow.secretpad.persistence.repository.UserTokensRepository;
import org.secretflow.secretpad.persistence.repository.SysUserPermissionRelRepository;
import org.secretflow.secretpad.service.UserService;
import org.secretflow.secretpad.service.model.auth.UserCreateRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdatePwdRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserCreateRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserDeleteRequest;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.log.AdminLogParams;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.common.constant.role.RoleCodeConstants;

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
        Optional<AccountsDO> accountsDOOptional = userAccountsRepository.findByName(request.getName());
        if (accountsDOOptional.isPresent()) {
            String warnStr = String.format("Cancel create account. The name(%s) already exists in db.", request.getName());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }
        
        AccountsDO accountRequest = new AccountsDO();
        accountRequest.setOwnerType(request.getOwnerType());
        accountRequest.setOwnerId(request.getOwnerId());
        accountRequest.setName(request.getName());
        accountRequest.setPasswordHash(request.getPasswordHash());
        accountRequest.setRoleCode(request.getRoleCode());
        accountRequest.setInstId(request.getOwnerId() != null ? request.getOwnerId() : "");
        // Login scope validation is now handled by role-based logic in AuthServiceImpl
        
        // 在边缘节点创建建模工程师时，需要同步到中心节点
        log.info("Creating user: {}, roleCode: {}, isEdge: {}", request.getName(), request.getRoleCode(), envService.isEdge());
        if (envService.isEdge() && RoleCodeConstants.MODELING_ENGINEER.equals(request.getRoleCode())) {
            log.info("Edge node creating modeling engineer, will sync to center: {}", request.getName());
            syncModelingEngineerToCenter(request);
            
            accountRequest.setSyncToCenter(true);
            accountRequest.setSourceNodeId(envService.getPlatformNodeId());
            accountRequest.setOwnerType(UserOwnerTypeEnum.EDGE);
            accountRequest.setOwnerId(envService.getPlatformNodeId());
            log.info("Set local storage attributes for modeling engineer: {}", request.getName());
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
    private void syncDeleteModelingEngineerToCenter(String userName) {
        try {
            NodeUserDeleteRequest nodeUserDeleteRequest = new NodeUserDeleteRequest();
            nodeUserDeleteRequest.setNodeId(envService.getPlatformNodeId());
            nodeUserDeleteRequest.setName(userName);
            
            String centerUserDeleteUrl = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/deleteUser";
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Syncing delete modeling engineer to center: {}, URL: {}, Headers: {}", userName, centerUserDeleteUrl, headers);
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
            
            log.info("Successfully synced delete modeling engineer to center: {}", userName);
        } catch (Exception e) {
            log.error("Error syncing delete modeling engineer to center", e);
            throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, "同步删除用户到中心节点失败: " + e.getMessage());
        }
    }

    /**
     * sync modeling engineer to center node
     */
    private void syncModelingEngineerToCenter(UserCreateRequest request) {
        try {
            NodeUserCreateRequest nodeUserRequest = new NodeUserCreateRequest();
            nodeUserRequest.setNodeId(envService.getPlatformNodeId());
            nodeUserRequest.setName(request.getName());
            nodeUserRequest.setPasswordHash(request.getPasswordHash());
            
            String centerUserNodeUrl = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/createUser";
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Syncing modeling engineer to center: {}, URL: {}, Headers: {}", request.getName(), centerUserNodeUrl, headers);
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
            
            log.info("Successfully synced modeling engineer to center: {}", request.getName());
        } catch (Exception e) {
            log.error("Error syncing modeling engineer to center", e);
            throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, "同步用户到中心节点失败: " + e.getMessage());
        }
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
    

}
