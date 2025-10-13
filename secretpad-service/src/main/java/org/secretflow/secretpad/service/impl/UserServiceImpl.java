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
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.service.UserService;
import org.secretflow.secretpad.service.model.auth.UserCreateRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdatePwdRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdateRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserCreateRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserDeleteRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserUpdateRequest;
import org.secretflow.secretpad.service.model.auth.ResetNodeUserPwdRequest;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.user.UserListVO;
import org.secretflow.secretpad.service.model.user.PageNodeUserRequest;
import org.secretflow.secretpad.service.model.user.PageCenterAccountRequest;
import org.secretflow.secretpad.service.model.user.PageInstitutionDeveloperRequest;
import org.secretflow.secretpad.service.model.common.SecretPadPageResponse;
import org.secretflow.secretpad.persistence.repository.UserAccountsCustomRepository;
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
import org.springframework.data.domain.Pageable;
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
import java.util.stream.Collectors;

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
    private UserAccountsCustomRepository userAccountsCustomRepository;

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

    @Autowired
    private NodeRepository nodeRepository;

    @Value("${secretpad.reset-password-error-max-attempts:5}")
    private Integer resetPasswordMaxAttempts;

    @Value("${secretpad.reset-password-error-lock-time-minutes:60}")
    private Integer resetPasswordLockMinutes;
    
    @Value("${secretpad.gateway}")
    private String gateway;
    
    @Value("${secretpad.center-platform-service}")
    private String centerPlatformService;
    
    private static final String HTTP_PREFIX = "http://";

    /**
     * Validate center node configuration before attempting sync operations
     * 
     * @param userName user name for logging purposes
     * @return true if configuration is valid, false otherwise
     */
    private boolean validateCenterNodeConfiguration(String userName) {
        if (StringUtils.isBlank(gateway)) {
            log.warn("Gateway configuration is empty, skipping sync to center for user: {}", userName);
            return false;
        }
        
        if (StringUtils.isBlank(centerPlatformService)) {
            log.warn("Center platform service configuration is empty, skipping sync to center for user: {}", userName);
            return false;
        }
        
        return true;
    }

    /**
     * Handle sync exceptions with unified error handling
     * 
     * @param operation operation description for logging
     * @param e exception to handle
     * @throws SecretpadException unified exception with appropriate error message
     */
    private void handleSyncException(String operation, Exception e) {
        log.error("Failed to {}: {}", operation, e.getMessage());
        throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, 
            String.format("Sync operation failed: %s", e.getMessage()));
    }

    /**
     * Validate sync response and handle errors
     * 
     * @param response API response
     * @param operation operation description for logging
     * @throws SecretpadException if response is invalid or contains errors
     */
    private void validateSyncResponse(SecretPadResponse response, String operation) {
        if (response == null || response.getStatus() == null || response.getStatus().getCode() != 0) {
            String errorMsg = response != null && response.getStatus() != null ? 
                response.getStatus().getMsg() : "Unknown error";
            log.error("Sync operation failed for {}: {}", operation, errorMsg);
            throw SecretpadException.of(SystemErrorCode.REMOTE_CALL_ERROR, 
                String.format("Sync operation failed: %s", errorMsg));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(UserCreateRequest request) {
        Optional<AccountsDO> activeUserOptional = userAccountsRepository.findByName(request.getName());
        if (activeUserOptional.isPresent()) {
            String warnStr = String.format("Cancel create account. The name(%s) already exists in db.", request.getName());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }
        
        Optional<AccountsDO> deletedUserOptional = userAccountsRepository.findByName(request.getName());
        if (deletedUserOptional.isPresent()) {
            AccountsDO deletedUser = deletedUserOptional.get();
            if (deletedUser.getIsDeleted()) {
                log.info("Found soft deleted user with same name: {}, will update it with new user info", request.getName());
                updateSoftDeletedUser(deletedUser, request);
                return;
            }
        }
        
        AccountsDO accountRequest;
        log.info("Creating user: {}, roleCode: {}, isEdge: {}", request.getName(), request.getRoleCode(), envService.isEdge());
        if (envService.isEdge() && RoleCodeConstants.MODELING_ENGINEER.equals(request.getRoleCode())) {
            log.info("Edge node creating modeling engineer, will sync to center: {}", request.getName());
            syncModelingEngineerToCenter(request);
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
            throw SecretpadException.of(UserErrorCode.USER_NOT_FOUND, warnStr);
        }
        
        AccountsDO accountsDO = accountsDOOptional.get();
        if (RoleCodeConstants.ADMIN.equals(accountsDO.getRoleCode())) {
            String errorStr = String.format("Cannot delete ADMIN user: %s", userName);
            log.warn(errorStr);
            throw SecretpadException.of(UserErrorCode.USER_DELETE_FAILED, errorStr);
        }
        
        validateDeletePermission(accountsDO);
        log.info("Deleting user: {}, roleCode: {}, isEdge: {}", userName, accountsDO.getRoleCode(), envService.isEdge());
        if (envService.isEdge() && RoleCodeConstants.MODELING_ENGINEER.equals(accountsDO.getRoleCode())) {
            log.info("Edge node deleting modeling engineer, will sync delete to center: {}", userName);
            syncDeleteUserToCenter(envService.getPlatformNodeId(), userName);
        }

        sysUserPermissionRelRepository.deleteByUpkUserKey(userName);
        userTokensRepository.deleteByName(userName);
        userAccountsRepository.deleteByName(userName);
        log.info("User deleted successfully: {}", userName);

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
    private void syncDeleteUserToCenter(String nodeId, String userName) {
        // Validate configuration before attempting sync
        if (StringUtils.isBlank(gateway)) {
            log.warn("Gateway configuration is empty, skipping delete user sync to center for user: {}", userName);
            return;
        }
        
        if (StringUtils.isBlank(centerPlatformService)) {
            log.warn("Center platform service configuration is empty, skipping delete user sync to center for user: {}", userName);
            return;
        }
        
        try {
            NodeUserDeleteRequest nodeUserDeleteRequest = new NodeUserDeleteRequest();
            nodeUserDeleteRequest.setNodeId(nodeId);
            nodeUserDeleteRequest.setName(userName);
            
            String centerUserDeleteUrl = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/deleteUser";
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Syncing delete user to center: {}, URL: {}, Headers: {}", userName, centerUserDeleteUrl, headers);
            SecretPadResponse response = RestTemplateUtil.sendPostJson(centerUserDeleteUrl, nodeUserDeleteRequest, headers, SecretPadResponse.class);
            validateSyncResponse(response, "sync delete user to center");
        } catch (Exception e) {
            handleSyncException("sync delete user to center", e);
        }
    }

    /**
     * sync user to center node
     */
    private void syncUserToCenter(String nodeId, String name, String passwordHash, 
                                    String description, String fullName, Boolean status) {
        // Validate configuration before attempting sync
        if (!validateCenterNodeConfiguration(name)) {
            return;
        }
        
        String centerUserNodeUrl = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/createUser";
        
        try {
            NodeUserCreateRequest nodeUserRequest = new NodeUserCreateRequest();
            nodeUserRequest.setNodeId(nodeId);
            nodeUserRequest.setName(name);
            nodeUserRequest.setPasswordHash(passwordHash);
            nodeUserRequest.setDescription(description);
            nodeUserRequest.setFullName(fullName);
            nodeUserRequest.setStatus(status);
            
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Syncing user to center: {}, URL: {}, Headers: {}", name, centerUserNodeUrl, headers);
            SecretPadResponse response = RestTemplateUtil.sendPostJson(centerUserNodeUrl, nodeUserRequest, headers, SecretPadResponse.class);
            
            validateSyncResponse(response, "sync user to center");
        } catch (Exception e) {
            handleSyncException("sync user to center", e);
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
     * update soft deleted user info with new user info
     *
     * @param deletedUser soft deleted user
     * @param request new user create request
     */
    private void updateSoftDeletedUser(AccountsDO deletedUser, UserCreateRequest request) {
        log.info("Updating soft deleted user: {} with new user info", deletedUser.getName());
        
        if (envService.isEdge() && RoleCodeConstants.MODELING_ENGINEER.equals(request.getRoleCode())) {
            log.info("Edge node updating modeling engineer, will sync to center: {}", request.getName());
            syncModelingEngineerToCenter(request);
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
        userTokensRepository.deleteByName(request.getName());
        log.info("Soft deleted user updated successfully: {}", request.getName());

        updateUserPermissionForRestoredUser(request.getName(), request.getRoleCode());
    }
    
    /**
     * update user permission relation for restored user
     *
     * @param userName user name
     * @param roleCode role code
     */
    private void updateUserPermissionForRestoredUser(String userName, String roleCode) {
        sysUserPermissionRelRepository.deleteByUpkUserKey(userName);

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
                userTokensRepository.deleteByName(request.getName());
                
                if (envService.isEdge() && RoleCodeConstants.MODELING_ENGINEER.equals(userDO.getRoleCode())) {
                    log.info("Edge node resetting modeling engineer password, will sync to center: {}", request.getName());
                    syncModelingEngineerPasswordResetToCenter(request.getName(), request.getOldPasswordHash(), request.getNewPasswordHash());
                }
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
    public SecretPadPageResponse<UserListVO> getCenterAccountList(PageCenterAccountRequest request) {
        log.info("Getting center account list with pagination, request: {}", request);
        
        Pageable pageable = request.of();
        List<AccountsDO> accounts = userAccountsCustomRepository.pageQueryCenterAccounts(
                request.getName(), request.getFullName(), request.getStatus(), null, pageable);
        long total = userAccountsCustomRepository.countCenterAccounts(
                request.getName(), request.getFullName(), request.getStatus(), null);
        
        List<UserListVO> userList = accounts.stream()
                .map(account -> {
                    // Get node name by ownerId
                    String nodeName = getNodeNameByOwnerId(account.getOwnerId());
                    return UserListVO.fromUserAccountsDO(account, nodeName);
                })
                .collect(Collectors.toList());
        
        log.info("Retrieved {} center accounts out of {} total", userList.size(), total);
        return SecretPadPageResponse.toPage(userList, total);
    }

    @Override
    public SecretPadPageResponse<UserListVO> getInstitutionDeveloperList(PageInstitutionDeveloperRequest request) {
        log.info("Getting institution developer list with pagination, request: {}", request);
        
        Pageable pageable = request.of();
        List<AccountsDO> developers = userAccountsCustomRepository.pageQueryInstitutionDevelopers(
                request.getName(), request.getFullName(), request.getStatus(), null, pageable);
        long total = userAccountsCustomRepository.countInstitutionDevelopers(
                request.getName(), request.getFullName(), request.getStatus(), null);
        
        List<UserListVO> userList = developers.stream()
                .map(developer -> {
                    // Get node name by ownerId
                    String nodeName = getNodeNameByOwnerId(developer.getOwnerId());
                    return UserListVO.fromUserAccountsDO(developer, nodeName);
                })
                .collect(Collectors.toList());
        
        log.info("Retrieved {} institution developers out of {} total", userList.size(), total);
        return SecretPadPageResponse.toPage(userList, total);
    }

    /**
     * Get node name by owner ID
     * 
     * @param ownerId owner ID to query node
     * @return node name or empty string if not found
     */
    private String getNodeNameByOwnerId(String ownerId) {
        if (StringUtils.isBlank(ownerId)) {
            return "";
        }
        
        NodeDO nodeDO = nodeRepository.findByNodeId(ownerId);
        return nodeDO != null ? nodeDO.getName() : "";
    }

    @Override
    public SecretPadPageResponse<UserListVO> getNodeUserList(PageNodeUserRequest request) {
        log.info("Getting node user list with pagination, page: {}, size: {}", request.getPage(), request.getSize());
        
        String currentNodeId = envService.getPlatformNodeId();
        
        // Get paginated users
        List<AccountsDO> users = userAccountsCustomRepository.pageQueryNodeUsers(
                currentNodeId, 
                request.getName(), 
                request.getFullName(), 
                request.getStatus(), 
                request.getRoleCode(), 
                request.of()
        );
        List<UserListVO> userVOList = convertToUserListVO(users);
        
        // Get total count
        Long totalCount = userAccountsCustomRepository.countNodeUsers(
                currentNodeId, 
                request.getName(), 
                request.getFullName(), 
                request.getStatus(), 
                request.getRoleCode()
        );
        
        log.info("Found {} users for node: {}", totalCount, currentNodeId);
        
        return SecretPadPageResponse.toPage(userVOList, totalCount);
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
                    .fullName(account.getFullName())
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
        AccountsDO user = queryUserByName(userName);
        Set<String> roles = new HashSet<>();
        if (user != null && user.getRoleCode() != null) {
            roles.add(user.getRoleCode());
        }
        return roles;
    }

    @Override
    public void validateRolePermission(String roleCode) {
        validateRoleCodeExists(roleCode);
        
        UserContextDTO currentUser = UserContext.getUser();
        String userName = currentUser.getName();
        Set<String> currentUserRoles = getUserRoles(userName);
        
        log.info("Current user roles: {}, attempting to create user with role: {}", currentUserRoles, roleCode);
        if (currentUserRoles.contains(RoleCodeConstants.ADMIN)) {
            log.info("Super admin creating user with role: {}", roleCode);
            return;
        }
        
        boolean hasInstitutionAdminPermission = currentUser.containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_INSTITUTION) ||
                                               currentUserRoles.contains(RoleCodeConstants.INSTITUTION_ADMIN);
        
        if (hasInstitutionAdminPermission) {
            if (RoleCodeConstants.ADMIN.equals(roleCode) || RoleCodeConstants.INSTITUTION_ADMIN.equals(roleCode)) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, 
                    "系统管理员/机构管理员不能创建超级管理员或同等级管理员用户");
            }
            log.info("Institution/System admin creating user with role: {}", roleCode);
            return;
        }
        
        if (!RoleCodeConstants.MODELING_ENGINEER.equals(roleCode)) {
            throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, 
                "当前用户只能创建建模工程师用户");
        }
        log.info("Regular user creating modeling engineer with role: {}", roleCode);
    }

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

    private void validateDeletePermission(AccountsDO targetUser) {
        UserContextDTO currentUser = UserContext.getUser();
        String currentUserName = currentUser.getName();
        Set<String> currentUserRoles = getUserRoles(currentUserName);

        if (currentUserRoles.contains(RoleCodeConstants.ADMIN)) {
            if (currentUserName.equals(targetUser.getName())) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "不能删除自己的账户");
            }
            return;
        }

        boolean hasInstitutionAdminPermission = currentUser.containInterfaceResource(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_INSTITUTION) ||
                                               currentUserRoles.contains(RoleCodeConstants.INSTITUTION_ADMIN);
        if (hasInstitutionAdminPermission) {
            if (RoleCodeConstants.ADMIN.equals(targetUser.getRoleCode()) || 
                RoleCodeConstants.INSTITUTION_ADMIN.equals(targetUser.getRoleCode())) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, 
                    "系统管理员/机构管理员不能删除超级管理员或同等级管理员用户");
            }
            
            if (currentUserName.equals(targetUser.getName())) {
                throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "不能删除自己的账户");
            }
            
            log.info("Institution/System admin deleting user: {}", targetUser.getName());
            return;
        }
        
        throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "当前用户没有删除用户的权限");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(UserUpdateRequest userUpdateRequest) {
        String userName = userUpdateRequest.getName();
        log.info("Updating user: {}", userName);

        AccountsDO user = getUserByName(userName);
        if (user == null) {
            throw SecretpadException.of(AuthErrorCode.USER_NOT_FOUND);
        }
        
        if ("ADMIN".equals(user.getRoleCode())) {
            String errorStr = String.format("Cannot update ADMIN user: %s", userName);
            log.warn(errorStr);
            throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, errorStr);
        }
        
        String originalRoleCode = user.getRoleCode();
        Boolean originalStatus = user.getStatus();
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
            validateRolePermission(userUpdateRequest.getRoleCode());
            user.setRoleCode(userUpdateRequest.getRoleCode());
            userUpdated = true;
            
            updateUserPermissionRel(userName, userUpdateRequest.getRoleCode());
        }
        
        if (userUpdated) {
            user.setGmtModified(LocalDateTime.now());
            userAccountsRepository.save(user);
            userTokensRepository.deleteByName(userName);
            log.info("User updated successfully: {}", userName);
            if (envService.isEdge()) {
                handleModelingEngineerSync(userName, originalRoleCode, userUpdateRequest.getRoleCode(), 
                                         originalStatus, userUpdateRequest.getStatus(), user);
            }
            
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
     * Handle MODELING_ENGINEER user synchronization logic for edge nodes
     *
     * @param userName user name
     * @param originalRoleCode original role code
     * @param newRoleCode new role code
     * @param originalStatus original status
     * @param newStatus new status
     * @param user user object
     */
    private void handleModelingEngineerSync(String userName, String originalRoleCode, String newRoleCode, 
                                           Boolean originalStatus, Boolean newStatus, AccountsDO user) {
        try {
            // Requirement 1: When user role changes to MODELING_ENGINEER, create user in center node
            if (!RoleCodeConstants.MODELING_ENGINEER.equals(originalRoleCode) && 
                (RoleCodeConstants.MODELING_ENGINEER.equals(newRoleCode) && newRoleCode != null)) {
                log.info("User role changed to MODELING_ENGINEER, creating user in center: {}", userName);
                syncCreateModelingEngineerToCenter(user);
            } else if (RoleCodeConstants.MODELING_ENGINEER.equals(originalRoleCode) &&  
                    !RoleCodeConstants.MODELING_ENGINEER.equals(newRoleCode) && newRoleCode != null) {
                // Requirement 2: When MODELING_ENGINEER user role changes to other role, soft delete user in center
                log.info("MODELING_ENGINEER user role changed to other role, soft deleting in center: {}", userName);
                syncSoftDeleteModelingEngineerToCenter(userName);
            } else {
                log.info("MODELING_ENGINEER user information changed, syncing complete info to center: {}", userName);
                syncModelingEngineerToCenter(user);
            }
        } catch (Exception e) {
            log.error("Failed to sync MODELING_ENGINEER user changes to center for user: {}", userName, e);
            // Do not throw exception to avoid affecting local user update
        }
    }

    /**
     * Synchronize complete MODELING_ENGINEER user information to center node
     *
     * @param user user object containing all information to sync
     */
    private void syncModelingEngineerToCenter(AccountsDO user) {
        if (!envService.isEdge()) {
            return;
        }
        
        // Validate configuration before attempting sync
        if (!validateCenterNodeConfiguration(user.getName())) {
            return;
        }
        
        String url = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/update";
        
        try {
            // Build complete user update request
            NodeUserUpdateRequest request = new NodeUserUpdateRequest();
            request.setNodeId(envService.getPlatformNodeId());
            request.setName(user.getName());
            request.setPasswordHash(user.getPasswordHash());
            request.setDescription(user.getDescription());
            request.setRoleCode(user.getRoleCode());
            request.setStatus(user.getStatus());
            
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Syncing complete user information to center: {}, URL: {}, Headers: {}", user.getName(), url, headers);
            SecretPadResponse response = RestTemplateUtil.sendPostJson(url, request, headers, SecretPadResponse.class);
            
            validateSyncResponse(response, "sync user info to center");
        } catch (Exception e) {
            handleSyncException("sync user info to center", e);
        }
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

        Optional<AccountsDO> userOpt = userAccountsRepository.findByName(userName);
        if (userOpt.isPresent()) {
            syncDeleteUserToCenter(userOpt.get().getOwnerId(), userName);
        } else {
            log.error("User not found when trying to sync delete to center: {}", userName);
        }
    }
    

    /**
     * Create MODELING_ENGINEER user to center node when role changes from non-MODELING_ENGINEER to MODELING_ENGINEER
     *
     * @param user user object containing all information to create
     */
    private void syncCreateModelingEngineerToCenter(AccountsDO user) {
        if (!envService.isEdge()) {
            return;
        }
        
        // Validate configuration before attempting sync
        if (!validateCenterNodeConfiguration(user.getName())) {
            return;
        }
        
        String url = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/createUser";
        
        try {
            // Build user creation request
            NodeUserCreateRequest request = new NodeUserCreateRequest();
            request.setNodeId(user.getOwnerId());
            request.setName(user.getName());
            request.setPasswordHash(user.getPasswordHash());
            request.setDescription(user.getDescription());
            request.setFullName(user.getName()); // Use name as fullName if not available
            request.setStatus(user.getStatus());
            
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Creating MODELING_ENGINEER user to center: {}, URL: {}, Headers: {}", user.getName(), url, headers);
            SecretPadResponse response = RestTemplateUtil.sendPostJson(url, request, headers, SecretPadResponse.class);
            
            validateSyncResponse(response, "create user to center");
        } catch (Exception e) {
            handleSyncException("create user to center", e);
        }
    }
    
    /**
     * Update user permission relation
     *
     * @param userName user name
     * @param newRoleCode new role code
     */
    private void updateUserPermissionRel(String userName, String newRoleCode) {
        sysUserPermissionRelRepository.deleteByUpkUserKey(userName);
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
    
    /**
     * sync modeling engineer password reset to center node
     */
    private void syncModelingEngineerPasswordResetToCenter(String userName, String passwordHash, String newPasswordHash) {
        // Validate configuration before attempting sync
        if (!validateCenterNodeConfiguration(userName)) {
            return;
        }
        
        String centerUserNodeUrl = HTTP_PREFIX + gateway + "/api/v1alpha1/user/node/resetPassword";
        
        try {
            ResetNodeUserPwdRequest nodeUserResetPasswordRequest = new ResetNodeUserPwdRequest();
            nodeUserResetPasswordRequest.setNodeId(envService.getPlatformNodeId());
            nodeUserResetPasswordRequest.setName(userName);
            nodeUserResetPasswordRequest.setPasswordHash(passwordHash);
            nodeUserResetPasswordRequest.setNewPasswordHash(newPasswordHash);
            
            ImmutableMap<String, String> headers = ImmutableMap.of("Host", centerPlatformService);
            
            log.info("Syncing password reset to center: {}, URL: {}, Headers: {}", 
                    userName, centerUserNodeUrl, headers);
            SecretPadResponse response = RestTemplateUtil.sendPostJson(centerUserNodeUrl, nodeUserResetPasswordRequest, headers, SecretPadResponse.class);
            
            validateSyncResponse(response, "sync password reset to center");
            log.info("Successfully synced password reset to center: {}", userName);
        } catch (Exception e) {
            handleSyncException("sync password reset to center", e);
        }
    }

}
