-- 新增角色数据
INSERT OR IGNORE INTO sys_role VALUES(6,'INSTITUTION_ADMIN','机构管理员',0,'2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role VALUES(7,'DATA_ADMIN','数据管理员',0,'2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role VALUES(8,'MODELING_ENGINEER','建模工程师',0,'2024-03-22 08:07:37','2024-03-22 08:07:37');

-- 扩展user_accounts表
ALTER TABLE user_accounts ADD COLUMN role_code VARCHAR(32) DEFAULT 'DATA_ADMIN'; -- 用户绑定的业务角色，默认为DATA_ADMIN
ALTER TABLE user_accounts ADD COLUMN deployment_mode VARCHAR(16) DEFAULT 'CENTER'; -- 部署模式：CENTER/EDGE/P2P
ALTER TABLE user_accounts ADD COLUMN sync_to_center TINYINT(1) DEFAULT '0'; -- 是否需要同步到中心节点
ALTER TABLE user_accounts ADD COLUMN source_node_id VARCHAR(64) DEFAULT NULL; -- 创建用户的源节点ID
ALTER TABLE user_accounts ADD COLUMN description text DEFAULT NULL; -- 用户描述
ALTER TABLE user_accounts ADD COLUMN status TINYINT(1) DEFAULT '1'; -- 用户状态：1-启用，0-禁用
ALTER TABLE user_accounts ADD COLUMN full_name VARCHAR(64) DEFAULT NULL; -- 用户全名称
ALTER TABLE project ADD COLUMN project_type varchar(64) default 'MODELING' not null;
ALTER TABLE node_route ADD COLUMN is_transit boolean default false not null;
ALTER TABLE node_route ADD COLUMN transit_node_id VARCHAR(256) DEFAULT NULL;
ALTER TABLE node_route_approval_config ADD COLUMN is_transit boolean default false not null;
ALTER TABLE node_route_approval_config ADD COLUMN transit_node_id VARCHAR(256) DEFAULT NULL;

-- Insert API permissions
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_CREATE','PSI_JOB_CREATE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_START','PSI_JOB_START');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_LIST','PSI_JOB_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_DATATABLE_LIST','PSI_DATATABLE_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_STATUS','PSI_JOB_STATUS');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_CANCEL','PSI_JOB_CANCEL');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_STOP','PSI_JOB_STOP');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_RESTART','PSI_JOB_RESTART');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_DELETE','PSI_JOB_DELETE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_DOWNLOAD_RESULT','PSI_DOWNLOAD_RESULT');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_LOGS','PSI_JOB_LOGS');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_DATATABLE_GRANT','FI_DATATABLE_GRANT');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_DATATABLE_DELETE','FI_DATATABLE_DELETE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_DATATABLE_CONFIG_UPDATE','FI_DATATABLE_CONFIG_UPDATE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_DATATABLE_LIST','FI_DATATABLE_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_DATATABLE_GRANTED_LIST','FI_DATATABLE_GRANTED_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_CREATE','FI_JOB_CREATE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_LIST','FI_JOB_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_STATUS','FI_JOB_STATUS');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_DELETE','FI_JOB_DELETE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_CANCEL','FI_JOB_CANCEL');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_DETAIL_LOGS','FI_JOB_DETAIL_LOGS');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_DETAIL_LOGS','PSI_JOB_DETAIL_LOGS');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_LOGS','FI_JOB_LOGS');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','ALL_INTERFACE_RESOURCE_INSTITUTION','ALL_INTERFACE_RESOURCE_INSTITUTION');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','USER_DELETE','USER_DELETE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MODEL_SERVING_DETAIL','MODEL_SERVING_DETAIL');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MODEL_SERVING_DELETE','MODEL_SERVING_DELETE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MESSAGE_JOB_DETAIL','MESSAGE_JOB_DETAIL');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MESSAGE_PENDING','MESSAGE_PENDING');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MESSAGE_REPLY','MESSAGE_REPLY');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MESSAGE_DETAIL','MESSAGE_DETAIL');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MESSAGE_LIST','MESSAGE_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','USER_LIST','USER_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','LOG_SYSTEM','LOG_SYSTEM');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','LOG_ADMIN','LOG_ADMIN');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PRIVACY_COMPUTING_TASK_LIST','PRIVACY_COMPUTING_TASK_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PRIVACY_COMPUTING_TASK_DETAIL','PRIVACY_COMPUTING_TASK_DETAIL');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','APPROVAL_CREATE','APPROVAL_CREATE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','APPROVAL_STATUS','APPROVAL_STATUS');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','DATA_SOURCE_CREATE','DATA_SOURCE_CREATE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','DATA_SOURCE_DELETE','DATA_SOURCE_DELETE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','DATA_SOURCE_LIST','DATA_SOURCE_LIST');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','DATA_SOURCE_DETAIL','DATA_SOURCE_DETAIL');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','DATA_SOURCE_NODES','DATA_SOURCE_NODES');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','NODE_RESULT_DELETE','NODE_RESULT_DELETE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_RERUN','FI_JOB_RERUN');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_STOP','FI_JOB_STOP');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','FI_JOB_RESTART','FI_JOB_RESTART');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','PSI_JOB_RERUN','PSI_JOB_RERUN');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MODEL_SERVING_DISCARD','MODEL_SERVING_DISCARD');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','SYSTEM_METRICS_HISTORY','SYSTEM_METRICS_HISTORY');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MODEL_DELETE','MODEL_DELETE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MODEL_EXPORT','MODEL_EXPORT');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MODEL_DISCARD','MODEL_DISCARD');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MODEL_PAGE','MODEL_PAGE');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES('API','MODEL_GET','MODEL_GET');

-- Add hierarchy support to sys_resource table
ALTER TABLE sys_resource ADD COLUMN parent_id VARCHAR(64) DEFAULT NULL;
CREATE INDEX IF NOT EXISTS idx_sys_resource_parent_id ON sys_resource(parent_id);

-- Insert first level menu permissions
INSERT OR IGNORE INTO sys_resource(resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_HOME', '首页');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_DATA_MANAGEMENT', '数据管理');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_PROJECT_CENTER', '项目中心');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_COOPERATION_NODE', '合作节点');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_MESSAGE_CENTER', '消息中心');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_RESULT_MANAGER', '结果管理');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_LOG_CENTER', '日志中心');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_USER_MANAGEMENT', '用户管理');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name) VALUES ('MENU', 'MENU_DATA_SOURCE', '数据源管理');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name, parent_id) VALUES ('MENU', 'MENU_MY_DATA', '我的数据', 'MENU_DATA_MANAGEMENT');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name, parent_id) VALUES ('MENU', 'MENU_EXTERNAL_DATA', '外部数据', 'MENU_DATA_MANAGEMENT');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name, parent_id) VALUES ('MENU', 'MENU_FEDERATED_MODELING', '联合建模', 'MENU_PROJECT_CENTER');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name, parent_id) VALUES ('MENU', 'MENU_PRIVACY_COMPUTING', '隐私计算专有项目', 'MENU_PROJECT_CENTER');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name, parent_id) VALUES ('MENU', 'MENU_FEDERATED_PREDICTION', '联合预测', 'MENU_PRIVACY_COMPUTING');
INSERT OR IGNORE INTO sys_resource (resource_type, resource_code, resource_name, parent_id) VALUES ('MENU', 'MENU_PSI', '隐私求交', 'MENU_PRIVACY_COMPUTING');

-- My Data APIs under MENU_MY_DATA
UPDATE sys_resource SET parent_id = 'MENU_MY_DATA' 
WHERE resource_code IN (
    'DATA_CREATE', 'DATA_CREATE_DATA', 'DATA_UPLOAD', 'DATA_DOWNLOAD', 'DATA_LIST_DATASOURCE',
    'DATATABLE_CREATE', 'DATATABLE_LIST', 'DATATABLE_GET', 'DATATABLE_DELETE',
    'FI_DATATABLE_GRANT', 'FI_DATATABLE_DELETE', 'FI_DATATABLE_CONFIG_UPDATE', 'FI_DATATABLE_LIST',
    'PSI_DATATABLE_LIST', 'PRJ_PSI_ADD_TABLE', 'PRJ_PSI_DELETE_TABLE', 'PRJ_PSI_UPDATE_TABLE',
    'PRJ_ADD_TABLE', 'PRJ_DATATABLE_DELETE', 'PRJ_DATATABLE_GET'
);

-- External Data APIs under MENU_EXTERNAL_DATA
UPDATE sys_resource SET parent_id = 'MENU_EXTERNAL_DATA' 
WHERE resource_code IN ('DATATABLE_GRANTED_LIST', 'FI_DATATABLE_GRANTED_LIST');

-- Node Management and Node Route APIs under MENU_COOPERATION_NODE
UPDATE sys_resource SET parent_id = 'MENU_COOPERATION_NODE' 
WHERE resource_code IN (
    'NODE_UPDATE', 'NODE_CREATE', 'NODE_PAGE', 'NODE_GET', 'NODE_DELETE', 
    'NODE_TOKEN', 'NODE_NEW_TOKEN', 'NODE_REFRESH', 'NODE_LIST', 
    'NODE_REGISTER', 'INST_GET',
    'NODE_ROUTE_CREATE', 'NODE_ROUTE_PAGE', 'NODE_ROUTE_GET', 'NODE_ROUTE_UPDATE', 
    'NODE_ROUTE_LIST_NODE', 'NODE_ROUTE_REFRESH', 'NODE_ROUTE_DELETE'
);

-- Federated Modeling APIs under MENU_FEDERATED_MODELING
UPDATE sys_resource SET parent_id = 'MENU_FEDERATED_MODELING' 
WHERE resource_code IN (
    'GRAPH_COMM_I18N', 'GRAPH_COMM_LIST', 'GRAPH_COMM_GET', 'GRAPH_COMM_BATH',
    'GRAPH_CREATE', 'GRAPH_DELETE', 'GRAPH_META_UPDATE', 'GRAPH_UPDATE', 'GRAPH_LIST',
    'GRAPH_NODE_UPDATE', 'GRAPH_START', 'GRAPH_NODE_STATUS', 'GRAPH_STOP', 
    'GRAPH_DETAIL', 'GRAPH_NODE_LOGS',
    'MODEL_EXPORT', 'MODEL_PAGE', 'MODEL_GET', 'MODEL_DISCARD', 'MODEL_DELETE',
    'PRJ_CREATE', 'PRJ_LIST', 'PRJ_GET', 'PRJ_UPDATE', 'PRJ_DELETE', 
    'PRJ_PARTICIPANTS', 'PRJ_ARCHIVE', 'PRJ_ADD_INST', 'PRJ_ADD_NODE',
    'PRJ_JOB_LIST', 'PRJ_JOB_GET', 'PRJ_JOB_STOP', 'PRJ_TASK_LOGS', 'PRJ_TASK_OUTPUT',
    'SCHEDULED_ID', 'SCHEDULED_CREATE', 'SCHEDULED_PAGE', 'SCHEDULED_OFFLINE',
    'SERV_CREATE', 'SERV_DELETE', 'MODEL_SERVING_DETAIL', 'MODEL_SERVING_DELETE',
    'MODEL_SERVING_DISCARD', 'GRAPH_NODE_OUTPUT'
);

UPDATE sys_resource SET parent_id = 'MENU_RESULT_MANAGER' 
WHERE resource_code IN (
    'GRAPH_NODE_OUTPUT', 'PRJ_TASK_OUTPUT', 'PSI_DOWNLOAD_RESULT', 'FI_JOB_RESULT_DOWNLOAD',
    'NODE_RESULT_LIST', 'NODE_RESULT_DETAIL', 'DATA_DOWNLOAD', 'NODE_RESULT_DELETE'
);

-- PSI APIs under MENU_PSI
UPDATE sys_resource SET parent_id = 'MENU_PSI' 
WHERE resource_code IN (
    'PSI_JOB_CREATE', 'PSI_JOB_START', 'PSI_JOB_LIST', 'PSI_JOB_STATUS',
    'PSI_JOB_CANCEL', 'PSI_JOB_STOP', 'PSI_JOB_RESTART', 'PSI_JOB_DELETE',
    'PSI_JOB_LOGS', 'PSI_JOB_DETAIL_LOGS', 'PSI_JOB_RERUN'
);

-- Federated Prediction APIs under MENU_FEDERATED_PREDICTION
UPDATE sys_resource SET parent_id = 'MENU_FEDERATED_PREDICTION' 
WHERE resource_code IN (
    'FI_JOB_CREATE', 'FI_JOB_LIST', 'FI_JOB_STATUS', 'FI_JOB_DELETE',
    'FI_JOB_CANCEL', 'FI_JOB_LOGS', 'FI_JOB_DETAIL_LOGS', 'FI_JOB_RESTART', 'FI_JOB_RERUN', 'FI_JOB_STOP'
);

-- User Management APIs under MENU_USER_MANAGEMENT
UPDATE sys_resource SET parent_id = 'MENU_USER_MANAGEMENT' 
WHERE resource_code IN (
    'NODE_USER_RESET_PWD', 'NODE_USER_CREATE', 'NODE_USER_DELETE', 'NODE_USER_LIST_BY_NODE',
    'NODE_USER_NODE_LIST', 'NODE_USER_REMOTE_NODE_LIST', 'NODE_USER_OTHER_NODE_BASE_INFO_LIST',
    'USER_CREATE', 'USER_GET', 'USER_DELETE', 'USER_UPDATE_PWD',
    'REMOTE_USER_RESET_PWD', 'REMOTE_USER_CREATE', 'REMOTE_USER_LIST_BY_NODE'
);

-- Message Center APIs under MENU_MESSAGE_CENTER
UPDATE sys_resource SET parent_id = 'MENU_MESSAGE_CENTER' 
WHERE resource_code IN (
    'MESSAGE_LIST', 'MESSAGE_DETAIL', 'MESSAGE_REPLY', 'MESSAGE_PENDING', 'MESSAGE_JOB_DETAIL',
    'APPROVAL_CREATE', 'APPROVAL_STATUS'
);

-- Basic and System APIs under MENU_HOME
UPDATE sys_resource SET parent_id = 'MENU_HOME' 
WHERE resource_code IN (
    'AUTH_LOGIN', 'AUTH_LOGOUT', 'INDEX',
    'COMPONENT_VERSION_LIST', 'SYSTEM_METRICS_HISTORY'
);

UPDATE sys_resource SET parent_id = 'MENU_LOG_CENTER' 
WHERE resource_code IN (
    'LOG_ADMIN', 'LOG_SYSTEM'
);

UPDATE sys_resource SET parent_id = 'MENU_PRIVACY_COMPUTING' 
WHERE resource_code IN (
    'PRIVACY_COMPUTING_TASK_LIST', 'PRIVACY_COMPUTING_TASK_DETAIL'
);

UPDATE sys_resource SET parent_id = 'MENU_DATA_SOURCE' 
WHERE resource_code IN (
    'DATA_SOURCE_CREATE', 'DATA_SOURCE_DELETE', 'DATA_SOURCE_LIST', 'DATA_SOURCE_DETAIL', 'DATA_SOURCE_NODES'
);

-- 数据管理员权限
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(201,'DATA_ADMIN','ENV_GET','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(202,'DATA_ADMIN','GRAPH_COMM_BATH','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(203,'DATA_ADMIN','USER_UPDATE_PWD','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(204,'DATA_ADMIN','MENU_DATA_MANAGEMENT','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(205,'DATA_ADMIN','MESSAGE_PENDING','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(206,'DATA_ADMIN','MENU_MESSAGE_CENTER','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(207,'DATA_ADMIN','MENU_RESULT_MANAGER','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(208,'DATA_ADMIN','MENU_HOME','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(209,'DATA_ADMIN','NODE_GET','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(210,'DATA_ADMIN','NODE_ROUTE_PAGE','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(211,'DATA_ADMIN','MENU_DATA_SOURCE','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(212,'DATA_ADMIN','PRIVACY_COMPUTING_TASK_DETAIL','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(213,'DATA_ADMIN','PSI_JOB_LOGS','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(214,'DATA_ADMIN','FI_JOB_LOGS','2024-03-22 08:07:37','2024-03-22 08:07:37');

-- MODELING_ENGINEER 建模工程师权限配置 - 具备所有项目和job相关权限
-- 基础权限
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(401,'MODELING_ENGINEER','MENU_HOME','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(402,'MODELING_ENGINEER','ENV_GET','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(403,'MODELING_ENGINEER','USER_GET','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(404,'MODELING_ENGINEER','USER_UPDATE_PWD','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(405,'MODELING_ENGINEER','MENU_DATA_MANAGEMENT','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(406,'MODELING_ENGINEER','MENU_PROJECT_CENTER','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(407,'MODELING_ENGINEER','MESSAGE_PENDING','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(408,'MODELING_ENGINEER','MENU_RESULT_MANAGER','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(409,'MODELING_ENGINEER','NODE_GET','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(410,'MODELING_ENGINEER','MENU_MESSAGE_CENTER','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(411,'MODELING_ENGINEER','APPROVAL_CREATE','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(412,'MODELING_ENGINEER','MENU_PRIVACY_COMPUTING','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(413,'MODELING_ENGINEER','PRIVACY_COMPUTING_TASK_LIST','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(414,'MODELING_ENGINEER','PRIVACY_COMPUTING_TASK_DETAIL','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(415,'MODELING_ENGINEER','NODE_ROUTE_PAGE','2024-03-22 08:07:37','2024-03-22 08:07:37');
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(416,'MODELING_ENGINEER','MENU_DATA_SOURCE','2024-03-22 08:07:37','2024-03-22 08:07:37');


-- INSTITUTION_ADMIN 机构管理员权限配置 - 拥有除创建删除同等级管理员外的所有权限
INSERT OR IGNORE INTO sys_role_resource_rel VALUES(800,'INSTITUTION_ADMIN','ALL_INTERFACE_RESOURCE_INSTITUTION','2024-03-22 08:07:37','2024-03-22 08:07:37');
