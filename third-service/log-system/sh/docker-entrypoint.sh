#!/bin/sh
# 日志系统容器启动脚本

# 启用错误检测但不启用调试输出
set -e

echo "=== 日志系统启动脚本开始执行 ==="

# 目录定义
CONFIG_DIR="/etc/log-system"
MIGRATION_DIR="$CONFIG_DIR/db/migration"
BINARY="/usr/local/bin/log-system"
CONFIG_FILE="$CONFIG_DIR/log-system.yaml"
INIT_FLAG_FILE="/tmp/.log_system_initialized"

# 检查并确保迁移文件目录存在
mkdir -p $MIGRATION_DIR
echo "确保迁移目录 $MIGRATION_DIR 存在"

# 显示当前工作目录
echo "当前工作目录: $(pwd)"
echo "检查迁移文件是否存在..."

# 检查迁移文件是否存在，如不存在则创建
if [ ! -f "$MIGRATION_DIR/V1__create_partition_log_tables.sql" ]; then
  echo "警告: 在 $MIGRATION_DIR 中找不到SQL迁移文件，将创建默认SQL文件"
  
  # 创建分区表SQL文件
  cat > $MIGRATION_DIR/V1__create_partition_log_tables.sql << 'EOL'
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

  echo "已创建SQL迁移文件"
else
  echo "迁移文件已存在"
  
  # 检查SQL文件中是否包含DELIMITER语法
  if grep -q "DELIMITER" "$MIGRATION_DIR"/*.sql 2>/dev/null; then
    echo "警告: 发现SQL文件中包含DELIMITER语法，可能会导致初始化失败"
    echo "正在尝试修复SQL文件..."
    
    # 修复SQL文件
    for sqlfile in "$MIGRATION_DIR"/*.sql; do
      # 创建临时文件
      tmpfile=$(mktemp)
      
      # 过滤掉DELIMITER语句和存储过程相关语句
      sed '/DELIMITER/d;/END;/d' "$sqlfile" > "$tmpfile"
      
      # 替换原文件
      mv "$tmpfile" "$sqlfile"
      
      echo "已修复文件: $sqlfile"
    done
  fi

  # 检查是否仍存在旧的表结构
  if grep -q "syslog_core\|syslog_ext" "$MIGRATION_DIR"/*.sql 2>/dev/null; then
    echo "警告: 发现SQL文件中包含旧的表结构定义(syslog_core/syslog_ext)"
    echo "这可能导致初始化失败，建议重新构建镜像!"
    
    # 是否需要尝试应急修复
    if [ "$AUTO_FIX_SQL" = "true" ]; then
      echo "尝试应急修复SQL文件..."
      for sqlfile in "$MIGRATION_DIR"/*.sql; do
        if grep -q "syslog_core" "$sqlfile"; then
          # 备份原文件
          cp "$sqlfile" "${sqlfile}.bak"
          # 替换表名
          sed -i 's/syslog_core/syslog/g' "$sqlfile"
          sed -i 's/syslog_ext/syslog_old/g' "$sqlfile"
          echo "已修复文件: $sqlfile (旧表结构重命名)"
        fi
      done
    fi
  fi
fi

# 验证SQL文件
echo "检查迁移文件是否就位:"
ls -la $MIGRATION_DIR

# 判断是否需要初始化数据库
if [ ! -f "$INIT_FLAG_FILE" ]; then
  echo "首次启动，执行一次性初始化..."
  
  # 运行初始化模式
  $BINARY -f $CONFIG_FILE -entrypoint init
  
  # 创建标记文件以避免再次初始化
  touch $INIT_FLAG_FILE
  
  echo "初始化完成"
else
  echo "检测到已初始化标记，跳过初始化步骤"
fi

# 选择正确的配置文件
if [ -n "$MYSQL_HOST" ]; then
  echo "使用环境变量中的MySQL配置: $MYSQL_HOST"
  # 可以在这里动态生成配置文件
fi

# 最终确认所有文件准备妥当
echo "=== 环境准备完成，启动日志系统 ==="
echo "配置文件位置: $CONFIG_FILE"
echo "迁移文件目录: $MIGRATION_DIR"

# 以服务模式启动
exec $BINARY -f $CONFIG_FILE -entrypoint grpc