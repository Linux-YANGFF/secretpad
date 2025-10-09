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

import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.persistence.entity.ProjectDO;
import org.secretflow.secretpad.persistence.entity.ProjectResultDO;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom repository for project result pagination queries
 * Implements real-time pagination to avoid memory overflow issues
 *
 * @author yangfangfan
 * @date 2025/09/23
 */
@Slf4j
@Repository
public class ProjectResultCustomRepository {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Query projects with results using real-time pagination
     * Only returns projects that have results for the specified node
     *
     * @param nodeId node ID to filter results
     * @param projectName project name filter (optional)
     * @param projectType project type filter (optional)
     * @param pageable pagination parameters
     * @return paginated list of projects with results
     */
    public List<ProjectDO> findProjectsWithResults(String nodeId, String projectName, 
                                                  String projectType, Pageable pageable) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<ProjectDO> query = cb.createQuery(ProjectDO.class);
        Root<ProjectDO> projectRoot = query.from(ProjectDO.class);
        
        // Create subquery to check if project has results for the node
        Subquery<String> subquery = query.subquery(String.class);
        Root<ProjectResultDO> resultRoot = subquery.from(ProjectResultDO.class);
        subquery.select(resultRoot.get("upk").get("projectId"))
               .where(cb.and(
                   cb.equal(resultRoot.get("upk").get("projectId"), projectRoot.get("projectId")),
                   cb.equal(resultRoot.get("upk").get("nodeId"), nodeId)
               ));
        
        List<Predicate> predicates = new ArrayList<>();
        
        // Main condition: project must have results for the node
        predicates.add(cb.exists(subquery));
        
        // Optional project name filter
        if (StringUtils.hasText(projectName)) {
            predicates.add(cb.like(
                cb.lower(projectRoot.get("name")), 
                "%" + projectName.toLowerCase() + "%"
            ));
        }
        
        // Optional project type filter
        if (StringUtils.hasText(projectType)) {
            predicates.add(cb.equal(projectRoot.get("projectType"), projectType));
        }

        query.select(projectRoot)
             .where(cb.and(predicates.toArray(new Predicate[0])))
             .orderBy(cb.desc(projectRoot.get("gmtModified")));
        
        TypedQuery<ProjectDO> typedQuery = entityManager.createQuery(query);
        typedQuery.setFirstResult((int) pageable.getOffset());
        typedQuery.setMaxResults(pageable.getPageSize());
        
        return typedQuery.getResultList();
    }

    /**
     * Count total projects with results for the specified node
     *
     * @param nodeId node ID to filter results
     * @param projectName project name filter (optional)
     * @param projectType project type filter (optional)
     * @return total count of projects with results
     */
    public Long countProjectsWithResults(String nodeId, String projectName, String projectType) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = cb.createQuery(Long.class);
        Root<ProjectDO> projectRoot = query.from(ProjectDO.class);
        
        // Create subquery to check if project has results for the node
        Subquery<String> subquery = query.subquery(String.class);
        Root<ProjectResultDO> resultRoot = subquery.from(ProjectResultDO.class);
        subquery.select(resultRoot.get("upk").get("projectId"))
               .where(cb.and(
                   cb.equal(resultRoot.get("upk").get("projectId"), projectRoot.get("projectId")),
                   cb.equal(resultRoot.get("upk").get("nodeId"), nodeId)
               ));
        
        List<Predicate> predicates = new ArrayList<>();
        
        // Main condition: project must have results for the node
        predicates.add(cb.exists(subquery));
        
        // Optional project name filter
        if (StringUtils.hasText(projectName)) {
            predicates.add(cb.like(
                cb.lower(projectRoot.get("name")), 
                "%" + projectName.toLowerCase() + "%"
            ));
        }
        
        // Optional project type filter
        if (StringUtils.hasText(projectType)) {
            predicates.add(cb.equal(projectRoot.get("projectType"), projectType));
        }

        query.select(cb.count(projectRoot))
             .where(cb.and(predicates.toArray(new Predicate[0])));
        
        return entityManager.createQuery(query).getSingleResult();
    }
}