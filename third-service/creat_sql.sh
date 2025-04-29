#!/bin/bash

# 设置数据库相关信息
DB_HOST="${MYSQL_HOST:-localhost}" # 从环境变量获取，否则使用默认值
DB_USER="${MYSQL_USER:-root}"        # 替换为你的 MySQL 用户名
DB_PASSWORD="${MYSQL_PASSWORD:-Bjdx@123}" # 替换为你的 MySQL 密码
DB_NAME="${MYSQL_DATABASE:-logs}"      # 替换为你的数据库名

# --- AdminLog 表结构 ---
ADMINLOG_SQL="
CREATE TABLE IF NOT EXISTS adminlog (
    id INT AUTO_INCREMENT PRIMARY KEY,
    timestamp TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),  -- 精确到毫秒
    thread VARCHAR(255) NOT NULL,
    level VARCHAR(10) NOT NULL,
    logger VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    userId VARCHAR(255) NOT NULL,  -- 根据 proto 定义，保持 VARCHAR
    operation_type VARCHAR(20) NOT NULL,
    result_status VARCHAR(10) NOT NULL,
    client_ip VARCHAR(45) NOT NULL,
    module VARCHAR(50) NOT NULL,
    request_path VARCHAR(255) NOT NULL,
    request_params TEXT,
    response_data TEXT,
    session_id VARCHAR(255),
    INDEX idx_timestamp (timestamp),
    INDEX idx_userid (userId),
    INDEX idx_operation (operation_type),
    INDEX idx_module (module),
    INDEX idx_client_ip (client_ip)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
"

# --- SysLog 表结构 ---
SYSLOG_SQL="
CREATE TABLE IF NOT EXISTS syslog (
    id INT AUTO_INCREMENT PRIMARY KEY,
    timestamp TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),  -- 微秒级时间戳
    thread VARCHAR(255) NOT NULL,
    level ENUM('DEBUG','INFO','WARN','ERROR') NOT NULL,  -- 标准化日志级别
    logger VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    userId VARCHAR(255) NOT NULL DEFAULT 'SYSTEM',  -- 默认值标识系统级日志
    event_type VARCHAR(30) NOT NULL,                -- 新增：事件分类
    error_code VARCHAR(50) DEFAULT '',              -- 新增：错误编码, 允许空
    client_ip VARCHAR(45) DEFAULT '',               -- 新增：客户端IP, 允许空
    request_path VARCHAR(255) DEFAULT '',           -- 新增：请求路径, 允许空
    stack_trace TEXT,                               -- 新增：异常堆栈
    service_name VARCHAR(100) DEFAULT '',           -- 新增：服务标识
    host_info VARCHAR(100)  DEFAULT '',             -- 新增：主机信息
    trace_id VARCHAR(36) DEFAULT NULL,              -- 新增：链路追踪ID
    resource_usage JSON DEFAULT NULL,               -- 新增：资源消耗
    INDEX idx_timestamp (timestamp),
    INDEX idx_level (level),
    INDEX idx_service (service_name),
    INDEX idx_error_code (error_code),
    INDEX idx_event_type (event_type),
    INDEX idx_trace_id (trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
"

# --- 其他日志表 (如果还需要) ---
# ... (securitylog, auditlog 的 CREATE TABLE 语句) ...
SECURITYLOG_SQL="
CREATE TABLE IF NOT EXISTS securitylog (
    id INT AUTO_INCREMENT PRIMARY KEY,
    timestamp VARCHAR(255) NOT NULL,
    thread VARCHAR(255) NOT NULL,
    level VARCHAR(10) NOT NULL,
    logger VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    userId VARCHAR(255) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
"

AUDITLOG_SQL="
CREATE TABLE IF NOT EXISTS auditlog (
    id INT AUTO_INCREMENT PRIMARY KEY,
    timestamp VARCHAR(255) NOT NULL,
    thread VARCHAR(255) NOT NULL,
    level VARCHAR(10) NOT NULL,
    logger VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    userId VARCHAR(255) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
"


# 执行 SQL 脚本
echo "Creating/Updating log tables in MySQL database '$DB_NAME' on host '$DB_HOST'..."

# 使用 mysql 命令行客户端执行 SQL 语句
echo "Executing AdminLog schema..."
mysql -h "$DB_HOST" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" -e "$ADMINLOG_SQL"
if [ $? -ne 0 ]; then echo "Error applying AdminLog schema."; exit 1; fi

echo "Executing SysLog schema..."
mysql -h "$DB_HOST" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" -e "$SYSLOG_SQL"
if [ $? -ne 0 ]; then echo "Error applying SysLog schema."; exit 1; fi

echo "Executing SecurityLog schema..."
mysql -h "$DB_HOST" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" -e "$SECURITYLOG_SQL"
if [ $? -ne 0 ]; then echo "Error applying SecurityLog schema."; exit 1; fi

echo "Executing AuditLog schema..."
mysql -h "$DB_HOST" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME" -e "$AUDITLOG_SQL"
if [ $? -ne 0 ]; then echo "Error applying AuditLog schema."; exit 1; fi


echo "Log tables created/updated successfully."


