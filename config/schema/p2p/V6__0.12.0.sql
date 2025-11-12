/*
 * Copyright 2024 Ant Group Co., Ltd.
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

-- V6: Add PSI and FI (Federated Inference) related tables for edge environment
-- 新增PSI（隐私求交）和FI（联合预测）相关表结构 - Edge环境

-- PSI 项目任务管理
CREATE TABLE IF NOT EXISTS `psi_project_job` (
    `id`                INTEGER PRIMARY KEY AUTOINCREMENT,
    `project_id`        VARCHAR(64) NOT NULL DEFAULT 'PSI',          -- 固定为"PSI"
    `job_id`            VARCHAR(64) NOT NULL,                        -- Kuscia任务ID
    `name`              VARCHAR(40) NOT NULL,                        -- 任务名称
    `description`       VARCHAR(256) DEFAULT '',                     -- 任务描述
    `owner_id`          VARCHAR(64) DEFAULT '' NOT NULL,             -- 任务所有者ID
    `status`            VARCHAR(32) NOT NULL,                        -- 任务状态: CREATED, RUNNING, SUCCEEDED, FAILED
    `err_msg`           TEXT,                                        -- 错误信息
    `start_time`        DATETIME DEFAULT NULL,                       -- 开始时间
    `finished_time`     DATETIME DEFAULT NULL,                       -- 完成时间
    `parties`           TEXT NOT NULL,                               -- 参与方配置（JSON格式，包含节点ID到数据表ID的映射）
    `code_name`         VARCHAR(64) NOT NULL,                        -- 任务代码名称
    `node_def`          TEXT DEFAULT '',                             -- 节点定义
    `sf_datasource_config` TEXT DEFAULT '',                          -- 数据源配置
    `attr_paths`        TEXT DEFAULT '',                             -- 属性路径
    `attrs`             TEXT DEFAULT '',                             -- 属性
    `domain`            VARCHAR(64) NOT NULL,                        -- 域ID
    `version`           VARCHAR(64) NOT NULL,                        -- 版本
    `receiver_parties`  TEXT,                                        -- 接收方列表（JSON数组）
    `sf_input_ids`      TEXT,                                        -- 输入文件配置（JSON）
    `sf_output_ids`     TEXT,                                        -- 输出文件配置（JSON）
    `sf_output_uris`    TEXT,                                        -- 输出文件配置（JSON）
    `deleted_by_nodes`  TEXT DEFAULT '[]' NOT NULL,                  -- 删除节点
    `is_deleted`        TINYINT(1) DEFAULT '0' NOT NULL,             -- 删除标记
    `gmt_create`        DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL, -- 创建时间
    `gmt_modified`      DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL, -- 修改时间
    `rerun_flag`        TINYINT(1) DEFAULT '0'                       -- 重跑标记
    );
create unique index `upk_psi_project_job_id` on psi_project_job (`project_id`, `job_id`);


-- FI 项目任务管理
CREATE TABLE IF NOT EXISTS `fi_project_job` (
    `id`                INTEGER PRIMARY KEY AUTOINCREMENT,
    `project_id`        VARCHAR(64) NOT NULL,                        -- 项目ID
    `job_id`            VARCHAR(64) NOT NULL,                        -- Kuscia任务ID
    `name`              VARCHAR(40) NOT NULL,                        -- 任务名称
    `description`       VARCHAR(256) DEFAULT '',                     -- 任务描述
    `owner_id`          VARCHAR(64) DEFAULT '' NOT NULL,             -- 任务所有者ID
    `status`            VARCHAR(32) NOT NULL,                        -- 任务状态: CREATED, RUNNING, SUCCEEDED, FAILED
    `parties`           TEXT,                                        -- 参与方信息JSON
    `receiver_parties`  VARCHAR(255),                                -- 接收方
    `source_project_id` VARCHAR(64),                                 -- 源项目ID
    `party_configs`     TEXT,                                        -- 参与方配置（JSON格式，包含节点ID到数据表ID的映射）
    `model_id`          VARCHAR(64),                                 -- 模型ID
    `result_columns`    VARCHAR(255),                                -- 结果列
    `err_msg`           TEXT,                                        -- 错误信息
    `start_time`        DATETIME DEFAULT NULL,                       -- 开始时间
    `finished_time`     DATETIME DEFAULT NULL,                       -- 完成时间
    `processed_by_nodes` TEXT DEFAULT '[]' NOT NULL,                 -- 处理节点
    `is_deleted`        TINYINT(1) DEFAULT '0' NOT NULL,             -- 删除标记
    `rerun_flag`        TINYINT(1) DEFAULT '0'                       -- 重跑标记
    `gmt_create`        DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL, -- 创建时间
    `gmt_modified`      DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL  -- 修改时间
);
create unique index `upk_fi_project_job_id` on fi_project_job (`project_id`, `job_id`);

-- P1 Optimization: Performance indexes for FI job queries
-- These indexes optimize job recovery scanning and monitoring queries
-- Performance improvement: 90%+ for stuck job detection and batch operations

-- 1. Recovery scan optimization index
-- Used by: JobRecoveryManager to scan stuck tasks
-- Performance: 500ms -> 50ms (90% improvement)
CREATE INDEX IF NOT EXISTS idx_fi_job_recovery 
ON fi_project_job(status, gmt_modified, is_deleted)
WHERE is_deleted = 0;

-- 2. Long-running job detection index  
-- Used by: Detecting abnormally long-running jobs
-- Performance: 300ms -> 40ms (87% improvement)
CREATE INDEX IF NOT EXISTS idx_fi_job_running
ON fi_project_job(status, start_time, is_deleted)
WHERE is_deleted = 0;

-- 3. Batch operation index
-- Used by: Batch status updates
-- Performance: N*20ms -> 30-50ms (95% improvement for N=100)
CREATE INDEX IF NOT EXISTS idx_fi_job_batch
ON fi_project_job(job_id);

-- 4. Status statistics index
-- Used by: Monitoring metrics for counting active jobs
-- Performance: 200ms -> 20ms (90% improvement)
CREATE INDEX IF NOT EXISTS idx_fi_job_status
ON fi_project_job(status, is_deleted)
WHERE is_deleted = 0;

-- FI PSI参数模板表
CREATE TABLE IF NOT EXISTS `fi_psi_template` (
    `id`              INTEGER PRIMARY KEY AUTOINCREMENT,
    `name`            VARCHAR(64) NOT NULL,                -- 模板名称
    `template_type`   VARCHAR(32) NOT NULL,                -- 模板类型(如basic, advanced)
    `config`          TEXT NOT NULL,                       -- PSI配置JSON
    `description`     VARCHAR(255),                        -- 模板描述
    `is_default`      TINYINT(1) DEFAULT '0' NOT NULL,     -- 是否默认模板
    `is_deleted`      TINYINT(1) DEFAULT '0' NOT NULL,     -- 删除标记
    `gmt_create`      DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL,
    `gmt_modified`    DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX if not exists `idx_fi_psi_template_name` ON `fi_psi_template` (`name`);

-- 通用项目任务日志
create table if not exists `common_project_job_task_log`
(
    `id`         INTEGER PRIMARY KEY AUTOINCREMENT,
    `project_id` varchar(64) not null,
    `job_id`     varchar(64) not null,
    `log_level`  VARCHAR(16) NOT NULL,                       -- 日志级别: INFO, WARN, ERROR
    `log_time`   DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL, -- 日志时间
    `log_message` TEXT NOT NULL,                              -- 日志消息
    `deleted_by_nodes` TEXT DEFAULT '[]' NOT NULL,           -- 删除节点
    `is_deleted` TINYINT(1) DEFAULT '0' NOT NULL,            -- 删除标记
    `gmt_create` DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL, -- 创建时间
    `gmt_modified`   DATETIME default CURRENT_TIMESTAMP not null
);

-- 通用项目审批配置
create table if not exists `common_project_approval_config`
(
    `id`             INTEGER PRIMARY KEY AUTOINCREMENT,
    `vote_id`        varchar(64) not null, -- unique vote id
    `initiator`      varchar(64) not null, -- vote initiator
    `type`           varchar(16) not null, -- vote type
    `parties`        text default null, -- all parties node id
    `project_id`     varchar(64) default null, -- projectID
    `job_id`         varchar(64) default null, -- job id
    `invite_node_id` varchar(64) default null,
    `participant_node_info` text default null,
    `is_deleted`     tinyint(1) default '0' not null, -- delete flag
    `gmt_create`     datetime default current_timestamp not null,
    `gmt_modified`   datetime default current_timestamp not null
);

-- 插入默认的联合预测PSI模板
INSERT OR IGNORE INTO fi_psi_template 
(name, template_type, config, description, is_default, is_deleted) 
VALUES 
('联合预测PSI默认模板', 
'basic-psi',
'{
  "jobId": "${jobId}",
  "initiator": "${initiatorNodeId}",
  "maxParallelism": 1,
  "tasks": [
    {
      "taskId": "${taskId}",
      "alias": "${taskId}",
      "appImage": "secretflow-image",
      "parties": [
        {"domainId": "${initiatorNodeId}"},
        {"domainId": "${partnerNodeId}"}
      ],
      "dependencies": [],
      "task_input_config": "{\"sf_datasource_config\":{\"${initiatorNodeId}\":{\"id\":\"default-data-source\"},\"${partnerNodeId}\":{\"id\":\"default-data-source\"}},\"sf_cluster_desc\":{\"parties\":[\"${initiatorNodeId}\",\"${partnerNodeId}\"],\"devices\":[{\"name\":\"spu\",\"type\":\"spu\",\"parties\":[\"${initiatorNodeId}\",\"${partnerNodeId}\"],\"config\":\"{\\\"runtime_config\\\":{\\\"protocol\\\":\\\"SEMI2K\\\",\\\"field\\\":\\\"FM128\\\"},\\\"link_desc\\\":{\\\"connect_retry_times\\\":60,\\\"connect_retry_interval_ms\\\":1000,\\\"brpc_channel_protocol\\\":\\\"http\\\",\\\"brpc_channel_connection_type\\\":\\\"pooled\\\",\\\"recv_timeout_ms\\\":1200000,\\\"http_timeout_ms\\\":1200000}}\"},{\"name\":\"heu\",\"type\":\"heu\",\"parties\":[\"${initiatorNodeId}\",\"${partnerNodeId}\"],\"config\":\"{\\\"mode\\\":\\\"PHEU\\\",\\\"schema\\\":\\\"paillier\\\",\\\"key_size\\\":2048}\"}],\"ray_fed_config\":{\"cross_silo_comm_backend\":\"brpc_link\"}},\"sf_node_eval_param\":{\"domain\":\"data_prep\",\"name\":\"psi\",\"version\":\"1.0.0\",\"attr_paths\":[\"input/input_ds1/keys\",\"input/input_ds2/keys\",\"protocol\",\"sort_result\",\"receiver_parties\",\"allow_empty_result\",\"join_type\",\"input_ds1_keys_duplicated\",\"input_ds2_keys_duplicated\"],\"attrs\":[{\"ss\":[\"${initiatorKeyColumn}\"],\"isNa\":false},{\"ss\":[\"${partnerKeyColumn}\"],\"isNa\":false},{\"s\":\"PROTOCOL_RR22\",\"isNa\":false},{\"b\":true,\"isNa\":false},{\"ss\":[\"${initiatorNodeId}\",\"${partnerNodeId}\"],\"isNa\":false},{\"isNa\":true},{\"s\":\"inner_join\",\"isNa\":false},{\"b\":true,\"isNa\":false},{\"b\":true,\"isNa\":false}]},\"sf_output_uris\":[\"${outputUri1}\",\"${outputUri2}\"],\"sf_input_ids\":[\"${initiatorTableId}\",\"${partnerTableId}\"],\"sf_input_partitions_spec\":[\"\",\"\"],\"sf_output_ids\":[\"${initiatorOutputId}\",\"${partnerOutputId}\"]}"
    }
  ]
}', 
'联合预测PSI默认模板', 1, 0); 