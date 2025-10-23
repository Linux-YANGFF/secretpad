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

package org.secretflow.secretpad.common.constant.resource;

/**
 * Api Resource Code Constants - Hierarchical Permission System
 *
 * @author beiwei
 * @date 2023/9/11
 */
public class ApiResourceCodeConstants {
    // ========== Global Permissions ==========
    public static final String ALL_INTERFACE_RESOURCE = "ALL_INTERFACE_RESOURCE";

    public static final String ALL_INTERFACE_RESOURCE_INSTITUTION = "ALL_INTERFACE_RESOURCE_INSTITUTION";

    // ========== First Level Menu Permissions ==========
    public static final String MENU_HOME = "MENU_HOME";
    public static final String MENU_DATA_MANAGEMENT = "MENU_DATA_MANAGEMENT";
    public static final String MENU_PROJECT_CENTER = "MENU_PROJECT_CENTER";
    public static final String MENU_COOPERATION_NODE = "MENU_COOPERATION_NODE";
    public static final String MENU_MESSAGE_CENTER = "MENU_MESSAGE_CENTER";
    public static final String MENU_USER_MANAGEMENT = "MENU_USER_MANAGEMENT";
    public static final String MENU_LOG_CENTER = "MENU_LOG_CENTER";
    public static final String MENU_SYSTEM_MONITOR = "MENU_SYSTEM_MONITOR";
    public static final String MENU_RESULT_MANAGER = "MENU_RESULT_MANAGER";
    public static final String MENU_DATA_SOURCE = "MENU_DATA_SOURCE";

    // ========== Second Level Menu Permissions ==========
    // Data Management Sub-menus
    public static final String MENU_MY_DATA = "MENU_MY_DATA";
    public static final String MENU_EXTERNAL_DATA = "MENU_EXTERNAL_DATA";
    
    // Project Center Sub-menus
    public static final String MENU_FEDERATED_MODELING = "MENU_FEDERATED_MODELING";
    public static final String MENU_FEDERATED_PREDICTION = "MENU_FEDERATED_PREDICTION";
    public static final String MENU_PSI = "MENU_PSI";

    // ========== API Permissions ==========
    // Authentication APIs
    public static final String AUTH_LOGIN = "AUTH_LOGIN";
    public static final String AUTH_LOGOUT = "AUTH_LOGOUT";
    public static final String INDEX = "INDEX";
    
    // Node Management APIs
    public static final String NODE_UPDATE = "NODE_UPDATE";
    public static final String NODE_CREATE = "NODE_CREATE";
    public static final String NODE_PAGE = "NODE_PAGE";
    public static final String NODE_GET = "NODE_GET";
    public static final String NODE_DELETE = "NODE_DELETE";
    public static final String NODE_TOKEN = "NODE_TOKEN";
    public static final String NODE_NEW_TOKEN = "NODE_NEW_TOKEN";
    public static final String NODE_REFRESH = "NODE_REFRESH";
    public static final String NODE_LIST = "NODE_LIST";
    public static final String NODE_RESULT_LIST = "NODE_RESULT_LIST";
    public static final String NODE_RESULT_DETAIL = "NODE_RESULT_DETAIL";
    public static final String NODE_RESULT_DELETE = "NODE_RESULT_DELETE";
    public static final String NODE_REGISTER = "NODE_REGISTER";
    public static final String INST_GET = "INST_GET";

    // Data Management APIs
    public static final String DATA_CREATE = "DATA_CREATE";
    public static final String DATA_CREATE_DATA = "DATA_CREATE_DATA";
    public static final String DATA_UPLOAD = "DATA_UPLOAD";
    public static final String DATA_DOWNLOAD = "DATA_DOWNLOAD";
    public static final String DATA_LIST_DATASOURCE = "DATA_LIST_DATASOURCE";
    public static final String DATATABLE_CREATE = "DATATABLE_CREATE";
    public static final String DATATABLE_LIST = "DATATABLE_LIST";
    public static final String DATATABLE_GET = "DATATABLE_GET";
    public static final String DATATABLE_DELETE = "DATATABLE_DELETE";
    public static final String DATATABLE_GRANTED_LIST = "DATATABLE_GRANTED_LIST";
    
    public static final String GRAPH_COMM_I18N = "GRAPH_COMM_I18N";
    public static final String GRAPH_COMM_LIST = "GRAPH_COMM_LIST";
    public static final String GRAPH_COMM_GET = "GRAPH_COMM_GET";
    public static final String GRAPH_COMM_BATH = "GRAPH_COMM_BATH";
    public static final String GRAPH_CREATE = "GRAPH_CREATE";
    public static final String GRAPH_DELETE = "GRAPH_DELETE";
    public static final String GRAPH_META_UPDATE = "GRAPH_META_UPDATE";
    public static final String GRAPH_UPDATE = "GRAPH_UPDATE";
    public static final String GRAPH_LIST = "GRAPH_LIST";

    public static final String MODEL_EXPORT = "MODEL_EXPORT";

    public static final String GRAPH_NODE_UPDATE = "GRAPH_NODE_UPDATE";
    public static final String GRAPH_START = "GRAPH_START";
    public static final String GRAPH_NODE_STATUS = "GRAPH_NODE_STATUS";
    public static final String GRAPH_STOP = "GRAPH_STOP";
    public static final String GRAPH_DETAIL = "GRAPH_DETAIL";
    public static final String GRAPH_NODE_OUTPUT = "GRAPH_NODE_OUTPUT";
    public static final String GRAPH_NODE_LOGS = "GRAPH_NODE_LOGS";
    
    // Node Route Management APIs
    public static final String NODE_ROUTE_CREATE = "NODE_ROUTE_CREATE";
    public static final String NODE_ROUTE_PAGE = "NODE_ROUTE_PAGE";
    public static final String NODE_ROUTE_GET = "NODE_ROUTE_GET";
    public static final String NODE_ROUTE_UPDATE = "NODE_ROUTE_UPDATE";
    public static final String NODE_ROUTE_LIST_NODE = "NODE_ROUTE_LIST_NODE";
    public static final String NODE_ROUTE_REFRESH = "NODE_ROUTE_REFRESH";
    public static final String NODE_ROUTE_DELETE = "NODE_ROUTE_DELETE";
    public static final String NODE_USER_RESET_PWD = "NODE_USER_RESET_PWD";
    public static final String NODE_USER_CREATE = "NODE_USER_CREATE";
    public static final String NODE_USER_DELETE = "NODE_USER_DELETE";
    public static final String NODE_USER_LIST_BY_NODE = "NODE_USER_LIST_BY_NODE";
    public static final String NODE_USER_NODE_LIST = "NODE_USER_NODE_LIST";
    public static final String NODE_USER_REMOTE_NODE_LIST = "NODE_USER_REMOTE_NODE_LIST";
    public static final String NODE_USER_OTHER_NODE_BASE_INFO_LIST = "NODE_USER_OTHER_NODE_BASE_INFO_LIST";
    public static final String PRJ_CREATE = "PRJ_CREATE";
    public static final String PRJ_LIST = "PRJ_LIST";
    public static final String PRJ_GET = "PRJ_GET";
    public static final String PRJ_UPDATE = "PRJ_UPDATE";
    public static final String PRJ_DELETE = "PRJ_DELETE";
    public static final String PRJ_PARTICIPANTS = "PRJ_PARTICIPANTS";
    public static final String PRJ_ARCHIVE = "PRJ_ARCHIVE";
    public static final String PRJ_ADD_INST = "PRJ_ADD_INST";
    public static final String PRJ_ADD_NODE = "PRJ_ADD_NODE";
    public static final String PRJ_ADD_TABLE = "PRJ_ADD_TABLE";
    public static final String PRJ_DATATABLE_DELETE = "PRJ_DATATABLE_DELETE";
    public static final String PRJ_DATATABLE_GET = "PRJ_DATATABLE_GET";
    public static final String PRJ_JOB_LIST = "PRJ_JOB_LIST";
    public static final String PRJ_JOB_GET = "PRJ_JOB_GET";
    public static final String PRJ_JOB_STOP = "PRJ_JOB_STOP";
    public static final String PRJ_TASK_LOGS = "PRJ_TASK_LOGS";
    public static final String PRJ_TASK_OUTPUT = "PRJ_TASK_OUTPUT";
    public static final String REMOTE_USER_RESET_PWD = "REMOTE_USER_RESET_PWD";
    public static final String REMOTE_USER_CREATE = "REMOTE_USER_CREATE";
    public static final String REMOTE_USER_LIST_BY_NODE = "REMOTE_USER_LIST_BY_NODE";
    public static final String USER_CREATE = "USER_CREATE";
    public static final String USER_GET = "USER_GET";
    public static final String USER_DELETE = "USER_DELETE";
    public static final String USER_LIST = "USER_LIST";
    public static final String USER_UPDATE = "USER_UPDATE";
    public static final String USER_UPDATE_PWD = "USER_UPDATE_PWD";

    public static final String MODEL_PAGE = "MODEL_PAGE";
    public static final String MODEL_GET = "MODEL_GET";
    public static final String MODEL_DISCARD = "MODEL_DISCARD";
    public static final String MODEL_DELETE = "MODEL_DELETE";
    public static final String SERV_CREATE = "SERV_CREATE";
    public static final String SERV_DELETE = "SERV_DELETE";
    public static final String COMPONENT_VERSION_LIST = "COMPONENT_VERSION_LIST";

    public static final String SCHEDULED_ID = "SCHEDULED_ID";
    public static final String SCHEDULED_CREATE = "SCHEDULED_CREATE";
    public static final String SCHEDULED_PAGE = "SCHEDULED_PAGE";
    public static final String SCHEDULED_OFFLINE = "SCHEDULED_OFFLINE";

    /**
     * PSI项目添加数据表
     */
    public static final String PRJ_PSI_ADD_TABLE = "PRJ_PSI_ADD_TABLE";
    public static final String PRJ_PSI_DELETE_TABLE = "PRJ_PSI_DELETE_TABLE";
    public static final String PRJ_PSI_UPDATE_TABLE = "PRJ_PSI_UPDATE_TABLE";

    /**
     * PSI任务创建
     */
    public static final String PSI_JOB_CREATE = "PSI_JOB_CREATE";

    /**
     * PSI任务开始
     */
    public static final String PSI_JOB_START = "PSI_JOB_START";

    /**
     * PSI任务列表
     */
    public static final String PSI_JOB_LIST = "PSI_JOB_LIST";

    /**
     * PSI授权数据表列表
     */
    public static final String PSI_DATATABLE_LIST = "PSI_DATATABLE_LIST";

    /**
     * PSI任务状态查询
     */
    public static final String PSI_JOB_STATUS = "PSI_JOB_STATUS";

    /**
     * PSI任务取消
     */
    public static final String PSI_JOB_CANCEL = "PSI_JOB_CANCEL";

    /** 
     * PSI任务停止
     */
    public static final String PSI_JOB_STOP = "PSI_JOB_STOP";

    /**
     * PSI任务重启
     */
    public static final String PSI_JOB_RESTART = "PSI_JOB_RESTART";

    /**
     * PSI任务删除
     */
    public static final String PSI_JOB_DELETE = "PSI_JOB_DELETE";

    /**
     * PSI任务重跑
     */
    public static final String PSI_JOB_RERUN = "PSI_JOB_RERUN";

    /**
     * PSI结果文件下载
     */
    public static final String PSI_DOWNLOAD_RESULT = "PSI_DOWNLOAD_RESULT";

    /**
     * PSI任务日志
     */
    public static final String PSI_JOB_LOGS = "PSI_JOB_LOGS";

    /**
     * 联合预测数据表授权
     */
    public static final String FI_DATATABLE_GRANT = "FI_DATATABLE_GRANT";
    
    /**
     * 联合预测数据表删除
     */
    public static final String FI_DATATABLE_DELETE = "FI_DATATABLE_DELETE";
    
    /**
     * 联合预测数据表配置更新
     */
    public static final String FI_DATATABLE_CONFIG_UPDATE = "FI_DATATABLE_CONFIG_UPDATE";
    
    /**
     * 联合预测数据表列表查询
     */
    public static final String FI_DATATABLE_LIST = "FI_DATATABLE_LIST";
    
    /**
     * 联合预测被授权数据表列表查询
     */
    public static final String FI_DATATABLE_GRANTED_LIST = "FI_DATATABLE_GRANTED_LIST";

    /**
     * 联合预测任务创建
     */
    public static final String FI_JOB_CREATE = "FI_JOB_CREATE";
    
    /**
     * 联合预测任务列表
     */
    public static final String FI_JOB_LIST = "FI_JOB_LIST";

    /**
     * 联合预测任务状态查询
     */
    public static final String FI_JOB_STATUS = "FI_JOB_STATUS";

    /**
     * 联合预测任务删除
     */
    public static final String FI_JOB_DELETE = "FI_JOB_DELETE";
    
    /**
     * 联合预测结果下载
     */
    public static final String FI_JOB_RESULT_DOWNLOAD = "FI_JOB_RESULT_DOWNLOAD";

    /**
     * 联合预测任务取消
     */
    public static final String FI_JOB_CANCEL = "FI_JOB_CANCEL";

    /**
     * 联合预测任务停止
     */
    public static final String FI_JOB_STOP = "FI_JOB_STOP";

    /**
     * 联合预测任务重启
     */
    public static final String FI_JOB_RESTART = "FI_JOB_RESTART";

    /**
     * FI job rerun permission
     */
    public static final String FI_JOB_RERUN = "FI_JOB_RERUN";

    /**
     * 联合预测任务日志
     */
    public static final String FI_JOB_LOGS = "FI_JOB_LOGS";

    /**
     * 联合预测任务详细日志
     */
    public static final String FI_JOB_DETAIL_LOGS = "FI_JOB_DETAIL_LOGS";

    /**
     * PSI任务详细日志
     */
    public static final String PSI_JOB_DETAIL_LOGS = "PSI_JOB_DETAIL_LOGS";

    /**
     * 系统监控 - 获取实时指标
     */
    public static final String SYSTEM_METRICS_CURRENT = "SYSTEM_METRICS_CURRENT";

    /**
     * 系统监控 - 获取历史指标
     */
    public static final String SYSTEM_METRICS_HISTORY = "SYSTEM_METRICS_HISTORY";
    
    /**
     * 审批创建
     */
    public static final String APPROVAL_CREATE = "APPROVAL_CREATE";
    
    /**
     * 审批状态查询
     */
    public static final String APPROVAL_STATUS = "APPROVAL_STATUS";
    
    // ========== Message Center APIs ==========
    /**
     * 消息列表查询
     */
    public static final String MESSAGE_LIST = "MESSAGE_LIST";
    
    /**
     * 消息详情查询
     */
    public static final String MESSAGE_DETAIL = "MESSAGE_DETAIL";
    
    /**
     * 消息回复
     */
    public static final String MESSAGE_REPLY = "MESSAGE_REPLY";
    
    /**
     * 待处理消息数量
     */
    public static final String MESSAGE_PENDING = "MESSAGE_PENDING";
    
    /**
     * 消息任务详情
     */
    public static final String MESSAGE_JOB_DETAIL = "MESSAGE_JOB_DETAIL";

    public static final String MODEL_SERVING_DELETE = "MODEL_SERVING_DELETE";

    public static final String MODEL_SERVING_DISCARD = "MODEL_SERVING_DISCARD";

    public static final String MODEL_SERVING_DETAIL = "MODEL_SERVING_DETAIL";

    /**
     * 日志相关
     */
    public static final String LOG_ADMIN = "LOG_ADMIN";

    public static final String LOG_SYSTEM = "LOG_SYSTEM";

    /**
     * 隐私计算任务列表
     */
    public static final String PRIVACY_COMPUTING_TASK_LIST = "PRIVACY_COMPUTING_TASK_LIST";
    /**
     * 隐私计算任务详情
     */
    public static final String PRIVACY_COMPUTING_TASK_DETAIL = "PRIVACY_COMPUTING_TASK_DETAIL";
    
    /**
     * 数据源创建
     */
    public static final String DATA_SOURCE_CREATE = "DATA_SOURCE_CREATE";
    /**
     * 数据源删除
     */
    public static final String DATA_SOURCE_DELETE = "DATA_SOURCE_DELETE";
    /**
     * 数据源列表查询
     */
    public static final String DATA_SOURCE_LIST = "DATA_SOURCE_LIST";
    /**
     * 数据源详情查询
     */
    public static final String DATA_SOURCE_DETAIL = "DATA_SOURCE_DETAIL";
    /**
     * 数据源节点查询
     */
    public static final String DATA_SOURCE_NODES = "DATA_SOURCE_NODES";
}
