-- 系统日志表重构 - 使用分区表代替手动分表
-- 注意：MySQL分区表要求分区键必须是主键的一部分
-- 例如：如果使用TO_DAYS(log_time)作为分区键，则log_time必须包含在主键中
-- 正确设置: PRIMARY KEY (id, log_time)

-- 日志系统表结构 - 单表设计，使用分区表
-- 注意：MySQL分区表要求分区键必须是主键的一部分

-- 1. 创建系统日志表（合并core和ext表）
CREATE TABLE IF NOT EXISTS syslog (
    id BIGINT AUTO_INCREMENT,
    log_time DATETIME(6) NOT NULL COMMENT '精确到毫秒的时间',
    level ENUM('DEBUG','INFO','WARN','ERROR') NOT NULL COMMENT '日志级别',
    thread VARCHAR(100) NOT NULL COMMENT '线程名称',
    logger VARCHAR(200) NOT NULL COMMENT '日志记录器',
    message TEXT NOT NULL COMMENT '日志消息',
    userId VARCHAR(100) NOT NULL DEFAULT 'SYSTEM' COMMENT '用户ID',
    event_type VARCHAR(50) NOT NULL COMMENT '事件类型',
    error_code VARCHAR(100) DEFAULT NULL COMMENT '错误代码',
    service_name VARCHAR(100) DEFAULT NULL COMMENT '服务名称',
    trace_id VARCHAR(100) DEFAULT NULL COMMENT '链路追踪ID',
    client_ip VARCHAR(50) DEFAULT NULL COMMENT '客户端IP',
    request_path VARCHAR(255) DEFAULT NULL COMMENT '请求路径',
    stack_trace TEXT DEFAULT NULL COMMENT '堆栈信息',
    host_info VARCHAR(100) DEFAULT NULL COMMENT '主机信息',
    resource_usage JSON DEFAULT NULL COMMENT '资源使用情况',
    tenant_id VARCHAR(100) NOT NULL DEFAULT 'default' COMMENT '租户标识',
    PRIMARY KEY (id, log_time),
    KEY idx_time_service_level (log_time, service_name, level),
    KEY idx_time_user_level (log_time, userId, level),
    KEY idx_time_event (log_time, event_type),
    KEY idx_trace (trace_id, log_time),
    KEY idx_error (error_code, log_time),
    KEY idx_time_logger (log_time, logger(50)),
    KEY idx_client_ip (client_ip),
    KEY idx_host_info (host_info),
    KEY idx_request_path (request_path(100)),
    KEY idx_tenant_time (tenant_id, log_time),
    KEY idx_tenant_service (tenant_id, service_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
PARTITION BY RANGE (TO_DAYS(log_time)) (
    PARTITION p_history VALUES LESS THAN (TO_DAYS('2024-05-01')),
    PARTITION p_202405 VALUES LESS THAN (TO_DAYS('2024-06-01')),
    PARTITION p_202406 VALUES LESS THAN (TO_DAYS('2024-07-01')),
    PARTITION p_202407 VALUES LESS THAN (TO_DAYS('2024-08-01')),
    PARTITION p_202408 VALUES LESS THAN (TO_DAYS('2024-09-01')),
    PARTITION p_202409 VALUES LESS THAN (TO_DAYS('2024-10-01')),
    PARTITION p_202410 VALUES LESS THAN (TO_DAYS('2024-11-01')),
    PARTITION p_202411 VALUES LESS THAN (TO_DAYS('2024-12-01')),
    PARTITION p_202412 VALUES LESS THAN (TO_DAYS('2025-01-01')),
    PARTITION p_future VALUES LESS THAN MAXVALUE
);

-- 添加JSON虚拟列方便查询
ALTER TABLE syslog 
ADD COLUMN cpu_usage DECIMAL(10,2) GENERATED ALWAYS AS (JSON_UNQUOTE(resource_usage->'$.cpu')) VIRTUAL, 
ADD COLUMN memory_usage DECIMAL(10,2) GENERATED ALWAYS AS (JSON_UNQUOTE(resource_usage->'$.memory')) VIRTUAL,
ADD INDEX idx_cpu (cpu_usage),
ADD INDEX idx_memory (memory_usage);

-- 2. 创建管理日志表（合并core和ext表）
CREATE TABLE IF NOT EXISTS adminlog (
    id BIGINT AUTO_INCREMENT,
    log_time DATETIME(6) NOT NULL COMMENT '精确到毫秒的时间',
    thread VARCHAR(100) NOT NULL COMMENT '线程名称',
    level VARCHAR(20) NOT NULL COMMENT '日志级别',
    logger VARCHAR(200) NOT NULL COMMENT '日志记录器',
    message TEXT NOT NULL COMMENT '日志消息',
    userId VARCHAR(100) NOT NULL COMMENT '用户ID',
    operation_type VARCHAR(50) NOT NULL COMMENT '操作类型',
    result_status VARCHAR(20) NOT NULL COMMENT '结果状态',
    client_ip VARCHAR(50) NOT NULL COMMENT '客户端IP',
    module VARCHAR(50) NOT NULL COMMENT '模块名称',
    request_path VARCHAR(255) NOT NULL COMMENT '请求路径',
    request_params TEXT DEFAULT NULL COMMENT '请求参数',
    response_data TEXT DEFAULT NULL COMMENT '响应数据',
    session_id VARCHAR(100) DEFAULT NULL COMMENT '会话ID',
    tenant_id VARCHAR(100) NOT NULL DEFAULT 'default' COMMENT '租户标识',
    PRIMARY KEY (id, log_time),
    INDEX idx_time_module (log_time, module),
    INDEX idx_time_user_operation (log_time, userId, operation_type),
    INDEX idx_time_status (log_time, result_status),
    INDEX idx_time_client_ip (log_time, client_ip),
    INDEX idx_log_time (log_time),
    INDEX idx_user_id (userId),
    INDEX idx_operation_type (operation_type),
    INDEX idx_result_status (result_status),
    INDEX idx_module (module),
    INDEX idx_session_id (session_id),
    INDEX idx_admin_tenant_time (tenant_id, log_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
PARTITION BY RANGE (TO_DAYS(log_time)) (
    PARTITION p_history VALUES LESS THAN (TO_DAYS('2024-05-01')),
    PARTITION p_202405 VALUES LESS THAN (TO_DAYS('2024-06-01')),
    PARTITION p_202406 VALUES LESS THAN (TO_DAYS('2024-07-01')),
    PARTITION p_202407 VALUES LESS THAN (TO_DAYS('2024-08-01')),
    PARTITION p_202408 VALUES LESS THAN (TO_DAYS('2024-09-01')),
    PARTITION p_202409 VALUES LESS THAN (TO_DAYS('2024-10-01')),
    PARTITION p_202410 VALUES LESS THAN (TO_DAYS('2024-11-01')),
    PARTITION p_202411 VALUES LESS THAN (TO_DAYS('2024-12-01')),
    PARTITION p_202412 VALUES LESS THAN (TO_DAYS('2025-01-01')),
    PARTITION p_future VALUES LESS THAN MAXVALUE
);
