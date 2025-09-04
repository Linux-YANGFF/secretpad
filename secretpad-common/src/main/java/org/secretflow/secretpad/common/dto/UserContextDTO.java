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

package org.secretflow.secretpad.common.dto;

import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.util.JsonUtils;

import com.fasterxml.jackson.annotation.JsonSetter;
import lombok.*;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.CollectionUtils;

import java.util.Set;
import java.util.HashSet;
import java.util.List;

/**
 * @author beiwei
 * @date 2023/9/12
 */
@Setter
@Getter
@ToString
@NoArgsConstructor
@Builder
@AllArgsConstructor
public class UserContextDTO {
    private String token;
    private String name;
    private PlatformTypeEnum platformType;
    private String platformNodeId;
    private UserOwnerTypeEnum ownerType;
    private String ownerId;
    private String ownerName;

    private Set<String> projectIds;
    private Object apiResources;
    private String roleCode;
    
    /**
     * Custom setter for apiResources to handle JSON deserialization
     * Converts List to Set if needed to maintain backward compatibility
     */
    @JsonSetter("apiResources")
    public void setApiResources(Object apiResources) {
        if (apiResources instanceof List) {
            // Convert List to Set to maintain consistency
            @SuppressWarnings("unchecked")
            List<String> resourceList = (List<String>) apiResources;
            this.apiResources = new HashSet<>(resourceList);
        } else {
            this.apiResources = apiResources;
        }
    }

    public String getRoleCode() {
        return roleCode;
    }

    /**
     * only for edge platform rpc.
     */
    private Boolean virtualUserForNode;

    /**
     * deploy-mode:${DEPLOY_MODE:MPC} # MPC TEE ALL-IN-ONE
     *
     * @see application.yaml  secretpad:deploy-mode
     */
    private String deployMode;

    public static UserContextDTO fromJson(String jsonStr) {
        return JsonUtils.toJavaObject(jsonStr, UserContextDTO.class);
    }

    public boolean containProjectId(String projectId) {
        if (StringUtils.isBlank(projectId)) {
            return false;
        }
        if (CollectionUtils.isEmpty(projectIds)) {
            return false;
        }
        return projectIds.contains(projectId);
    }

    public boolean containInterfaceResource(String resourceCode) {
        if (StringUtils.isBlank(resourceCode)) {
            return false;
        }
        if (apiResources == null) {
            return false;
        }
        
        // Handle backward compatibility - if apiResources is still a Set<String>
        if (apiResources instanceof Set) {
            @SuppressWarnings("unchecked")
            Set<String> resourceSet = (Set<String>) apiResources;
            return resourceSet.contains(resourceCode);
        }
        
        // Handle new hierarchical structure - if apiResources is a Map
        if (apiResources instanceof java.util.Map) {
            return containsResourceInHierarchy(resourceCode, apiResources);
        }
        
        return false;
    }
    
    @SuppressWarnings("unchecked")
    private boolean containsResourceInHierarchy(String resourceCode, Object structure) {
        if (structure instanceof java.util.Map) {
            java.util.Map<String, Object> map = (java.util.Map<String, Object>) structure;
            
            // Check if the resource code is a direct key
            if (map.containsKey(resourceCode)) {
                return true;
            }
            
            // Recursively check nested structures
            for (Object value : map.values()) {
                if ("ALL".equals(value)) {
                    // If value is "ALL", it means all permissions under this menu
                    continue;
                }
                if (value instanceof java.util.Set) {
                    Set<String> resourceSet = (Set<String>) value;
                    if (resourceSet.contains(resourceCode)) {
                        return true;
                    }
                }
                if (value instanceof java.util.Map) {
                    if (containsResourceInHierarchy(resourceCode, value)) {
                        return true;
                    }
                }
            }
        }
        
        return false;
    }

    public String toJsonStr() {
        return JsonUtils.toJSONString(this);
    }
}
