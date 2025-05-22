#!/bin/bash
# 修复生产环境中的log-system容器脚本

set -e

CONTAINER_NAME="log-system"
MIGRATION_DIR="/etc/log-system/db/migration"

echo "===== 开始修复 $CONTAINER_NAME 容器 ====="

# 检查容器是否存在
if ! docker ps -a | grep -q $CONTAINER_NAME; then
  echo "错误: 容器 $CONTAINER_NAME 不存在!"
  exit 1
fi

# 创建临时目录
TEMP_DIR=$(mktemp -d)
echo "创建临时目录: $TEMP_DIR"

# 复制SQL文件
echo "从容器中提取SQL文件..."
docker cp $CONTAINER_NAME:$MIGRATION_DIR $TEMP_DIR/migration

# 备份
echo "备份原始SQL文件..."
mkdir -p $TEMP_DIR/backup
cp $TEMP_DIR/migration/*.sql $TEMP_DIR/backup/

# 修复V1文件 - 如果包含旧表结构
echo "检查V1文件是否包含旧表结构..."
V1_FILE=$(find $TEMP_DIR/migration -name "V1*.sql")
if grep -q "syslog_core" $V1_FILE; then
  echo "V1文件包含旧表结构，正在替换..."
  cat > $V1_FILE << 'EOL'
-- 日志系统表结构 - 单表设计，使用分区表
-- 注意：MySQL分区表要求分区键必须是主键的一部分

-- 1. 创建系统日志表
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
    PRIMARY KEY (id, log_time),
    KEY idx_time_service_level (log_time, service_name, level),
    KEY idx_time_user_level (log_time, userId, level),
    KEY idx_time_event (log_time, event_type),
    KEY idx_trace (trace_id, log_time),
    KEY idx_error (error_code, log_time),
    KEY idx_time_logger (log_time, logger(50)),
    KEY idx_client_ip (client_ip),
    KEY idx_host_info (host_info),
    KEY idx_request_path (request_path(100))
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
ADD COLUMN IF NOT EXISTS cpu_usage DECIMAL(10,2) GENERATED ALWAYS AS (JSON_UNQUOTE(resource_usage->'$.cpu')) VIRTUAL, 
ADD COLUMN IF NOT EXISTS memory_usage DECIMAL(10,2) GENERATED ALWAYS AS (JSON_UNQUOTE(resource_usage->'$.memory')) VIRTUAL,
ADD INDEX IF NOT EXISTS idx_cpu (cpu_usage),
ADD INDEX IF NOT EXISTS idx_memory (memory_usage);

-- 2. 创建管理日志表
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
    INDEX idx_session_id (session_id)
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
EOL
  echo "V1文件替换完成"
fi

# 检查V2文件 - 如果存在则删除
echo "检查是否存在V2文件..."
V2_FILE=$(find $TEMP_DIR/migration -name "V2*.sql" 2>/dev/null || true)
if [ -n "$V2_FILE" ]; then
  echo "发现V2文件，正在删除: $V2_FILE"
  rm -f $V2_FILE
fi

# 修复V3文件 - 删除DELIMITER语法
echo "检查V3文件是否包含DELIMITER语法..."
V3_FILE=$(find $TEMP_DIR/migration -name "V3*.sql" 2>/dev/null || true)
if [ -n "$V3_FILE" ]; then
  if grep -q "DELIMITER" $V3_FILE; then
    echo "V3文件包含DELIMITER语法，正在替换..."
    sed -i '/DELIMITER/d' $V3_FILE
    sed -i '/END;/d' $V3_FILE
    echo "V3文件修复完成"
  fi
fi

# 复制修复后的文件回容器
echo "将修复后的SQL文件复制回容器..."
docker cp $TEMP_DIR/migration/. $CONTAINER_NAME:$MIGRATION_DIR

# 清理初始化标记文件（可选）
echo "删除初始化标记文件，以便下次启动重新初始化..."
docker exec $CONTAINER_NAME rm -f /tmp/.log_system_initialized

# 重启容器
echo "重启容器以应用修复..."
docker restart $CONTAINER_NAME

# 清理临时文件
echo "清理临时文件..."
rm -rf $TEMP_DIR

echo "===== 修复完成! ====="
echo "请查看容器日志以确认修复是否成功:"
echo "docker logs $CONTAINER_NAME" 