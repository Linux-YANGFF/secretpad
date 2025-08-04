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

package org.secretflow.secretpad.common.config;

import org.secretflow.secretpad.common.enums.ApiOperationTypeEnum;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * API English permission config class
 * Define default permission operation type and special rules for different API resources
 *
 * @author yangfangfan
 * @date 2025/07/30
 */
public class ApiPermissionConfig {
    
    /**
     * Set of API resource codes that are explicitly read-only
     * These APIs are considered read-only regardless of the HTTP method
     */
    public static final Set<String> READ_API_CODES = Set.of(
        // Node related read-only operations
        "NODE_PAGE",
        "NODE_GET",
        "NODE_LIST",
        "NODE_RESULT_LIST",
        "NODE_RESULT_DETAIL",
        "NODE_TOKEN",
        
        // Institution related read-only operations
        "INST_GET",
        
        // User related read-only operations    
        "USER_GET",
        "ENV_GET",
        
        // Data related read-only operations
        "DATA_LIST_DATASOURCE",
        "DATATABLE_LIST",
        "DATATABLE_GET",
        "DATATABLE_GRANTED_LIST",
        
        // Graph related read-only operations
        "GRAPH_COMM_I18N",
        "GRAPH_COMM_LIST",
        "GRAPH_COMM_GET",
        "GRAPH_COMM_BATH",
        "GRAPH_LIST",
        "GRAPH_DETAIL",
        "GRAPH_NODE_STATUS",
        "GRAPH_NODE_OUTPUT",
        "GRAPH_NODE_LOGS",
        
        // Model related read-only operations
        "MODEL_PAGE",
        "MODEL_GET",
        
        // Index
        "INDEX",
        
        // Route related read-only operations
        "NODE_ROUTE_PAGE",
        "NODE_ROUTE_GET",
        "NODE_ROUTE_LIST_NODE",
        
        // Node user related read-only operations
        "NODE_USER_LIST_BY_NODE",
        "NODE_USER_NODE_LIST",
        "NODE_USER_REMOTE_NODE_LIST",
        "NODE_USER_OTHER_NODE_BASE_INFO_LIST",
        
        // Project related read-only operations
        "PRJ_LIST",
        "PRJ_GET",
        "PRJ_PARTICIPANTS",
        "PRJ_DATATABLE_GET",
        "PRJ_JOB_LIST",
        "PRJ_JOB_GET",
        "PRJ_TASK_LOGS",
        "PRJ_TASK_OUTPUT",
        
        // Remote user related read-only operations
        "REMOTE_USER_LIST_BY_NODE",
        
        // Component version list
        "COMPONENT_VERSION_LIST",
        
        // Scheduled related read-only operations
        "SCHEDULED_ID",
        "SCHEDULED_PAGE",
        
        // PSI related read-only operations
        "PSI_JOB_LIST",
        "PSI_DATATABLE_LIST",
        "PSI_JOB_STATUS",
        "PSI_JOB_LOGS",
        "PSI_JOB_DETAIL_LOGS",
        
        // Federated learning related read-only operations
        "FI_DATATABLE_LIST",
        "FI_DATATABLE_GRANTED_LIST",
        "FI_JOB_LIST",
        "FI_JOB_STATUS",
        "FI_JOB_LOGS",
        "FI_JOB_DETAIL_LOGS",
        
        // System monitoring related read-only operations
        "SYSTEM_METRICS_CURRENT",
        "SYSTEM_METRICS_HISTORY",
        
        // Approval status query
        "APPROVAL_STATUS",

        "MESSAGE_PENDING"
    );
    
    /**
     * Explicitly write API resource code collection
     * These APIs are considered write operations regardless of the HTTP method
     */
    public static final Set<String> WRITE_API_CODES = Set.of(
        // Global permission resource
        "ALL_INTERFACE_RESOURCE",
        "ALL_INTERFACE_RESOURCE_READ",
        "ALL_INTERFACE_RESOURCE_INSTITUTION",
        
        // Node related write operations
        "NODE_UPDATE",
        "NODE_CREATE",
        "NODE_DELETE",
        "NODE_NEW_TOKEN",
        "NODE_REFRESH",
        "NODE_REGISTER",
        
        // Authentication related write operations
        "AUTH_LOGIN",
        "AUTH_LOGOUT",
        
        // Data related write operations
        "DATA_CREATE",
        "DATA_CREATE_DATA",
        "DATA_UPLOAD",
        "DATA_DOWNLOAD",
        "DATATABLE_CREATE",
        "DATATABLE_DELETE",
        
        // Graph related write operations
        "GRAPH_CREATE",
        "GRAPH_DELETE",
        "GRAPH_META_UPDATE",
        "GRAPH_UPDATE",
        "GRAPH_NODE_UPDATE",
        "GRAPH_START",
        "GRAPH_STOP",
        
        // Model related write operations
        "MODEL_EXPORT",
        "MODEL_DISCARD",
        "MODEL_DELETE",
        
        // Service related write operations
        "SERV_CREATE",
        "SERV_DELETE",
        
        // Route related write operations
        "NODE_ROUTE_CREATE",
        "NODE_ROUTE_UPDATE",
        "NODE_ROUTE_REFRESH",
        "NODE_ROUTE_DELETE",
        
        // Node user related write operations
        "NODE_USER_RESET_PWD",
        "NODE_USER_CREATE",
        "NODE_USER_DELETE",
        
        // Project related write operations
        "PRJ_CREATE",
        "PRJ_UPDATE",
        "PRJ_DELETE",
        "PRJ_ARCHIVE",
        "PRJ_ADD_INST",
        "PRJ_ADD_NODE",
        "PRJ_ADD_TABLE",
        "PRJ_DATATABLE_DELETE",
        "PRJ_JOB_STOP",
        
        // Remote user related write operations
        "REMOTE_USER_RESET_PWD",
        "REMOTE_USER_CREATE",
        
        // User related write operations
        "USER_CREATE",
        "USER_DELETE",
        "USER_UPDATE_PWD",
        
        // Scheduled related write operations
        "SCHEDULED_CREATE",
        "SCHEDULED_OFFLINE",
        
        // PSI related write operations
        "PRJ_PSI_ADD_TABLE",
        "PRJ_PSI_DELETE_TABLE",
        "PRJ_PSI_UPDATE_TABLE",
        "PSI_JOB_CREATE",
        "PSI_JOB_START",
        "PSI_JOB_CANCEL",
        "PSI_JOB_STOP",
        "PSI_JOB_RESTART",
        "PSI_JOB_DELETE",
        "PSI_DOWNLOAD_RESULT",
        
        // Federated learning related write operations
        "FI_DATATABLE_GRANT",
        "FI_DATATABLE_DELETE",
        "FI_DATATABLE_CONFIG_UPDATE",
        "FI_JOB_CREATE",
        "FI_JOB_DELETE",
        "FI_JOB_RESULT_DOWNLOAD",
        "FI_JOB_CANCEL",
        
        // Approval related write operations
        "APPROVAL_CREATE"
    );
    
    /**
     * API resource code to operation type mapping
     * Used to override the automatically inferred results
     */
    private static final Map<String, ApiOperationTypeEnum> API_OPERATION_TYPE_MAPPING = new HashMap<>();
    
    static {
        // Initialize read-only API mapping
        READ_API_CODES.forEach(code -> 
            API_OPERATION_TYPE_MAPPING.put(code, ApiOperationTypeEnum.read)
        );
        
        // Initialize write operation API mapping
        WRITE_API_CODES.forEach(code -> 
            API_OPERATION_TYPE_MAPPING.put(code, ApiOperationTypeEnum.write)
        );
    }
    
    /**
     * Get the operation type of the API resource code
     * 
     * @param apiCode API resource code
     * @return Operation type, return null if not configured
     */
    public static ApiOperationTypeEnum getOperationType(String apiCode) {
        return API_OPERATION_TYPE_MAPPING.get(apiCode);
    }
    
    /**
     * Check if the API resource code is a read-only operation
     * 
     * @param apiCode API resource code
     * @return Whether it is a read-only operation
     */
    public static boolean isReadOnlyApi(String apiCode) {
        return READ_API_CODES.contains(apiCode);
    }
    
    /**
     * Check if the API resource code is a write operation
     * 
     * @param apiCode API resource code 
     * @return Whether it is a write operation
     */
    public static boolean isWriteApi(String apiCode) {
        return WRITE_API_CODES.contains(apiCode);
    }
}