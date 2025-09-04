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

package org.secretflow.secretpad.persistence.repository;

import org.secretflow.secretpad.persistence.entity.AccountsDO;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.hibernate.annotations.Where;

import java.util.List;
import java.util.Optional;

/**
 * User accounts repository
 *
 * @author : xiaonan.fhn
 * @date 2023/5/25
 */
@Where(clause = "is_deleted = 0")
public interface UserAccountsRepository extends BaseRepository<AccountsDO, String> {

    /**
     * Query user information by userName
     *
     * @param name userName
     * @return user information
     */
    @Query("from AccountsDO nd where nd.name=:name and nd.isDeleted = false")
    Optional<AccountsDO> findByName(@Param("name") String name);

    /**
     * Query user information by ownerId
     *
     * @param ownerId ownerId
     * @return user information
     */
    @Query("from AccountsDO nd where nd.ownerId=:ownerId and nd.isDeleted = false")
    List<AccountsDO> findByOwnerId(@Param("ownerId") String ownerId);


    /**
     * Find all users that have been locked and limit 1
     *
     * @return {@link Optional }<{@link AccountsDO }>
     */

    @Query("from AccountsDO where lockedInvalidTime  is not null and isDeleted = false order by lockedInvalidTime desc limit 1")
    Optional<AccountsDO> findLockedUser();

    /**
     * Soft delete user by name (set is_delete = 1)
     *
     * @param name userName
     */
    @Modifying
    @Transactional
    @Query("update AccountsDO set isDeleted = true where name = :name")
    void deleteByName(@Param("name") String name);

    /**
     * Find all users that have been locked and limit 1
     *
     * @return {@link Optional }<{@link AccountsDO }>
     */
    @Query("from AccountsDO where ownerType = :ownerType and roleCode = :roleCode and isDeleted = false")
    List<AccountsDO> findByOwnerTypeAndRoleCode(@Param("ownerType") UserOwnerTypeEnum ownerType, @Param("roleCode") String roleCode);

    /**
     * Find users by owner type
     *
     * @param ownerType owner type
     * @return list of users
     */
    @Query("from AccountsDO where ownerType = :ownerType and isDeleted = false")
    List<AccountsDO> findByOwnerType(@Param("ownerType") UserOwnerTypeEnum ownerType);

    /**
     * Find all users that have been locked and limit 1
     *
     * @return {@link Optional }<{@link AccountsDO }>
     */
    @Query("from AccountsDO where ownerType = :ownerType and roleCode = :roleCode and name = :name and isDeleted = false")
    Optional<AccountsDO> findByOwnerTypeOrderByGmtCreateDesc(@Param("ownerType") UserOwnerTypeEnum ownerType, @Param("roleCode") String roleCode, @Param("name") String name);

}
