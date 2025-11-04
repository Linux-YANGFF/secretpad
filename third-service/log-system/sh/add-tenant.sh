#!/bin/bash
#
# Copyright 2024 Ant Group Co., Ltd.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

set -e

# 默认配置
TENANT_ID=""
MYSQL_PORT=""
MYSQL_PASSWORD="${MYSQL_PASSWORD:-Bjdx@123}"
MYSQL_DATABASE="${MYSQL_DATABASE:-logs}"
MYSQL_USER="${MYSQL_USER:-root}"
DATA_DIR_BASE="${DATA_DIR_BASE:-$HOME/mysql-data}"
NETWORK_NAME="${NETWORK_NAME:-kuscia-exchange}"

# 脚本目录
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# 颜色输出
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

function log() {
    echo -e "${GREEN}[INFO]${NC} $1"
}

function log_warn() {
    echo -e "${YELLOW}[WARN]${NC} $1"
}

function log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

function usage() {
    cat << EOF
Usage: $0 -t <tenant_id> [OPTIONS]

Add a new tenant to log-system (create MySQL instance and certificates)

OPTIONS:
    -t <tenant_id>   Tenant ID (required, e.g., alice, bob)
    -p <port>        MySQL port (auto-assigned if not specified)
    -P <password>    MySQL password (default: $MYSQL_PASSWORD)
    -d <dir>         MySQL data directory base (default: $DATA_DIR_BASE)
    -n <network>     Docker network name (default: $NETWORK_NAME)
    -h               Show this help

EXAMPLES:
    $0 -t alice                    # Add tenant alice
    $0 -t bob -p 3308              # Add tenant bob with specific port
    $0 -t charlie -P mypassword    # Add tenant charlie with custom password

STEPS:
    1. Create independent MySQL container for tenant
    2. Initialize database and tables
    3. Generate client certificates and token
    4. Update token configuration file

EOF
}

# 解析命令行参数
while getopts "t:p:P:d:n:h" opt; do
    case $opt in
        t) TENANT_ID=$OPTARG ;;
        p) MYSQL_PORT=$OPTARG ;;
        P) MYSQL_PASSWORD=$OPTARG ;;
        d) DATA_DIR_BASE=$OPTARG ;;
        n) NETWORK_NAME=$OPTARG ;;
        h) usage; exit 0 ;;
        \?) log_error "Invalid option: -$OPTARG"; usage; exit 1 ;;
    esac
done

# 验证必需参数
if [ -z "$TENANT_ID" ]; then
    log_error "Tenant ID is required!"
    usage
    exit 1
fi

# 验证租户ID格式
if ! [[ "$TENANT_ID" =~ ^[a-zA-Z0-9_-]+$ ]]; then
    log_error "Invalid tenant ID format: $TENANT_ID"
    exit 1
fi

log "开始添加租户: $TENANT_ID"

# 检查Docker网络是否存在
if ! docker network ls | grep -q "$NETWORK_NAME"; then
    log "创建Docker网络: $NETWORK_NAME"
    docker network create "$NETWORK_NAME"
fi

# 自动分配端口（如果未指定）
if [ -z "$MYSQL_PORT" ]; then
    log "自动分配MySQL端口..."
    START_PORT=3307
    MYSQL_PORT=$START_PORT
    while netstat -ln 2>/dev/null | grep -q ":$MYSQL_PORT " || \
          ss -ln 2>/dev/null | grep -q ":$MYSQL_PORT " || \
          docker ps --format "{{.Ports}}" | grep -q ":$MYSQL_PORT->"; do
        ((MYSQL_PORT++))
        if [ $MYSQL_PORT -gt 65535 ]; then
            log_error "无法找到可用端口"
            exit 1
        fi
    done
    log "分配MySQL端口: $MYSQL_PORT"
fi

# MySQL容器名称和数据目录
MYSQL_CONTAINER="${USER}-mysql-${TENANT_ID}"
MYSQL_DATA_DIR="$DATA_DIR_BASE-${TENANT_ID}"

# 检查容器是否已存在
if docker ps -a | grep -q "$MYSQL_CONTAINER"; then
    log_error "租户MySQL容器已存在: $MYSQL_CONTAINER"
    log_error "如需重新创建，请先运行: ./remove-tenant.sh -t $TENANT_ID"
    exit 1
fi

# 1. 创建MySQL容器
log "创建MySQL容器: $MYSQL_CONTAINER"
mkdir -p "$MYSQL_DATA_DIR"

docker run -d --name "$MYSQL_CONTAINER" \
    --network "$NETWORK_NAME" \
    --restart always \
    -v "$MYSQL_DATA_DIR:/var/lib/mysql" \
    -e MYSQL_ROOT_PASSWORD="$MYSQL_PASSWORD" \
    -e MYSQL_DATABASE="$MYSQL_DATABASE" \
    -e MYSQL_USER=app \
    -e MYSQL_PASSWORD="$MYSQL_PASSWORD" \
    -p "$MYSQL_PORT:3306" \
    mysql:8.0 \
    --character-set-server=utf8mb4 \
    --collation-server=utf8mb4_unicode_ci \
    --default-authentication-plugin=mysql_native_password

# 2. 等待MySQL就绪
log "等待MySQL就绪..."
MAX_ATTEMPTS=30
ATTEMPT=1
while [ $ATTEMPT -le $MAX_ATTEMPTS ]; do
    if docker exec "$MYSQL_CONTAINER" mysqladmin ping -h localhost -u root -p"$MYSQL_PASSWORD" --silent >/dev/null 2>&1; then
        log "MySQL已就绪"
        break
    fi
    log "等待MySQL启动... (尝试 $ATTEMPT/$MAX_ATTEMPTS)"
    sleep 2
    ((ATTEMPT++))
done

if [ $ATTEMPT -gt $MAX_ATTEMPTS ]; then
    log_error "MySQL启动超时"
    exit 1
fi

# 3. 初始化数据库表
log "初始化数据库表..."
MIGRATION_DIR="$SCRIPT_DIR/../db/migration"

if [ -d "$MIGRATION_DIR" ]; then
    for sql_file in "$MIGRATION_DIR"/*.sql; do
        if [ -f "$sql_file" ]; then
            log "执行SQL文件: $(basename $sql_file)"
            docker exec -i "$MYSQL_CONTAINER" mysql -u root -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < "$sql_file"
        fi
    done
else
    log_warn "未找到数据库迁移文件目录: $MIGRATION_DIR"
fi

# 4. 创建租户数据库（如果启用多租户模式）
MULTI_TENANT_ENABLED="${MULTI_TENANT_ENABLED:-false}"
if [ "$MULTI_TENANT_ENABLED" = "true" ]; then
    log "正在创建租户数据库（多租户模式）..."
    
    CONTROL_MYSQL_HOST="${CONTROL_MYSQL_HOST:-localhost}"
    CONTROL_MYSQL_PORT="${CONTROL_MYSQL_PORT:-3306}"
    CONTROL_MYSQL_USER="${CONTROL_MYSQL_USER:-root}"
    CONTROL_MYSQL_PASSWORD="${CONTROL_MYSQL_PASSWORD:-$MYSQL_PASSWORD}"
    DB_PREFIX="${DB_PREFIX:-logs_tenant_}"
    
    TENANT_DB="${DB_PREFIX}${TENANT_ID}"
    
    # 检查主控数据库是否可连接
    if ! mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" -e "SELECT 1" >/dev/null 2>&1; then
        log_error "无法连接到主控数据库 $CONTROL_MYSQL_HOST:$CONTROL_MYSQL_PORT"
        log_error "请确保MySQL服务正在运行并且凭证正确"
        exit 1
    fi
    
    # 连接到主控数据库注册租户
    log "在主控数据库中注册租户..."
    mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" logs_control <<EOF
INSERT INTO tenant_registry (tenant_id, database_name, syslog_retention_days, adminlog_retention_days, status)
VALUES ('${TENANT_ID}', '${TENANT_DB}', 90, 180, 'active')
ON DUPLICATE KEY UPDATE 
    status = 'active',
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO tenant_operation_log (tenant_id, operation, operator, details)
VALUES ('${TENANT_ID}', 'create', 'admin', 'Tenant created via add-tenant.sh');
EOF
    
    if [ $? -ne 0 ]; then
        log_error "注册租户到主控数据库失败"
        exit 1
    fi
    
    # 创建租户数据库
    log "创建租户数据库: $TENANT_DB"
    mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" <<EOF
CREATE DATABASE IF NOT EXISTS \`${TENANT_DB}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
EOF
    
    if [ $? -ne 0 ]; then
        log_error "创建租户数据库失败"
        exit 1
    fi
    
    # 初始化租户数据库表结构
    log "初始化租户数据库表结构..."
    if [ -f "$MIGRATION_DIR/V1__create_partition_log_tables.sql" ]; then
        mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" "$TENANT_DB" < "$MIGRATION_DIR/V1__create_partition_log_tables.sql"
        if [ $? -eq 0 ]; then
            log "✓ 租户数据库创建完成: $TENANT_DB"
        else
            log_error "初始化租户数据库表结构失败"
            exit 1
        fi
    else
        log_warn "未找到表结构SQL文件"
    fi
fi

# 5. 生成客户端证书和Token
log "生成客户端证书和Token..."
if [ -f "$SCRIPT_DIR/gen_tenant_certs.sh" ]; then
    bash "$SCRIPT_DIR/gen_tenant_certs.sh" -t "$TENANT_ID"
else
    log_error "证书生成脚本不存在: $SCRIPT_DIR/gen_tenant_certs.sh"
    exit 1
fi

# 5. 更新Token配置文件
TOKEN_CONFIG="/etc/log-system/tokens.json"
TOKEN_FILE="/etc/log-system-certs/tenants/${TENANT_ID}/token"

if [ -f "$TOKEN_FILE" ]; then
    TOKEN=$(cat "$TOKEN_FILE")
    
    # 创建或更新tokens.json
    if [ ! -f "$TOKEN_CONFIG" ]; then
        mkdir -p "$(dirname $TOKEN_CONFIG)"
        echo "[]" > "$TOKEN_CONFIG"
    fi
    
    # 添加租户token（使用jq如果可用，否则手动操作）
    if command -v jq &> /dev/null; then
        TMP_FILE=$(mktemp)
        jq --arg tid "$TENANT_ID" --arg tok "$TOKEN" \
            '. += [{"tenant_id": $tid, "token": $tok}]' \
            "$TOKEN_CONFIG" > "$TMP_FILE" && mv "$TMP_FILE" "$TOKEN_CONFIG"
        log "Token配置已更新: $TOKEN_CONFIG"
    else
        log_warn "jq未安装，请手动添加token到 $TOKEN_CONFIG"
        log "租户ID: $TENANT_ID"
        log "Token: $TOKEN"
    fi
fi

log ""
log "========================================="
log "租户添加完成: $TENANT_ID"
log "========================================="
log "MySQL容器: $MYSQL_CONTAINER"
log "MySQL端口: $MYSQL_PORT"
log "MySQL数据库: $MYSQL_DATABASE"
log "数据目录: $MYSQL_DATA_DIR"
log "证书目录: /etc/log-system-certs/tenants/$TENANT_ID"
log ""
log "管理命令："
log "  查看日志: docker logs $MYSQL_CONTAINER"
log "  停止容器: docker stop $MYSQL_CONTAINER"
log "  启动容器: docker start $MYSQL_CONTAINER"
log "  删除租户: $SCRIPT_DIR/remove-tenant.sh -t $TENANT_ID"
log ""
log "下一步："
log "1. 重启log-system服务以加载新租户配置"
log "2. 将证书和token复制到客户端应用"
log "3. 配置客户端使用这些凭证连接log-system"

