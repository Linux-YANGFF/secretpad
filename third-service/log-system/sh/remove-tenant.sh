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
DATA_DIR_BASE="${DATA_DIR_BASE:-$HOME/mysql-data}"
FORCE=false
KEEP_DATA=false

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

Remove a tenant from log-system (delete MySQL instance and optionally certificates)

OPTIONS:
    -t <tenant_id>   Tenant ID (required, e.g., alice, bob)
    -f               Force removal without confirmation
    -k               Keep MySQL data directory (for backup)
    -d <dir>         MySQL data directory base (default: $DATA_DIR_BASE)
    -h               Show this help

EXAMPLES:
    $0 -t alice           # Remove tenant alice (with confirmation)
    $0 -t bob -f          # Force remove tenant bob
    $0 -t charlie -f -k   # Remove but keep data directory

WARNING:
    This operation will:
    1. Stop and remove MySQL container
    2. Optionally delete MySQL data directory
    3. Delete client certificates and token
    4. Remove tenant from token configuration

    THIS OPERATION CANNOT BE UNDONE (unless -k is used)!

EOF
}

# 解析命令行参数
while getopts "t:fkd:h" opt; do
    case $opt in
        t) TENANT_ID=$OPTARG ;;
        f) FORCE=true ;;
        k) KEEP_DATA=true ;;
        d) DATA_DIR_BASE=$OPTARG ;;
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

# MySQL容器名称和数据目录
MYSQL_CONTAINER="${USER}-mysql-${TENANT_ID}"
MYSQL_DATA_DIR="$DATA_DIR_BASE-${TENANT_ID}"
CERT_DIR="/etc/log-system-certs/tenants/${TENANT_ID}"
TOKEN_CONFIG="/etc/log-system/tokens.json"

log "准备删除租户: $TENANT_ID"
log ""

# 显示将要删除的内容
log "将要删除的内容："
if docker ps -a | grep -q "$MYSQL_CONTAINER"; then
    log "  ✓ MySQL容器: $MYSQL_CONTAINER"
else
    log_warn "  ✗ MySQL容器不存在: $MYSQL_CONTAINER"
fi

if [ -d "$MYSQL_DATA_DIR" ]; then
    if $KEEP_DATA; then
        log_warn "  ↻ MySQL数据目录（将保留）: $MYSQL_DATA_DIR"
    else
        log "  ✓ MySQL数据目录: $MYSQL_DATA_DIR"
    fi
else
    log_warn "  ✗ MySQL数据目录不存在: $MYSQL_DATA_DIR"
fi

if [ -d "$CERT_DIR" ]; then
    log "  ✓ 证书目录: $CERT_DIR"
else
    log_warn "  ✗ 证书目录不存在: $CERT_DIR"
fi

log ""

# 确认删除
if ! $FORCE; then
    read -p "确认删除租户 $TENANT_ID? 此操作不可恢复！(yes/no): " CONFIRM
    if [ "$CONFIRM" != "yes" ]; then
        log "操作已取消"
        exit 0
    fi
fi

log "开始删除租户: $TENANT_ID"

# 1. 停止并删除MySQL容器
if docker ps -a | grep -q "$MYSQL_CONTAINER"; then
    log "停止MySQL容器..."
    docker stop "$MYSQL_CONTAINER" >/dev/null 2>&1 || true
    
    log "删除MySQL容器..."
    docker rm "$MYSQL_CONTAINER" >/dev/null 2>&1 || true
    
    log "✓ MySQL容器已删除"
else
    log_warn "MySQL容器不存在，跳过"
fi

# 2. 删除MySQL数据目录
if [ -d "$MYSQL_DATA_DIR" ]; then
    if $KEEP_DATA; then
        log_warn "保留MySQL数据目录: $MYSQL_DATA_DIR"
    else
        log "删除MySQL数据目录..."
        rm -rf "$MYSQL_DATA_DIR"
        log "✓ MySQL数据目录已删除"
    fi
fi

# 3. 删除证书目录
if [ -d "$CERT_DIR" ]; then
    log "删除证书目录..."
    rm -rf "$CERT_DIR"
    log "✓ 证书目录已删除"
fi

# 4. 标记租户为删除状态（多租户模式）
MULTI_TENANT_ENABLED="${MULTI_TENANT_ENABLED:-false}"
if [ "$MULTI_TENANT_ENABLED" = "true" ]; then
    log "正在从主控数据库中删除租户记录（多租户模式）..."
    
    CONTROL_MYSQL_HOST="${CONTROL_MYSQL_HOST:-localhost}"
    CONTROL_MYSQL_PORT="${CONTROL_MYSQL_PORT:-3306}"
    CONTROL_MYSQL_USER="${CONTROL_MYSQL_USER:-root}"
    CONTROL_MYSQL_PASSWORD="${CONTROL_MYSQL_PASSWORD}"
    DB_PREFIX="${DB_PREFIX:-logs_tenant_}"
    
    TENANT_DB="${DB_PREFIX}${TENANT_ID}"
    
    # 检查主控数据库是否可连接
    if mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" -e "SELECT 1" >/dev/null 2>&1; then
        # 标记租户为删除状态
        log "标记租户为删除状态..."
        mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" logs_control <<EOF
UPDATE tenant_registry 
SET status = 'deleted', updated_at = CURRENT_TIMESTAMP 
WHERE tenant_id = '${TENANT_ID}';

INSERT INTO tenant_operation_log (tenant_id, operation, operator, details) 
VALUES ('${TENANT_ID}', 'delete', 'admin', 'Tenant deleted via remove-tenant.sh');
EOF
        
        if [ $? -eq 0 ]; then
            log "✓ 租户已标记为删除"
        else
            log_warn "标记租户删除状态失败"
        fi
        
        # 询问是否物理删除数据库
        if ! $FORCE; then
            read -p "是否物理删除租户数据库 $TENANT_DB? 此操作不可恢复！(yes/no): " CONFIRM_DB
            if [ "$CONFIRM_DB" = "yes" ]; then
                log "删除租户数据库: $TENANT_DB"
                mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" -e "DROP DATABASE IF EXISTS \`${TENANT_DB}\`;" 2>/dev/null
                if [ $? -eq 0 ]; then
                    log "✓ 租户数据库已删除"
                else
                    log_warn "删除租户数据库失败"
                fi
            else
                log_warn "⚠ 租户数据库已保留: $TENANT_DB"
                log_warn "  如需删除数据库，请手动执行: DROP DATABASE \`${TENANT_DB}\`;"
            fi
        else
            log_warn "⚠ Force模式下不删除数据库，请手动删除: DROP DATABASE \`${TENANT_DB}\`;"
        fi
    else
        log_warn "无法连接到主控数据库，跳过数据库删除操作"
    fi
fi

# 5. 从Token配置文件中删除租户
if [ -f "$TOKEN_CONFIG" ]; then
    if command -v jq &> /dev/null; then
        log "从Token配置中删除租户..."
        TMP_FILE=$(mktemp)
        jq --arg tid "$TENANT_ID" 'del(.[] | select(.tenant_id == $tid))' \
            "$TOKEN_CONFIG" > "$TMP_FILE" && mv "$TMP_FILE" "$TOKEN_CONFIG"
        log "✓ Token配置已更新"
    else
        log_warn "jq未安装，请手动从 $TOKEN_CONFIG 中删除租户 $TENANT_ID 的token"
    fi
fi

log ""
log "========================================="
log "租户删除完成: $TENANT_ID"
log "========================================="

if $KEEP_DATA; then
    log ""
    log "数据目录已保留在: $MYSQL_DATA_DIR"
    log "如需恢复租户，可以使用此数据目录"
fi

log ""
log "下一步："
log "1. 重启log-system服务以移除租户配置"
log "2. 如果需要，可以重新添加租户: ./add-tenant.sh -t $TENANT_ID"

