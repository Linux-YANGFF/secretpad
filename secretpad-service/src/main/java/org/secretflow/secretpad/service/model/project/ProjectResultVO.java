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

package org.secretflow.secretpad.service.model.project;

import org.secretflow.secretpad.common.util.DateTimes;
import org.secretflow.secretpad.persistence.entity.ProjectDO;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * Project result view object
 *
 * @author yangfangfan
 * @date 2025/09/23
 */
@Getter
@Setter
@ToString
@Builder
public class ProjectResultVO {

    /**
     * Project ID
     */
    @Schema(description = "project id")
    private String projectId;

    /**
     * Project name
     */
    @Schema(description = "project name")
    private String projectName;

    /**
     * Project description
     */
    @Schema(description = "project description")
    private String description;

    /**
     * Project type
     */
    @Schema(description = "project type")
    private String projectType;

    /**
     * Project status
     */
    @Schema(description = "project status")
    private String status;

    /**
     * Result count
     */
    @Schema(description = "result count")
    private Long resultCount;

    /**
     * Created time
     */
    @Schema(description = "created time")
    private String gmtCreate;

    /**
     * Modified time
     */
    @Schema(description = "modified time")
    private String gmtModified;

    /**
     * Build project result view object from project data object
     *
     * @param projectDO project data object
     * @param resultCount result count
     * @return project result view object
     */
    public static ProjectResultVO fromProjectDO(ProjectDO projectDO, Long resultCount) {
        return ProjectResultVO.builder()
                .projectId(projectDO.getProjectId())
                .projectName(projectDO.getName())
                .description(projectDO.getDescription())
                .projectType(projectDO.getProjectType())
                .status(String.valueOf(projectDO.getStatus()))
                .resultCount(resultCount)
                .gmtCreate(DateTimes.toRfc3339(projectDO.getGmtCreate()))
                .gmtModified(DateTimes.toRfc3339(projectDO.getGmtModified()))
                .build();
    }
}