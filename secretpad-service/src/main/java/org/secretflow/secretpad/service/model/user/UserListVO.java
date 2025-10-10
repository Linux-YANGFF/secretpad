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

package org.secretflow.secretpad.service.model.user;

import org.secretflow.secretpad.persistence.entity.AccountsDO;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * User list view object
 *
 * @author yangfangfan
 * @date 2025/08/05
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "用户列表信息")
public class UserListVO {

    /**
     * 用户名
     */
    @Schema(description = "用户名")
    private String userName;

    /**
     * 绑定的角色列表
     */
    @Schema(description = "绑定的角色列表")
    private List<String> roles;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    /**
     * 用户描述
     */
    @Schema(description = "用户描述")
    private String description;

    /**
     * 用户全名
     */
    @Schema(description = "用户全名")
    private String fullName;

    /**
     * 用户状态：true为可用，false为禁用
     */
    @Schema(description = "用户状态：true为可用，false为禁用")
    private Boolean status;

    /**
     * 所有者类型
     */
    @Schema(description = "所有者类型")
    private String ownerType;

    /**
     * 角色代码（用于机构开发者筛选）
     */
    @Schema(description = "角色代码")
    private String roleCode;

    /**
     * 节点名称（机构名称）
     */
    @Schema(description = "节点名称（机构名称）")
    private String nodeName;

    /**
     * Convert from AccountsDO to UserListVO
     *
     * @param accountsDO account data object
     * @return user list view object
     */
    public static UserListVO fromUserAccountsDO(AccountsDO accountsDO) {
        return UserListVO.builder()
                .userName(accountsDO.getName())
                .fullName(accountsDO.getFullName())
                .description(accountsDO.getDescription())
                .status(accountsDO.getStatus())
                .ownerType(accountsDO.getOwnerType().name())
                .roleCode(accountsDO.getRoleCode())
                .createTime(accountsDO.getGmtCreate())
                .build();
    }

    /**
     * Convert from AccountsDO to UserListVO with node name
     *
     * @param accountsDO account data object
     * @param nodeName node name (institution name)
     * @return user list view object
     */
    public static UserListVO fromUserAccountsDO(AccountsDO accountsDO, String nodeName) {
        return UserListVO.builder()
                .userName(accountsDO.getName())
                .fullName(accountsDO.getFullName())
                .description(accountsDO.getDescription())
                .status(accountsDO.getStatus())
                .ownerType(accountsDO.getOwnerType().name())
                .roleCode(accountsDO.getRoleCode())
                .nodeName(nodeName)
                .createTime(accountsDO.getGmtCreate())
                .build();
    }
}