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

package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.persistence.converter.SqliteLocalDateTimeConverter;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * User account data object
 *
 * @author : xiaonan.fhn
 * @date 2023/05/25
 */
@Builder
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "user_accounts")
@ToString
@Getter
@Setter
public class AccountsDO extends BaseAggregationRoot<AccountsDO> {
    /**
     * User name
     */
    @Id
    @Column(name = "name", nullable = false, unique = true)
    private String name;

    /**
     * User password
     */
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    /**
     * CENTER or EDGE
     */
    @Column(name = "owner_type", nullable = false)
    @Enumerated(EnumType.STRING)
    private UserOwnerTypeEnum ownerType;

    /**
     * nodeId or 'kuscia-system'
     */
    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    /**
     * login failed attempts
     */
    @Column(name = "failed_attempts")
    private Integer failedAttempts;

    /**
     * locked invalid time
     */
    @Column(name = "locked_invalid_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Convert(converter = SqliteLocalDateTimeConverter.class)
    private LocalDateTime lockedInvalidTime;

    /**
     * reset password failed attempts
     */
    @Column(name = "passwd_reset_failed_attempts")
    private Integer passwdResetFailedAttempts;

    /**
     * reset password lock release time
     */
    @Column(name = "gmt_passwd_reset_release")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Convert(converter = SqliteLocalDateTimeConverter.class)
    private LocalDateTime gmtPasswdResetRelease;

    /**
     * node instId
     */
    @Column(name = "instId")
    private String instId;

    @Column(name = "role_code", nullable = false)
    private String roleCode;

    // loginScope field removed - login validation now based on role and deployment mode

    /**
     * whether sync to center node
     */
    @Column(name = "sync_to_center")
    private Boolean syncToCenter;

    /**
     * source node id for sync
     */
    @Column(name = "source_node_id")
    private String sourceNodeId;

    /**
     * user description
     */
    @Column(name = "description")
    private String description;

    /**
     * user status: true for enabled, false for disabled
     */
    @Column(name = "status")
    private Boolean status;

    /**
     * user full name
     */
    @Column(name = "full_name")
    private String fullName;

    /**
     * Factory method to create a new AccountsDO for regular user creation
     *
     * @param name user name
     * @param passwordHash password hash
     * @param ownerType owner type (CENTER/EDGE)
     * @param ownerId owner id
     * @param roleCode role code
     * @param instId institution id
     * @param description user description
     * @param fullName user full name
     * @param status user status
     * @return new AccountsDO instance
     */
    public static AccountsDO createNewUser(String name, String passwordHash, UserOwnerTypeEnum ownerType,
                                          String ownerId, String roleCode, String instId,
                                          String description, String fullName, Boolean status) {
        AccountsDO account = new AccountsDO();
        account.setName(name);
        account.setPasswordHash(passwordHash);
        account.setOwnerType(ownerType);
        account.setOwnerId(ownerId);
        account.setRoleCode(roleCode);
        account.setInstId(instId != null ? instId : "");
        account.setDescription(description);
        account.setFullName(fullName);
        account.setStatus(status);
        account.setIsDeleted(false);
        return account;
    }

    /**
     * Factory method to create a new AccountsDO for edge node modeling engineer
     *
     * @param name user name
     * @param passwordHash password hash
     * @param nodeId node id
     * @param roleCode role code
     * @param description user description
     * @param fullName user full name
     * @param status user status
     * @return new AccountsDO instance with edge node specific settings
     */
    public static AccountsDO createEdgeNodeUser(String name, String passwordHash, String nodeId,
                                               String roleCode, String description, String fullName, Boolean status) {
        AccountsDO account = new AccountsDO();
        account.setName(name);
        account.setPasswordHash(passwordHash);
        account.setOwnerType(UserOwnerTypeEnum.EDGE);
        account.setOwnerId(nodeId);
        account.setRoleCode(roleCode);
        account.setInstId("");
        account.setSyncToCenter(true);
        account.setSourceNodeId(nodeId);
        account.setDescription(description);
        account.setFullName(fullName);
        account.setStatus(status);
        account.setIsDeleted(false);
        return account;
    }

    /**
     * Update existing AccountsDO with new user information (for soft delete restoration)
     *
     * @param passwordHash new password hash
     * @param ownerType new owner type
     * @param ownerId new owner id
     * @param roleCode new role code
     * @param instId new institution id
     * @param description new description
     * @param fullName new full name
     * @param status new status
     * @return this instance for method chaining
     */
    public AccountsDO updateUserInfo(String passwordHash, UserOwnerTypeEnum ownerType, String ownerId,
                                    String roleCode, String instId, String description, String fullName, Boolean status) {
        this.setPasswordHash(passwordHash);
        this.setOwnerType(ownerType);
        this.setOwnerId(ownerId);
        this.setRoleCode(roleCode);
        this.setInstId(instId != null ? instId : "");
        this.setDescription(description);
        this.setFullName(fullName);
        this.setStatus(status);
        this.setIsDeleted(false);
        this.setGmtModified(LocalDateTime.now());
        return this;
    }

    /**
     * Update existing AccountsDO with edge node specific settings
     *
     * @param passwordHash new password hash
     * @param nodeId node id
     * @param roleCode new role code
     * @param description new description
     * @param fullName new full name
     * @param status new status
     * @return this instance for method chaining
     */
    public AccountsDO updateEdgeNodeUserInfo(String passwordHash, String nodeId, String roleCode,
                                             String description, String fullName, Boolean status) {
        this.setPasswordHash(passwordHash);
        this.setOwnerType(UserOwnerTypeEnum.EDGE);
        this.setOwnerId(nodeId);
        this.setRoleCode(roleCode);
        this.setInstId("");
        this.setSyncToCenter(true);
        this.setSourceNodeId(nodeId);
        this.setDescription(description);
        this.setFullName(fullName);
        this.setStatus(status);
        this.setIsDeleted(false);
        this.setGmtModified(LocalDateTime.now());
        return this;
    }

}
