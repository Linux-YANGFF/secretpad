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

import org.secretflow.secretpad.common.constant.role.RoleCodeConstants;
import org.secretflow.secretpad.common.enums.PermissionTargetTypeEnum;
import org.secretflow.secretpad.common.enums.PermissionUserTypeEnum;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.errorcode.AuthErrorCode;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.SysUserPermissionRelDO;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.SysUserPermissionRelRepository;
import org.secretflow.secretpad.persistence.repository.UserAccountsRepository;
import org.secretflow.secretpad.service.NodeUserService;
import org.secretflow.secretpad.service.model.auth.NodeUserCreateRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserDeleteRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserListByNodeIdRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserUpdateRequest;
import org.secretflow.secretpad.service.model.auth.NodeUserUpdateStatusRequest;
import org.secretflow.secretpad.service.model.auth.ResetNodeUserPwdRequest;
import org.secretflow.secretpad.service.model.auth.UserVO;
import org.secretflow.secretpad.persistence.repository.UserTokensRepository;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author beiwei
 * @date 2023/9/14
 */
@Service
@Slf4j
public class NodeUserServiceImpl implements NodeUserService {
    @Autowired
    private UserAccountsRepository userAccountsRepository;

    @Autowired
    private SysUserPermissionRelRepository permissionRelRepository;

    @Autowired
    private NodeRepository nodeRepository;

    @Autowired
    private UserTokensRepository userTokensRepository;

    @Override
    @Transactional
    public void create(NodeUserCreateRequest request) {
        NodeDO byNodeId = nodeRepository.findByNodeId(request.getNodeId());
        if (byNodeId == null) {
            String warnStr = String.format("Cancel create user. Invalid nodeId(%s).", request.getNodeId());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }

        // 首先检查是否存在活跃用户
        Optional<AccountsDO> activeUserOptional = userAccountsRepository.findByName(request.getName());
        if (activeUserOptional.isPresent()) {
            String warnStr = String.format("Cancel create node(%s) account. The name(%s) already exists in db.",
                    request.getNodeId(), request.getName());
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
                updateSoftDeletedNodeUser(deletedUser, request);
                return;
            }
        }

        AccountsDO accountRequest = AccountsDO.createEdgeNodeUser(
            request.getName(),
            request.getPasswordHash(),
            request.getNodeId(),
            RoleCodeConstants.MODELING_ENGINEER,
            request.getDescription(),
            request.getFullName(),
            request.getStatus()
        );
        userAccountsRepository.saveAndFlush(accountRequest);

        SysUserPermissionRelDO sysUserPermission = new SysUserPermissionRelDO();
        sysUserPermission.setUserType(PermissionUserTypeEnum.EDGE_USER);
        sysUserPermission.setTargetType(PermissionTargetTypeEnum.ROLE);
        SysUserPermissionRelDO.UPK upk = new SysUserPermissionRelDO.UPK();
        upk.setUserKey(request.getName());
        upk.setTargetCode(RoleCodeConstants.MODELING_ENGINEER);
        sysUserPermission.setUpk(upk);
        permissionRelRepository.save(sysUserPermission);
        
        log.info("Successfully created modeling engineer user in center: {}", request.getName());
    }
    
    /**
     * 更新软删除用户的信息为新用户信息
     *
     * @param deletedUser 软删除的用户
     * @param request 新用户创建请求
     */
    private void updateSoftDeletedNodeUser(AccountsDO deletedUser, NodeUserCreateRequest request) {
        log.info("Updating soft deleted node user: {} with new user info", deletedUser.getName());
        
        // 使用工厂方法更新边缘节点用户信息
        deletedUser.updateEdgeNodeUserInfo(
            request.getPasswordHash(),
            request.getNodeId(),
            RoleCodeConstants.MODELING_ENGINEER,
            request.getDescription(),
            request.getFullName(),
            request.getStatus()
        );
        
        userAccountsRepository.saveAndFlush(deletedUser);
        log.info("Soft deleted node user updated successfully: {}", request.getName());
        
        // 更新用户权限关系
        updateNodeUserPermissionForRestoredUser(request.getName());
    }
    
    /**
     * 为恢复的节点用户更新权限关系
     *
     * @param userName 用户名
     */
    private void updateNodeUserPermissionForRestoredUser(String userName) {
        // 删除旧的权限关系
        permissionRelRepository.deleteByUpkUserKey(userName);
        
        // 创建新的权限关系
        SysUserPermissionRelDO sysUserPermission = new SysUserPermissionRelDO();
        sysUserPermission.setUserType(PermissionUserTypeEnum.EDGE_USER);
        sysUserPermission.setTargetType(PermissionTargetTypeEnum.ROLE);
        SysUserPermissionRelDO.UPK upk = new SysUserPermissionRelDO.UPK();
        upk.setUserKey(userName);
        upk.setTargetCode(RoleCodeConstants.MODELING_ENGINEER);
        sysUserPermission.setUpk(upk);
        permissionRelRepository.saveAndFlush(sysUserPermission);
        log.info("Node user permission relation updated for restored user: {}", userName);
    }

    @Override
    @Transactional
    public void delete(NodeUserDeleteRequest request) {
        NodeDO byNodeId = nodeRepository.findByNodeId(request.getNodeId());
        if (byNodeId == null) {
            String warnStr = String.format("Cancel delete user. Invalid nodeId(%s).", request.getNodeId());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }

        Optional<AccountsDO> accountsDOOptional = userAccountsRepository.findByName(request.getName());
        if (!accountsDOOptional.isPresent()) {
            String warnStr = String.format("Cancel delete node(%s) account. The user(%s) does not exist in db.",
                    request.getNodeId(), request.getName());
            log.warn(warnStr);
            throw SecretpadException.of(AuthErrorCode.USER_NOT_FOUND, warnStr);
        }

        AccountsDO account = accountsDOOptional.get();
        // 验证用户是否属于指定节点
        if (!request.getNodeId().equals(account.getOwnerId())) {
            String warnStr = String.format("Cancel delete user. User(%s) does not belong to node(%s).",
                    request.getName(), request.getNodeId());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }

        // 软删除用户账户
        account.setIsDeleted(true);
        userTokensRepository.deleteByName(request.getName());
        userAccountsRepository.save(account);

        log.info("Successfully soft deleted modeling engineer user in center: {}", request.getName());
    }

    @Override
    @Transactional
    public void resetPassword(ResetNodeUserPwdRequest request) {
        Optional<AccountsDO> accountsDOOptional = userAccountsRepository.findByName(request.getName());
        if (accountsDOOptional.isEmpty() || !accountsDOOptional.get().getOwnerId().equals(request.getNodeId())) {
            String warnStr = String.format("Cancel reset password. Do not exists name(%s) for nodeId(%s) in db.", request.getName(), request.getNodeId());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }
        // update password
        AccountsDO accountsDO = accountsDOOptional.get();
        if (!StringUtils.equals(accountsDO.getPasswordHash(), request.getPasswordHash())) {
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "wrong password");
        }
        accountsDO.setPasswordHash(request.getNewPasswordHash());
        userTokensRepository.deleteByName(request.getName());
        userAccountsRepository.saveAndFlush(accountsDO);
    }

    @Override
    public List<UserVO> listByNodeId(NodeUserListByNodeIdRequest request) {
        List<AccountsDO> byOwnerId = userAccountsRepository.findByOwnerId(request.getNodeId());
        return byOwnerId.stream().map(UserVO::fromAccountsDO).collect(Collectors.toList());

    }

    @Override
    @Transactional
    public void updateStatus(NodeUserUpdateStatusRequest request) {
        NodeDO byNodeId = nodeRepository.findByNodeId(request.getNodeId());
        if (byNodeId == null) {
            String warnStr = String.format("Cancel update user status. Invalid nodeId(%s).", request.getNodeId());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }

        Optional<AccountsDO> accountsDOOptional = userAccountsRepository.findByName(request.getName());
        if (!accountsDOOptional.isPresent()) {
            String warnStr = String.format("Cancel update user status. User(%s) not found in node(%s).",
                    request.getName(), request.getNodeId());
            log.warn(warnStr);
            throw SecretpadException.of(AuthErrorCode.USER_NOT_FOUND, warnStr);
        }

        AccountsDO accountsDO = accountsDOOptional.get();
        // 验证用户是否属于该节点
        if (!request.getNodeId().equals(accountsDO.getOwnerId())) {
            String warnStr = String.format("User(%s) does not belong to node(%s).",
                    request.getName(), request.getNodeId());
            log.warn(warnStr);
            throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, warnStr);
        }

        accountsDO.setStatus(request.getStatus());
        userTokensRepository.deleteByName(request.getName());
        userAccountsRepository.saveAndFlush(accountsDO);
        log.info("Updated user status: user={}, nodeId={}, status={}", request.getName(), request.getNodeId(), request.getStatus());
    }

    @Override
    @Transactional
    public void update(NodeUserUpdateRequest request) {
        log.info("Updating complete user information: {}", request.getName());
        
        Optional<AccountsDO> accountsDOOptional = userAccountsRepository.findByName(request.getName());
        if (!accountsDOOptional.isPresent()) {
            String warnStr = String.format("Cancel update user. User(%s) not found.", request.getName());
            log.warn(warnStr);
            throw SecretpadException.of(AuthErrorCode.USER_NOT_FOUND, warnStr);
        }

        AccountsDO accountsDO = accountsDOOptional.get();
        boolean userUpdated = false;
        
        // Update password hash if provided
        if (request.getPasswordHash() != null) {
            accountsDO.setPasswordHash(request.getPasswordHash());
            userUpdated = true;
        }
        
        // Update description if provided
        if (request.getDescription() != null) {
            accountsDO.setDescription(request.getDescription());
            userUpdated = true;
        }
        
        // Update role code if provided
        if (request.getRoleCode() != null) {
            accountsDO.setRoleCode(request.getRoleCode());
            userUpdated = true;
        }
        
        // Update status if provided
        if (request.getStatus() != null) {
            accountsDO.setStatus(request.getStatus());
            userUpdated = true;
        }
        
        if (userUpdated) {
            userAccountsRepository.saveAndFlush(accountsDO);
            userTokensRepository.deleteByName(request.getName());
            log.info("User information updated successfully: {}", request.getName());
        } else {
            log.info("No changes detected for user: {}", request.getName());
        }
    }
}
