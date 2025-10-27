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

package org.secretflow.secretpad.common.constant;

/**
 * Admin log code constants for management operations
 *
 * @author yangfangfan
 * @date 2025/01/15
 */
public class AdminLogCodeConstants {

    // PSI Job Operations
    public static final String PSI_JOB_CREATE = "PSI_JOB_CREATE";
    public static final String PSI_JOB_START = "PSI_JOB_START";
    public static final String PSI_JOB_DELETE = "PSI_JOB_DELETE";
    public static final String PSI_JOB_CANCEL = "PSI_JOB_CANCEL";
    public static final String PSI_JOB_STOP = "PSI_JOB_STOP";
    public static final String PSI_JOB_RESTART = "PSI_JOB_RESTART";
    public static final String PSI_JOB_DOWNLOAD = "PSI_JOB_DOWNLOAD";
    public static final String PSI_JOB_LIST = "PSI_JOB_LIST";
    public static final String PSI_JOB_DETAIL = "PSI_JOB_DETAIL";
    public static final String PSI_JOB_RERUN = "PSI_JOB_RERUN";

    // FI Job Operations
    public static final String FI_JOB_CREATE = "FI_JOB_CREATE";
    public static final String FI_JOB_DELETE = "FI_JOB_DELETE";
    public static final String FI_JOB_CANCEL = "FI_JOB_CANCEL";
    public static final String FI_JOB_STOP = "FI_JOB_STOP";
    public static final String FI_JOB_RESTART = "FI_JOB_RESTART";
    public static final String FI_JOB_RERUN = "FI_JOB_RERUN";
    public static final String FI_JOB_DOWNLOAD = "FI_JOB_DOWNLOAD";

    // Project Operations
    public static final String PROJECT_ADD_NODE = "PROJECT_ADD_NODE";
    public static final String PROJECT_ADD_DATATABLE = "PROJECT_ADD_DATATABLE";
    public static final String PROJECT_DELETE_DATATABLE = "PROJECT_DELETE_DATATABLE";
    public static final String PROJECT_JOB_STOP = "PROJECT_JOB_STOP";
    public static final String PROJECT_ARCHIVE = "PROJECT_ARCHIVE";
    public static final String PROJECT_DATATABLE_CONFIG_UPDATE = "PROJECT_DATATABLE_CONFIG_UPDATE";
    public static final String PROJECT_ADD_DATATABLE_PSI = "PROJECT_ADD_DATATABLE_PSI";
    public static final String PROJECT_ADD_DATATABLE_FI = "PROJECT_ADD_DATATABLE_FI";
    public static final String PROJECT_ADD_INST = "PROJECT_ADD_INST";
    public static final String PROJECT_DELETE_INST = "PROJECT_DELETE_INST";
    public static final String PROJECT_UPDATE_INST = "PROJECT_UPDATE_INST";
    public static final String PROJECT_ADD_NODE_PSI = "PROJECT_ADD_NODE_PSI";
    public static final String PROJECT_ADD_NODE_FI = "PROJECT_ADD_NODE_FI";
    public static final String PROJECT_DELETE_NODE = "PROJECT_DELETE_NODE";
    public static final String PROJECT_UPDATE_NODE = "PROJECT_UPDATE_NODE";
    public static final String PROJECT_UPDATE = "PROJECT_UPDATE";
    public static final String PROJECT_DELETE = "PROJECT_DELETE";
    public static final String PROJECT_CREATE = "PROJECT_CREATE";

    // User Operations
    public static final String USER_RESET_PASSWORD = "USER_RESET_PASSWORD";
    public static final String USER_UPDATE_PASSWORD = "USER_UPDATE_PASSWORD";
    public static final String USER_DELETE = "USER_DELETE";
    public static final String USER_CREATE = "USER_CREATE";
    public static final String USER_UPDATE = "USER_UPDATE";
    public static final String USER_LOGIN = "USER_LOGIN";
    public static final String USER_LOGOUT = "USER_LOGOUT";

    // Model Operations
    public static final String MODEL_SERVING_PUBLISH = "MODEL_SERVING_PUBLISH";
    public static final String MODEL_SERVING_OFFLINE = "MODEL_SERVING_OFFLINE";
    public static final String MODEL_SERVING_DELETE = "MODEL_SERVING_DELETE";
    public static final String MODEL_SERVING_DISCARD = "MODEL_SERVING_DISCARD";
    public static final String MODEL_SERVING_CREATE = "MODEL_SERVING_CREATE";
    public static final String MODEL_DELETE = "MODEL_DELETE";
    public static final String MODEL_EXPORT_PACK = "MODEL_EXPORT_PACK";

    // Vote Operations
    public static final String VOTE_REJECT = "VOTE_REJECT";
    public static final String VOTE_APPROVE = "VOTE_APPROVE";
    public static final String VOTE_REPLY = "VOTE_REPLY";

    // Node Operations
    public static final String NODE_P2P_CREATE = "NODE_P2P_CREATE";
    public static final String NODE_P2P_DELETE = "NODE_P2P_DELETE";
    public static final String NODE_P2P_UPDATE = "NODE_P2P_UPDATE";
    public static final String NODE_P2P_DELETE_ROUTE = "NODE_P2P_DELETE_ROUTE";
    public static final String NODE_P2P_DELETE_ROUTE_RELATION = "NODE_P2P_DELETE_ROUTE_RELATION";
    public static final String NODE_P2P_DELETE_ROUTE_RELATION_IN_DB = "NODE_P2P_DELETE_ROUTE_RELATION_IN_DB";
    public static final String NODE_P2P_DELETE_ROUTE_RELATION_IN_KUSCIA = "NODE_P2P_DELETE_ROUTE_RELATION_IN_KUSCIA";
    public static final String NODE_UPDATE = "NODE_UPDATE";
    public static final String NODE_CREATE = "NODE_CREATE";
    public static final String NODE_DELETE = "NODE_DELETE";
    public static final String NODE_ROUTE_UPDATE = "NODE_ROUTE_UPDATE";
    public static final String NODE_ROUTE_DELETE = "NODE_ROUTE_DELETE";

    // Data Operations
    public static final String DATA_DOWNLOAD = "DATA_DOWNLOAD";
    public static final String DATA_RESULT_DELETE = "DATA_RESULT_DELETE";
    public static final String DATATABLE_DELETE = "DATATABLE_DELETE";
    public static final String DATATABLE_CREATE = "DATATABLE_CREATE";
    public static final String DATA_SOURCE_CREATE = "DATA_SOURCE_CREATE";
    public static final String DATA_SOURCE_DELETE = "DATA_SOURCE_DELETE";
    public static final String DATATABLE_PUSH_TO_TEE = "DATATABLE_PUSH_TO_TEE";

    public static final String APPROVAL_CREATE = "APPROVAL_CREATE";

    private AdminLogCodeConstants() {
        // Utility class, prevent instantiation
    }
}