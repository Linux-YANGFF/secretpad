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

import org.secretflow.secretpad.common.constant.CacheConstants;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.constant.role.RoleCodeConstants;
import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.errorcode.AuthErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.UUIDUtils;
import org.secretflow.secretpad.common.util.UserContext;

import java.util.HashSet;
import java.util.Set;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.persistence.repository.SysRoleRepository;
import org.secretflow.secretpad.service.AuthService;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.MenuPermissionService;
import org.secretflow.secretpad.service.SysResourcesBizService;
import org.secretflow.secretpad.service.UserService;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.log.AdminLogParams;
import org.secretflow.secretpad.common.constant.role.RoleCodeConstants;

import jakarta.annotation.Resource;
import org.apache.commons.lang3.ObjectUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.apache.commons.lang3.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * User auth service implementation class
 *
 * @author : xiaonan.fhn
 * @date 2023/5/25
 */
@Service
@Slf4j
public class AuthServiceImpl implements AuthService {

    @Autowired
    private UserService userService;

    @Autowired
    private UserAccountsRepository userAccountsRepository;

    @Autowired
    private UserTokensRepository userTokensRepository;

    @Autowired
    private ProjectNodeRepository projectNodeRepository;

    @Autowired
    private EnvService envService;

    @Autowired
    private SysResourcesBizService resourcesBizService;

    @Autowired
    private MenuPermissionService menuPermissionService;

    @Autowired
    private SysRoleRepository sysRoleRepository;

    @Autowired
    private ExternalLogService externalLogService;

    @Value("${secretpad.deploy-mode}")
    private String deployMode;


    @Value("${secretpad.account-error-max-attempts:5}")
    private Integer maxAttempts;

    @Value("${secretpad.account-error-lock-time-minutes:30}")
    private Integer lockTimeMinutes;

    @Resource
    private CacheManager cacheManager;
    @Resource
    private InstRepository instRepository;
    @Resource
    private NodeRepository nodeRepository;

    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = SecretpadException.class)
    public UserContextDTO login(String name, String passwordHash) {
        //check password and lock
        AccountsDO user = accountLockedCheck(name, passwordHash);

        // Validate login scope based on user role and deployment mode
        validateLoginScope(user);
        
        log.info("User {} login validation passed, role: {}, platform: {}", 
            user.getName(), user.getRoleCode(), envService.getPlatformType());

        String token = UUIDUtils.newUUID();
        UserContextDTO userContextDTO = new UserContextDTO();
        userContextDTO.setName(user.getName());
        userContextDTO.setOwnerId(user.getOwnerId());
        userContextDTO.setOwnerType(user.getOwnerType());
        userContextDTO.setToken(token);
        userContextDTO.setPlatformType(envService.getPlatformType());
        userContextDTO.setPlatformNodeId(envService.getPlatformNodeId());

        // Fill project id and resource codes for all user types
        // Set project IDs for EDGE users
        if (UserOwnerTypeEnum.EDGE.equals(user.getOwnerType())) {
            List<ProjectNodeDO> byNodeId = projectNodeRepository.findByNodeId(user.getOwnerId());
            Set<String> projectIds = byNodeId.stream().map(t -> t.getUpk().getProjectId()).collect(Collectors.toSet());
            userContextDTO.setProjectIds(projectIds);
        }
        
        // Set role code directly from user account
        userContextDTO.setRoleCode(user.getRoleCode());
        
        // Get API resources based on user role for proper permission structure
        Object apiResources = getApiResourcesByRole(user.getRoleCode(), user.getName());
        log.debug("User {} API resources: {}", user.getName(), apiResources);
        userContextDTO.setApiResources(apiResources);

        userContextDTO.setDeployMode(deployMode);
        InstDO instDO = instRepository.findByInstId(user.getOwnerId());
        if (Objects.nonNull(instDO)) {
            userContextDTO.setOwnerName(instDO.getName());
        } else {
            NodeDO nodeDO = nodeRepository.findByNodeId(user.getOwnerId());
            if (Objects.nonNull(nodeDO)) {
                userContextDTO.setOwnerName(nodeDO.getName());
            }
        }
        TokensDO tokensDO = TokensDO.builder().name(user.getName()).token(token).gmtToken(LocalDateTime.now()).sessionData(userContextDTO.toJsonStr()).build();
        userTokensRepository.saveAndFlush(tokensDO);
        UserContext.setBaseUser(userContextDTO);
        externalLogService.adminLog(
                "用户登录",
                "user.login", 
                AdminLogParams.success(AdminLogParams.OperationType.LOGIN, AdminLogParams.Module.USER)
                    .addRequestParam("name", name)
                    .addRequestParam("token", token)
            );
        return userContextDTO;
    }

    /**
     * Get API resources based on user role for efficient permission checking
     * For admin users, directly set ALL_INTERFACE_RESOURCE instead of querying all permissions
     * 
     * @param roleCode user role code
     * @param username username for fallback permission query
     * @return API resources object
     */
    private Object getApiResourcesByRole(String roleCode, String username) {
        // 首先验证角色代码是否存在于数据库中
        if (!validateRoleCodeExists(roleCode)) {
            log.warn("Invalid role code detected during permission assignment: {}, user: {}", roleCode, username);
            // 对于不存在的角色代码，返回空权限集合，避免权限泄露
            return new HashSet<String>();
        }
        
        // For super admin, directly set ALL_INTERFACE_RESOURCE permission
        if (RoleCodeConstants.ADMIN.equals(roleCode)) {
            Set<String> adminResources = new HashSet<>();
            adminResources.add(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE);
            log.info("Assigning ALL_INTERFACE_RESOURCE permission to super admin: {}", username);
            return adminResources;
        }
        
        // For institution admin, set ALL_INTERFACE_RESOURCE_INSTITUTION permission
        // This applies to all node types (center/edge/P2P) - called system admin on center/P2P, institution admin on edge
        if (RoleCodeConstants.INSTITUTION_ADMIN.equals(roleCode)) {
            Set<String> institutionAdminResources = new HashSet<>();
            institutionAdminResources.add(ApiResourceCodeConstants.ALL_INTERFACE_RESOURCE_INSTITUTION);
            
            String nodeType = envService.isCenter() ? "center" : 
                             envService.isAutonomy() ? "P2P" : "edge";
            String adminType = envService.isCenter() || envService.isAutonomy() ? "系统管理员" : "机构管理员";
            
            log.info("Assigning ALL_INTERFACE_RESOURCE_INSTITUTION permission to {} on {} node: {}", 
                adminType, nodeType, username);
            
            return institutionAdminResources;
        }
        
        // For other users, use the original hierarchical permission query
        return menuPermissionService.getHierarchicalPermissions(username);
    }

    /**
     * 验证角色代码是否存在于数据库中
     * @param roleCode 角色代码
     * @return true if role exists, false otherwise
     */
    private boolean validateRoleCodeExists(String roleCode) {
        if (StringUtils.isBlank(roleCode)) {
            return false;
        }
        
        try {
            return sysRoleRepository.existsById(roleCode);
        } catch (Exception e) {
            log.error("Error validating role code: {}", roleCode, e);
            return false;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void logout(String name, String token) {
        userTokensRepository.deleteByNameAndToken(name, token);
        externalLogService.adminLog(
                "用户登出",
                "user.logout", 
                AdminLogParams.success(AdminLogParams.OperationType.LOGOUT, AdminLogParams.Module.USER)
                    .addRequestParam("name", name)
                    .addRequestParam("token", token)
            );
    }

    /**
     * account lock check
     *
     * @param userName
     */
    private AccountsDO accountLockedCheck(String userName, String passwordHash) {

        LocalDateTime currentTime = LocalDateTime.now();
        //current user is need lock
        AccountsDO user = userService.queryUserByName(userName);
        if (ObjectUtils.isEmpty(user)) {
            Cache cache = cacheManager.getCache(CacheConstants.USER_LOCK_CACHE);
            HashMap<String, Integer> lockInfo = cache.get(userName, HashMap.class);
            int failedAttempts = 0;
            if (lockInfo != null) {
                failedAttempts = lockInfo.get("failedAttempts");
                if (failedAttempts >= maxAttempts) {
                    throw SecretpadException.of(AuthErrorCode.USER_IS_LOCKED, String.valueOf(lockTimeMinutes));
                }
            } else {
                lockInfo = new HashMap<>();
            }
            lockInfo.put("failedAttempts", ++failedAttempts);
            cache.put(userName, lockInfo);
            throw SecretpadException.of(AuthErrorCode.USER_PASSWORD_ERROR, String.valueOf(maxAttempts - --failedAttempts));
        }
        //check user status - if disabled (status=false), throw exception
        if (Boolean.FALSE.equals(user.getStatus())) {
            throw SecretpadException.of(AuthErrorCode.USER_IS_DISABLED);
        }
        
        //checkPassword success
        if (user.getPasswordHash().equals(passwordHash)) {
            //lock invalid
            user.setLockedInvalidTime(null);
            user.setFailedAttempts(null);
            userAccountsRepository.save(user);
            return user;
        }

        user.setFailedAttempts(Objects.isNull(user.getFailedAttempts()) ? 1 : user.getFailedAttempts() + 1);
        if (user.getFailedAttempts() >= maxAttempts) {
            user.setLockedInvalidTime(currentTime.plusMinutes(lockTimeMinutes));
            userService.userLock(user);
            throw SecretpadException.of(AuthErrorCode.USER_IS_LOCKED, String.valueOf(lockTimeMinutes));
        }
        userService.userLock(user);
        throw SecretpadException.of(AuthErrorCode.USER_PASSWORD_ERROR, String.valueOf(maxAttempts - user.getFailedAttempts()));
    }
    
    /**
     * Validate user login scope based on role and deployment mode
     */
    private void validateLoginScope(AccountsDO user) {
        String roleCode = user.getRoleCode();
        boolean isCenter = envService.isCenter();
        
        // Modeling engineer can now login on all node types
        if (RoleCodeConstants.MODELING_ENGINEER.equals(roleCode)) {
            log.info("Modeling engineer {} login allowed on platform: {}", 
                user.getName(), envService.getPlatformType());
        }
        
        // Admin can login anywhere but has additional restrictions
        if (RoleCodeConstants.ADMIN.equals(roleCode)) {
                // Admin login is allowed on all platforms
            log.info("Super admin {} login allowed on platform: {}", 
                user.getName(), envService.getPlatformType());
        }
        
        // Institution admin can login anywhere
        if (RoleCodeConstants.INSTITUTION_ADMIN.equals(roleCode)) {
            log.info("Institution admin {} login allowed on platform: {}", 
                user.getName(), envService.getPlatformType());
        }
        
        log.info("Login scope validation passed for user: {}, role: {}, platform: {}", 
            user.getName(), roleCode, envService.getPlatformType());
    }
}
