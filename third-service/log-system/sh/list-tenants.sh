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
CONTROL_MYSQL_HOST="${CONTROL_MYSQL_HOST:-localhost}"
CONTROL_MYSQL_PORT="${CONTROL_MYSQL_PORT:-3306}"
CONTROL_MYSQL_USER="${CONTROL_MYSQL_USER:-root}"
CONTROL_MYSQL_PASSWORD="${CONTROL_MYSQL_PASSWORD}"
OUTPUT_FORMAT="${OUTPUT_FORMAT:-table}"

# 颜色输出
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m'

function log() {
    echo -e "${GREEN}[INFO]${NC} $1"
}

function log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

function usage() {
    cat << EOF
Usage: $0 [OPTIONS]

List all tenants in the log-system (requires multi-tenant mode)

OPTIONS:
    -H <host>      MySQL host (default: $CONTROL_MYSQL_HOST)
    -P <port>      MySQL port (default: $CONTROL_MYSQL_PORT)
    -u <user>      MySQL user (default: $CONTROL_MYSQL_USER)
    -p <password>  MySQL password
    -f <format>    Output format: table, json, csv (default: $OUTPUT_FORMAT)
    -s <status>    Filter by status: active, deleted, suspended, all (default: all)
    -h             Show this help

EXAMPLES:
    $0                              # List all tenants
    $0 -s active                    # List only active tenants
    $0 -f json                      # Output in JSON format
    $0 -H localhost -P 3306 -u root # Specify MySQL connection

EOF
}

# 解析命令行参数
STATUS_FILTER="all"
while getopts "H:P:u:p:f:s:h" opt; do
    case $opt in
        H) CONTROL_MYSQL_HOST=$OPTARG ;;
        P) CONTROL_MYSQL_PORT=$OPTARG ;;
        u) CONTROL_MYSQL_USER=$OPTARG ;;
        p) CONTROL_MYSQL_PASSWORD=$OPTARG ;;
        f) OUTPUT_FORMAT=$OPTARG ;;
        s) STATUS_FILTER=$OPTARG ;;
        h) usage; exit 0 ;;
        \?) log_error "Invalid option: -$OPTARG"; usage; exit 1 ;;
    esac
done

# 检查MySQL密码
if [ -z "$CONTROL_MYSQL_PASSWORD" ]; then
    log_error "MySQL密码未设置，请通过-p参数或CONTROL_MYSQL_PASSWORD环境变量指定"
    exit 1
fi

# 检查主控数据库连接
if ! mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" -e "SELECT 1" >/dev/null 2>&1; then
    log_error "无法连接到主控数据库 $CONTROL_MYSQL_HOST:$CONTROL_MYSQL_PORT"
    log_error "请确保MySQL服务正在运行并且凭证正确"
    exit 1
fi

# 构建WHERE子句
WHERE_CLAUSE=""
if [ "$STATUS_FILTER" != "all" ]; then
    WHERE_CLAUSE="WHERE status = '$STATUS_FILTER'"
fi

# 查询租户列表
log "查询租户列表..."
echo ""

case $OUTPUT_FORMAT in
    table)
        echo -e "${BLUE}=== 租户列表 ===${NC}"
        mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" logs_control <<EOF
SELECT 
    tenant_id AS '租户ID',
    database_name AS '数据库名',
    status AS '状态',
    syslog_retention_days AS '系统日志保留(天)',
    adminlog_retention_days AS '管理日志保留(天)',
    max_storage_gb AS '最大存储(GB)',
    current_storage_mb AS '当前存储(MB)',
    DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s') AS '创建时间',
    DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s') AS '更新时间'
FROM tenant_registry 
$WHERE_CLAUSE
ORDER BY created_at DESC;
EOF
        ;;
    
    json)
        mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" logs_control --batch --skip-column-names <<EOF | \
            awk 'BEGIN {print "["} {printf "%s  {\"tenant_id\":\"%s\",\"database_name\":\"%s\",\"status\":\"%s\",\"syslog_retention_days\":%d,\"adminlog_retention_days\":%d,\"created_at\":\"%s\"}", (NR==1?"":","), \$1, \$2, \$3, \$4, \$5, \$8} END {print "\n]"}'
SELECT 
    tenant_id,
    database_name,
    status,
    syslog_retention_days,
    adminlog_retention_days,
    max_storage_gb,
    current_storage_mb,
    created_at
FROM tenant_registry 
$WHERE_CLAUSE
ORDER BY created_at DESC;
EOF
        ;;
    
    csv)
        echo "租户ID,数据库名,状态,系统日志保留(天),管理日志保留(天),最大存储(GB),当前存储(MB),创建时间,更新时间"
        mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" logs_control --batch --skip-column-names <<EOF | sed 's/\t/,/g'
SELECT 
    tenant_id,
    database_name,
    status,
    syslog_retention_days,
    adminlog_retention_days,
    max_storage_gb,
    current_storage_mb,
    created_at,
    updated_at
FROM tenant_registry 
$WHERE_CLAUSE
ORDER BY created_at DESC;
EOF
        ;;
    
    *)
        log_error "不支持的输出格式: $OUTPUT_FORMAT"
        log_error "支持的格式: table, json, csv"
        exit 1
        ;;
esac

# 统计信息
echo ""
echo -e "${BLUE}=== 统计信息 ===${NC}"
mysql -h"$CONTROL_MYSQL_HOST" -P"$CONTROL_MYSQL_PORT" -u"$CONTROL_MYSQL_USER" -p"$CONTROL_MYSQL_PASSWORD" logs_control <<EOF
SELECT 
    COUNT(*) AS '总租户数',
    SUM(CASE WHEN status = 'active' THEN 1 ELSE 0 END) AS '活跃租户',
    SUM(CASE WHEN status = 'suspended' THEN 1 ELSE 0 END) AS '暂停租户',
    SUM(CASE WHEN status = 'deleted' THEN 1 ELSE 0 END) AS '已删除租户',
    SUM(current_storage_mb) AS '总存储使用(MB)'
FROM tenant_registry;
EOF

echo ""



