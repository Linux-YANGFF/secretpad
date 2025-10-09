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

package org.secretflow.secretpad.service;

import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.service.model.auth.UserCreateRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdatePwdRequest;
import org.secretflow.secretpad.service.model.auth.UserUpdateRequest;
import org.secretflow.secretpad.service.model.user.UserListVO;
import org.secretflow.secretpad.service.model.user.PageNodeUserRequest;
import org.secretflow.secretpad.service.model.user.PageCenterAccountRequest;
import org.secretflow.secretpad.service.model.user.PageInstitutionDeveloperRequest;
import org.secretflow.secretpad.service.model.common.SecretPadPageResponse;

import java.util.List;
import java.util.Set;

/**
 * @author beiwei
 * @date 2023/9/13
 */
public interface UserService {


    /**
     * Create user
     *
     * @param userCreateRequest
     */

    void create(UserCreateRequest userCreateRequest);

    /**
     * Delete user by userName
     *
     * @param userName
     */
    void delete(String userName);


    /**
     * Update user pwd by userName
     *
     * @param userUpdatePwdRequest
     */
    void updatePwd(UserUpdatePwdRequest userUpdatePwdRequest);


    /**
     * Get user by userName
     *
     * @param userName
     * @return {@link AccountsDO }
     */

    AccountsDO getUserByName(String userName);

    /**
     * Get user by userName
     *
     * @param userName
     * @return {@link AccountsDO }
     */
    AccountsDO queryUserByName(String userName);


    /**
     * user lock
     *
     * @param accountsDO
     */

    void userLock(AccountsDO accountsDO);

    /**
     * user unlock
     *
     * @param accountsDO
     */

    void userUnlock(AccountsDO accountsDO);

    /**
     * Get locked user
     *
     * @return {@link AccountsDO }
     */

    AccountsDO findLockedUser();

    /**
     * Get center account list with pagination and filtering (owner_type = CENTER)
     *
     * @param request pagination and filtering request
     * @return paginated response of center accounts
     */
    SecretPadPageResponse<UserListVO> getCenterAccountList(PageCenterAccountRequest request);

    /**
     * Get institution developer list with pagination and filtering (owner_type = EDGE and role_code = MODELING_ENGINEER)
     *
     * @param request pagination and filtering request
     * @return paginated response of institution developers
     */
    SecretPadPageResponse<UserListVO> getInstitutionDeveloperList(PageInstitutionDeveloperRequest request);

    /**
     * Get node user list with pagination and filtering
     *
     * @param request pagination and filtering request
     * @return paginated list of node users
     */
    SecretPadPageResponse<UserListVO> getNodeUserList(PageNodeUserRequest request);

    /**
     * Get user roles by username
     *
     * @param userName username
     * @return Set of role codes
     */
    Set<String> getUserRoles(String userName);

    /**
     * Validate role permission for user creation
     *
     * @param roleCode role code to be created
     */
    void validateRolePermission(String roleCode);

    /**
     * Update user information
     *
     * @param userUpdateRequest user update request
     */
    void update(UserUpdateRequest userUpdateRequest);
}
