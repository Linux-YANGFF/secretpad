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

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Custom repository for user accounts with pagination and filtering support
 *
 * @author yangfangfan
 * @date 2025/10/09
 */
@Repository
public class UserAccountsCustomRepository {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Query node users with pagination and filtering
     *
     * @param ownerId  owner ID (node ID)
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @param page     pagination parameters
     * @return list of user accounts
     */
    public List<AccountsDO> pageQueryNodeUsers(String ownerId, String name, String fullName, 
                                               Boolean status, String roleCode, Pageable page) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<AccountsDO> query = cb.createQuery(AccountsDO.class);
        Root<AccountsDO> root = query.from(AccountsDO.class);
        query.select(root);
        query.orderBy(cb.desc(root.get("gmtCreate")));

        List<Predicate> predicates = buildPredicates(cb, root, ownerId, name, fullName, status, roleCode);
        query.where(predicates.toArray(new Predicate[0]));

        TypedQuery<AccountsDO> typedQuery = entityManager.createQuery(query);
        typedQuery.setFirstResult(page.getPageNumber() * page.getPageSize());
        typedQuery.setMaxResults(page.getPageSize());
        
        return typedQuery.getResultList();
    }

    /**
     * Count total number of node users with filtering
     *
     * @param ownerId  owner ID (node ID)
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @return total count
     */
    public Long countNodeUsers(String ownerId, String name, String fullName, 
                               Boolean status, String roleCode) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = cb.createQuery(Long.class);
        Root<AccountsDO> root = query.from(AccountsDO.class);

        List<Predicate> predicates = buildPredicates(cb, root, ownerId, name, fullName, status, roleCode);
        query.select(cb.count(root))
                .where(cb.and(predicates.toArray(new Predicate[0])));

        return entityManager.createQuery(query).getSingleResult();
    }

    /**
     * Query center accounts with pagination and filtering
     *
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @param page     pagination parameters
     * @return list of center accounts
     */
    public List<AccountsDO> pageQueryCenterAccounts(String name, String fullName, 
                                                    Boolean status, String roleCode, Pageable page) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<AccountsDO> query = cb.createQuery(AccountsDO.class);
        Root<AccountsDO> root = query.from(AccountsDO.class);
        query.select(root);
        query.orderBy(cb.desc(root.get("gmtCreate")));

        List<Predicate> predicates = buildCenterAccountPredicates(cb, root, name, fullName, status, roleCode);
        query.where(predicates.toArray(new Predicate[0]));

        TypedQuery<AccountsDO> typedQuery = entityManager.createQuery(query);
        typedQuery.setFirstResult(page.getPageNumber() * page.getPageSize());
        typedQuery.setMaxResults(page.getPageSize());
        
        return typedQuery.getResultList();
    }

    /**
     * Count total number of center accounts with filtering
     *
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @return total count
     */
    public Long countCenterAccounts(String name, String fullName, 
                                    Boolean status, String roleCode) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = cb.createQuery(Long.class);
        Root<AccountsDO> root = query.from(AccountsDO.class);

        List<Predicate> predicates = buildCenterAccountPredicates(cb, root, name, fullName, status, roleCode);
        query.select(cb.count(root))
                .where(cb.and(predicates.toArray(new Predicate[0])));

        return entityManager.createQuery(query).getSingleResult();
    }

    /**
     * Build predicates for filtering conditions
     *
     * @param cb       criteria builder
     * @param root     query root
     * @param ownerId  owner ID (node ID)
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @return list of predicates
     */
    private List<Predicate> buildPredicates(CriteriaBuilder cb, Root<AccountsDO> root,
                                            String ownerId, String name, String fullName,
                                            Boolean status, String roleCode) {
        List<Predicate> predicates = new ArrayList<>();

        // Filter by owner ID (required)
        predicates.add(cb.equal(root.get("ownerId"), ownerId));

        // Filter only non-deleted users
        predicates.add(cb.equal(root.get("isDeleted"), false));

        // Exclude admin users
        predicates.add(cb.notEqual(root.get("roleCode"), "ADMIN"));

        // Filter by name (fuzzy search)
        if (StringUtils.isNotBlank(name)) {
            predicates.add(cb.like(root.get("name").as(String.class), "%" + name + "%"));
        }

        // Filter by full name (fuzzy search)
        if (StringUtils.isNotBlank(fullName)) {
            predicates.add(cb.like(root.get("fullName").as(String.class), "%" + fullName + "%"));
        }

        // Filter by status
        if (Objects.nonNull(status)) {
            predicates.add(cb.equal(root.get("status"), status));
        }

        // Filter by role code
        if (StringUtils.isNotBlank(roleCode)) {
            predicates.add(cb.equal(root.get("roleCode"), roleCode));
        }

        return predicates;
    }

    /**
     * Query institution developers with pagination and filtering
     *
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @param page     pagination parameters
     * @return list of institution developers
     */
    public List<AccountsDO> pageQueryInstitutionDevelopers(String name, String fullName, 
                                                           Boolean status, String roleCode, Pageable page) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<AccountsDO> query = cb.createQuery(AccountsDO.class);
        Root<AccountsDO> root = query.from(AccountsDO.class);
        query.select(root);
        query.orderBy(cb.desc(root.get("gmtCreate")));

        List<Predicate> predicates = buildInstitutionDeveloperPredicates(cb, root, name, fullName, status, roleCode);
        query.where(predicates.toArray(new Predicate[0]));

        TypedQuery<AccountsDO> typedQuery = entityManager.createQuery(query);
        typedQuery.setFirstResult(page.getPageNumber() * page.getPageSize());
        typedQuery.setMaxResults(page.getPageSize());
        
        return typedQuery.getResultList();
    }

    /**
     * Count total number of institution developers with filtering
     *
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @return total count
     */
    public Long countInstitutionDevelopers(String name, String fullName, 
                                           Boolean status, String roleCode) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = cb.createQuery(Long.class);
        Root<AccountsDO> root = query.from(AccountsDO.class);

        List<Predicate> predicates = buildInstitutionDeveloperPredicates(cb, root, name, fullName, status, roleCode);
        query.select(cb.count(root))
                .where(cb.and(predicates.toArray(new Predicate[0])));

        return entityManager.createQuery(query).getSingleResult();
    }

    /**
     * Build predicates for center account filtering conditions
     *
     * @param cb       criteria builder
     * @param root     query root
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @return list of predicates
     */
    private List<Predicate> buildCenterAccountPredicates(CriteriaBuilder cb, Root<AccountsDO> root,
                                                          String name, String fullName,
                                                          Boolean status, String roleCode) {
        List<Predicate> predicates = new ArrayList<>();

        // Filter by owner type (CENTER)
        predicates.add(cb.equal(root.get("ownerType"), "CENTER"));

        // Filter only non-deleted users
        predicates.add(cb.equal(root.get("isDeleted"), false));

        // Exclude admin users
        predicates.add(cb.notEqual(root.get("roleCode"), "ADMIN"));

        // Filter by name (fuzzy search)
        if (StringUtils.isNotBlank(name)) {
            predicates.add(cb.like(root.get("name").as(String.class), "%" + name + "%"));
        }

        // Filter by full name (fuzzy search)
        if (StringUtils.isNotBlank(fullName)) {
            predicates.add(cb.like(root.get("fullName").as(String.class), "%" + fullName + "%"));
        }

        // Filter by status
        if (Objects.nonNull(status)) {
            predicates.add(cb.equal(root.get("status"), status));
        }

        // Filter by role code
        if (StringUtils.isNotBlank(roleCode)) {
            predicates.add(cb.equal(root.get("roleCode"), roleCode));
        }

        return predicates;
    }

    /**
     * Build predicates for institution developer filtering conditions
     *
     * @param cb       criteria builder
     * @param root     query root
     * @param name     user name for fuzzy search
     * @param fullName full name for fuzzy search
     * @param status   user status filter
     * @param roleCode role code filter
     * @return list of predicates
     */
    private List<Predicate> buildInstitutionDeveloperPredicates(CriteriaBuilder cb, Root<AccountsDO> root,
                                                                String name, String fullName,
                                                                Boolean status, String roleCode) {
        List<Predicate> predicates = new ArrayList<>();

        // Filter by owner type (EDGE) and role code (MODELING_ENGINEER)
        predicates.add(cb.equal(root.get("ownerType"), "EDGE"));
        predicates.add(cb.equal(root.get("roleCode"), "MODELING_ENGINEER"));

        // Filter only non-deleted users
        predicates.add(cb.equal(root.get("isDeleted"), false));

        // Filter by name (fuzzy search)
        if (StringUtils.isNotBlank(name)) {
            predicates.add(cb.like(root.get("name").as(String.class), "%" + name + "%"));
        }

        // Filter by full name (fuzzy search)
        if (StringUtils.isNotBlank(fullName)) {
            predicates.add(cb.like(root.get("fullName").as(String.class), "%" + fullName + "%"));
        }

        // Filter by status
        if (Objects.nonNull(status)) {
            predicates.add(cb.equal(root.get("status"), status));
        }

        // Override role code filter if provided (but still maintain MODELING_ENGINEER constraint)
        if (StringUtils.isNotBlank(roleCode) && !"MODELING_ENGINEER".equals(roleCode)) {
            // If a different role code is provided, return empty result by adding impossible condition
            predicates.add(cb.equal(root.get("roleCode"), roleCode));
        }

        return predicates;
    }
}