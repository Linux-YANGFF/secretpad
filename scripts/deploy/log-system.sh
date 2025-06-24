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

# 获取脚本所在目录
SCRIPT_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"

# 加载日志函数
if [ -f "$SCRIPT_DIR/common/log.sh" ]; then
    source "$SCRIPT_DIR/common/log.sh"
else
    # 简单的日志函数定义
    log() { echo "[INFO] $1"; }
    log_warn() { echo "[WARN] $1"; }
    log_error() { echo "[ERROR] $1"; }
    log_success() { echo "[SUCCESS] $1"; }
fi

#=============================================================================
# 默认配置
#=============================================================================

# 网络配置 - 修改为与secretpad相同的网络
NETWORK_NAME=${NETWORK_NAME:-"kuscia-exchange"}  # 改为与secretpad相同的网络

# 实例标识，用于区分不同的secretpad实例
INSTANCE_ID=${NODE_ID:-${USER}}

# log-system 相关配置 - 添加实例标识避免容器名冲突
LOG_SYSTEM_IMAGE=${LOG_SYSTEM_IMAGE:-"log-system:1.0.0"}
LOG_SYSTEM_CTR=${LOG_SYSTEM_CTR:-"${USER}-log-system-${INSTANCE_ID}"}
LOG_SYSTEM_GRPC_PORT=${LOG_SYSTEM_GRPC_PORT:-"50052"}
LOG_SYSTEM_HTTP_PORT=${LOG_SYSTEM_HTTP_PORT:-"9001"}
LOG_SYSTEM_METRICS_PORT=${LOG_SYSTEM_METRICS_PORT:-"9091"}
LOG_SYSTEM_CONFIG_DIR=${LOG_SYSTEM_CONFIG_DIR:-"/etc/log-system-${INSTANCE_ID}"}
LOG_SYSTEM_CONFIG_FILE=${LOG_SYSTEM_CONFIG_FILE:-"${LOG_SYSTEM_CONFIG_DIR}/log-system.yaml"}

# MySQL 相关配置 - 共享MySQL容器，不添加实例标识
MYSQL_IMAGE=${MYSQL_IMAGE:-"mysql:8.0"}
MYSQL_CTR=${MYSQL_CTR:-"${USER}-mysql-shared"}  # 使用共享的MySQL容器名
MYSQL_PORT=${MYSQL_PORT:-"3307"}  # 默认使用3307避免与宿主机冲突
MYSQL_USER=${MYSQL_USER:-"root"}
MYSQL_PASSWORD=${MYSQL_PASSWORD:-"Bjdx@123"}
MYSQL_DATABASE=${MYSQL_DATABASE:-"logs"}
MYSQL_PASSWORD_ENCRYPTED=${MYSQL_PASSWORD_ENCRYPTED:-"mxFAThKLYCXrt2wDo0Cgbg=="}
ENCRYPTION_KEY=${ENCRYPTION_KEY:-"my-secret-key-123456789-"}
MYSQL_DATA_DIR=${MYSQL_DATA_DIR:-"$HOME/mysql-shared-data"}  # 使用共享的数据目录

#=============================================================================
# 端口管理函数
#=============================================================================

function find_available_port() {
    local start_port=$1
    local port=$start_port
    
    while netstat -ln 2>/dev/null | grep -q ":$port " || \
          ss -ln 2>/dev/null | grep -q ":$port " || \
          docker ps --format "table {{.Ports}}" | grep -q ":$port->"; do
        ((port++))
        if [ $port -gt 65535 ]; then
            log_error "Cannot find available port starting from $start_port"
            return 1
        fi
    done
    
    echo $port
}

function check_port_conflicts() {
    log "Checking port conflicts..."
    
    # 检查 MySQL 端口冲突
    if netstat -ln 2>/dev/null | grep -q ":$MYSQL_PORT " || \
       ss -ln 2>/dev/null | grep -q ":$MYSQL_PORT " || \
       docker ps --format "table {{.Ports}}" | grep -q ":$MYSQL_PORT->"; then
        local new_port=$(find_available_port $((MYSQL_PORT + 1)))
        log_warn "MySQL port $MYSQL_PORT is occupied, auto-assigned port: $new_port"
        export MYSQL_PORT=$new_port
    fi
    
    # 检查 log-system 端口冲突
    local conflicts=()
    
    if netstat -ln 2>/dev/null | grep -q ":$LOG_SYSTEM_GRPC_PORT " || \
       ss -ln 2>/dev/null | grep -q ":$LOG_SYSTEM_GRPC_PORT "; then
        local new_port=$(find_available_port $((LOG_SYSTEM_GRPC_PORT + 1)))
        log_warn "gRPC port $LOG_SYSTEM_GRPC_PORT is occupied, auto-assigned port: $new_port"
        export LOG_SYSTEM_GRPC_PORT=$new_port
        conflicts+=("gRPC: $new_port")
    fi
    
    if netstat -ln 2>/dev/null | grep -q ":$LOG_SYSTEM_HTTP_PORT " || \
       ss -ln 2>/dev/null | grep -q ":$LOG_SYSTEM_HTTP_PORT "; then
        local new_port=$(find_available_port $((LOG_SYSTEM_HTTP_PORT + 1)))
        log_warn "HTTP port $LOG_SYSTEM_HTTP_PORT is occupied, auto-assigned port: $new_port"
        export LOG_SYSTEM_HTTP_PORT=$new_port
        conflicts+=("HTTP: $new_port")
    fi
    
    if netstat -ln 2>/dev/null | grep -q ":$LOG_SYSTEM_METRICS_PORT " || \
       ss -ln 2>/dev/null | grep -q ":$LOG_SYSTEM_METRICS_PORT "; then
        local new_port=$(find_available_port $((LOG_SYSTEM_METRICS_PORT + 1)))
        log_warn "Metrics port $LOG_SYSTEM_METRICS_PORT is occupied, auto-assigned port: $new_port"
        export LOG_SYSTEM_METRICS_PORT=$new_port
        conflicts+=("Metrics: $new_port")
    fi
    
    if [ ${#conflicts[@]} -gt 0 ]; then
        log_warn "Port conflicts detected, auto-reassigned:"
        printf '  %s\n' "${conflicts[@]}"
    else
        log_success "All port checks passed, no conflicts"
    fi
}

#=============================================================================
# Docker 网络和容器管理函数
#=============================================================================

function create_docker_network() {
    log "Checking and creating Docker network..."
    
    if ! docker network ls | grep -q "${NETWORK_NAME}"; then
        log "Creating Docker network: ${NETWORK_NAME}"
        docker network create "${NETWORK_NAME}"
        log_success "Docker network created successfully"
    else
        log "Docker network ${NETWORK_NAME} already exists"
    fi
}

function deploy_mysql_container() {
    log "Checking MySQL container status..."
    
    # 检查 MySQL 容器是否已存在并运行
    if docker ps | grep -q "$MYSQL_CTR"; then
        log_success "MySQL container '$MYSQL_CTR' is already running, reusing it"
        return 0
    fi
    
    # 检查 MySQL 容器是否存在但未运行
    if docker ps -a | grep -q "$MYSQL_CTR"; then
        log "MySQL container '$MYSQL_CTR' exists but not running, starting it..."
        docker start "$MYSQL_CTR"
        log_success "MySQL container started successfully"
        return 0
    fi
    
    log "Deploying new MySQL container..."
    
    # 创建共享数据目录
    mkdir -p "$MYSQL_DATA_DIR"
    
    # 启动新的 MySQL 容器
    log "Starting MySQL container (shared) (port mapping: ${MYSQL_PORT}:3306)..."
    docker run -d --name "$MYSQL_CTR" \
        --network "${NETWORK_NAME}" \
        --restart always \
        -v "$MYSQL_DATA_DIR:/var/lib/mysql" \
        -e MYSQL_ROOT_PASSWORD="$MYSQL_PASSWORD" \
        -e MYSQL_DATABASE="$MYSQL_DATABASE" \
        -e MYSQL_USER=app \
        -e MYSQL_PASSWORD="$MYSQL_PASSWORD" \
        -p "$MYSQL_PORT:3306" \
        "$MYSQL_IMAGE" \
        --character-set-server=utf8mb4 \
        --collation-server=utf8mb4_unicode_ci \
        --default-authentication-plugin=mysql_native_password
    
    log_success "MySQL shared container started successfully"
}

function wait_for_mysql() {
    log "Waiting for MySQL to be ready..."
    
    local max_attempts=30
    local attempt=1
    
    while [ $attempt -le $max_attempts ]; do
        if docker exec "$MYSQL_CTR" mysqladmin ping -h localhost -u root -p"$MYSQL_PASSWORD" --silent >/dev/null 2>&1; then
            log_success "MySQL container is ready"
            return 0
        fi
        log "Waiting for MySQL to start... (attempt $attempt/$max_attempts)"
        sleep 2
        ((attempt++))
    done
    
    log_error "MySQL startup timeout"
    return 1
}

function setup_mysql_database() {
    log "Initializing MySQL database for shared use..."
    
    # 只创建共享的logs数据库，所有实例都使用同一个数据库
    docker exec "$MYSQL_CTR" mysql -u root -p"$MYSQL_PASSWORD" \
        -e "CREATE DATABASE IF NOT EXISTS \`$MYSQL_DATABASE\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;" \
        >/dev/null 2>&1 || {
        log_warn "Database may already exist: $MYSQL_DATABASE"
    }
    
    log_success "MySQL database initialization completed (shared database: $MYSQL_DATABASE)"
}

#=============================================================================
# log-system 配置和部署函数
#=============================================================================

function generate_log_system_config() {
    log "Generating log-system configuration file for instance: $INSTANCE_ID..."
    
    # 创建实例专用配置目录
    mkdir -p "$LOG_SYSTEM_CONFIG_DIR"
    
    # 所有实例使用相同的共享数据库
    local db_name="$MYSQL_DATABASE"
    
    # 生成配置文件 - 与Go源码中的Config结构完全匹配
    # 注意：容器间通信使用MySQL容器内部端口3306，宿主机映射端口${MYSQL_PORT}仅用于外部访问
    cat > "$LOG_SYSTEM_CONFIG_FILE" << EOF
---
mysql:
  host: "${MYSQL_CTR}"
  port: "3306"
  user: "${MYSQL_USER}"
  password: "${MYSQL_PASSWORD_ENCRYPTED}"
  database: "${db_name}"
  charset: "utf8mb4"
  parseTime: true
  loc: "Local"
  maxOpenConns: 10
  maxIdleConns: 5
  connMaxLifetime: "60s"

encryptionKey: "${ENCRYPTION_KEY}"

rest:
  host: "0.0.0.0"
  port: ${LOG_SYSTEM_HTTP_PORT}

logLevel: "info"

ListenOn: "0.0.0.0:${LOG_SYSTEM_GRPC_PORT}"
EOF
    
    log_success "Log-system configuration file generated for instance $INSTANCE_ID: $LOG_SYSTEM_CONFIG_FILE"
}

function deploy_log_system_container() {
    log "Deploying log-system container for instance: $INSTANCE_ID..."
    
    # 检查 log-system 容器是否已存在
    if docker ps -a | grep -q "$LOG_SYSTEM_CTR"; then
        if docker ps | grep -q "$LOG_SYSTEM_CTR"; then
            log "Log-system container '$LOG_SYSTEM_CTR' is already running, restarting..."
            docker restart "$LOG_SYSTEM_CTR"
            return 0
        else
            log "Removing stopped log-system container: $LOG_SYSTEM_CTR"
            docker rm "$LOG_SYSTEM_CTR" >/dev/null 2>&1
        fi
    fi
    
    # 启动 log-system 容器，使用共享数据库
    local db_name="$MYSQL_DATABASE"
    
    log "Starting log-system container for instance: $INSTANCE_ID..."
    docker run -d --name "$LOG_SYSTEM_CTR" \
        --network "${NETWORK_NAME}" \
        --restart always \
        -v "$LOG_SYSTEM_CONFIG_FILE:/etc/log-system/log-system.yaml" \
        -e MYSQL_HOST="$MYSQL_CTR" \
        -e MYSQL_PORT="3306" \
        -e MYSQL_USER="$MYSQL_USER" \
        -e MYSQL_PASSWORD_ENCRYPTED="$MYSQL_PASSWORD_ENCRYPTED" \
        -e MYSQL_DATABASE="$db_name" \
        -e ENCRYPTION_KEY="$ENCRYPTION_KEY" \
        -e LOG_LEVEL="info" \
        -e LOG_SYSTEM_GRPC_PORT="$LOG_SYSTEM_GRPC_PORT" \
        -e LOG_SYSTEM_HTTP_PORT="$LOG_SYSTEM_HTTP_PORT" \
        -e LOG_SYSTEM_METRICS_PORT="$LOG_SYSTEM_METRICS_PORT" \
        -e LOG_SYSTEM_GRPC_LISTEN_ON="0.0.0.0:$LOG_SYSTEM_GRPC_PORT" \
        -p "$LOG_SYSTEM_GRPC_PORT:$LOG_SYSTEM_GRPC_PORT" \
        -p "$LOG_SYSTEM_HTTP_PORT:$LOG_SYSTEM_HTTP_PORT" \
        -p "$LOG_SYSTEM_METRICS_PORT:$LOG_SYSTEM_METRICS_PORT" \
        "$LOG_SYSTEM_IMAGE"
    
    log_success "Log-system container started successfully for instance: $INSTANCE_ID"
}

function wait_for_log_system() {
    log "Waiting for log-system to be ready..."
    
    local max_attempts=30
    local attempt=1
    
    while [ $attempt -le $max_attempts ]; do
        # log-system的健康检查服务实际运行在8866端口，而不是REST API端口
        if docker exec "$LOG_SYSTEM_CTR" sh -c "echo | nc -w 1 localhost 8866" >/dev/null 2>&1 || \
           docker exec "$LOG_SYSTEM_CTR" sh -c "echo | timeout 2 telnet localhost 8866" >/dev/null 2>&1 || \
           docker logs "$LOG_SYSTEM_CTR" 2>&1 | grep -q "启动健康检查服务"; then
            log_success "Log-system service is ready"
            return 0
        fi
        log "Waiting for log-system to start... (attempt $attempt/$max_attempts)"
        sleep 2
        ((attempt++))
    done
    
    log_warn "Log-system health check timeout, but container may still be starting"
    return 0
}

#=============================================================================
# 主要部署函数
#=============================================================================

function deploy_log_system() {
    log "Starting log-system deployment..."
    
    # 1. 检查端口冲突
    check_port_conflicts
    
    # 2. 创建 Docker 网络
    create_docker_network
    
    # 3. 部署 MySQL 容器
    deploy_mysql_container
    wait_for_mysql
    setup_mysql_database
    
    # 4. 生成并部署 log-system
    generate_log_system_config
    deploy_log_system_container
    wait_for_log_system
    
    # 5. 显示部署信息
    show_deployment_info
    
    log_success "Log-system deployment completed!"
}

function show_deployment_info() {
    log "=== Log-system Deployment Information (Instance: $INSTANCE_ID) ==="
    echo "Service Status:"
    echo "  MySQL Container (Shared): $MYSQL_CTR"
    echo "  MySQL Port: $MYSQL_PORT"
    echo "  Log-system Container: $LOG_SYSTEM_CTR"
    echo "  Database: $MYSQL_DATABASE (shared)"
    echo ""
    echo "Service Endpoints:"
    echo "  gRPC Service: localhost:$LOG_SYSTEM_GRPC_PORT"
    echo "  HTTP Service: localhost:$LOG_SYSTEM_HTTP_PORT"
    echo "  Metrics Service: localhost:$LOG_SYSTEM_METRICS_PORT"
    echo ""
    echo "Configuration Files:"
    echo "  Log-system Config: $LOG_SYSTEM_CONFIG_FILE"
    echo "  MySQL Data Directory (Shared): $MYSQL_DATA_DIR"
    echo ""
    echo "Management Commands:"
    echo "  View logs: docker logs $LOG_SYSTEM_CTR"
    echo "  Stop log-system: docker stop $LOG_SYSTEM_CTR"
    echo "  Start log-system: docker start $LOG_SYSTEM_CTR"
    echo "  Stop MySQL (affects ALL instances): docker stop $MYSQL_CTR"
    echo "  Start MySQL: docker start $MYSQL_CTR"
    echo ""
    echo "Note: MySQL container and database are shared among multiple secretpad instances."
}

#=============================================================================
# 命令行参数处理
#=============================================================================

function show_usage() {
    cat << EOF
Usage: $0 [OPTIONS]

Options:
    -i <instance_id>    Instance identifier (default: \$NODE_ID or \$USER)
    -g <port>           log-system gRPC port, default $LOG_SYSTEM_GRPC_PORT
    -r <port>           log-system HTTP port, default $LOG_SYSTEM_HTTP_PORT
    -t <port>           log-system metrics port, default $LOG_SYSTEM_METRICS_PORT
    -P <port>           MySQL port, default $MYSQL_PORT
    -d <dir>            MySQL data directory, default $MYSQL_DATA_DIR
    -h                  show this help

Examples:
    $0                            # Deploy with default instance ID
    $0 -i alice                   # Deploy for alice instance
    $0 -i bob -g 50053 -r 9002    # Deploy for bob instance with custom ports
    $0 -d /opt/mysql-shared-data  # Use custom MySQL data directory

Notes:
    - MySQL container is shared among multiple instances
    - Each instance gets its own database within the shared MySQL
    - Log-system containers are instance-specific to avoid conflicts
EOF
}

# 解析命令行参数
while getopts "i:g:r:t:P:d:h" opt; do
    case $opt in
        i)
            export INSTANCE_ID=$OPTARG
            # 重新设置容器名和配置路径
            export LOG_SYSTEM_CTR="${USER}-log-system-${INSTANCE_ID}"
            export LOG_SYSTEM_CONFIG_DIR="/etc/log-system-${INSTANCE_ID}"
            export LOG_SYSTEM_CONFIG_FILE="${LOG_SYSTEM_CONFIG_DIR}/log-system.yaml"
            ;;
        g)
            export LOG_SYSTEM_GRPC_PORT=$OPTARG
            ;;
        r)
            export LOG_SYSTEM_HTTP_PORT=$OPTARG
            ;;
        t)
            export LOG_SYSTEM_METRICS_PORT=$OPTARG
            ;;
        P)
            export MYSQL_PORT=$OPTARG
            ;;
        d)
            export MYSQL_DATA_DIR=$OPTARG
            ;;
        h)
            show_usage
            exit 0
            ;;
        \?)
            echo "Invalid option: -$OPTARG" >&2
            show_usage
            exit 1
            ;;
    esac
done

#=============================================================================
# 主程序入口
#=============================================================================

# 执行部署
deploy_log_system