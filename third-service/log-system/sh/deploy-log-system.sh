#!/bin/bash
# log-system 一键部署脚本 - host 网络模式版本

set -e  # 任何命令失败就退出

# 彩色输出函数
print_green() { echo -e "\033[32m$1\033[0m"; }
print_yellow() { echo -e "\033[33m$1\033[0m"; }
print_red() { echo -e "\033[31m$1\033[0m"; }
print_blue() { echo -e "\033[34m$1\033[0m"; }

# 配置变量
IMAGE_NAME="log-system"
VERSION="1.0.0"
TAR_FILE="${IMAGE_NAME}-${VERSION}.tar"
CONFIG_DIR="/etc/log-system"
CONFIG_FILE="${CONFIG_DIR}/log-system.yaml"

# 容器端口
GRPC_PORT="50052"
HTTP_PORT="9001"
METRICS_PORT="9091"

# 检查脚本运行环境
check_prerequisites() {
    print_blue "检查运行环境..."
    
    # 检查 Docker 是否安装
    if ! command -v docker &> /dev/null; then
        print_red "错误: Docker 未安装，请先安装 Docker"
        exit 1
    fi
    
    # 检查 tar 文件是否存在
    if [ ! -f "$TAR_FILE" ]; then
        print_red "错误: 镜像文件 $TAR_FILE 不存在"
        print_yellow "请确保 $TAR_FILE 文件在当前目录"
        exit 1
    fi
    
    # 检查当前用户是否可以运行 docker 命令
    if ! docker info &> /dev/null; then
        print_red "错误: 当前用户无法运行 docker 命令"
        print_yellow "请确保当前用户属于 docker 组，或者使用 sudo 运行此脚本"
        exit 1
    fi
    
    print_green "环境检查通过！"
}

# 加载 Docker 镜像
load_docker_image() {
    print_blue "正在加载 Docker 镜像 ${TAR_FILE}..."
    docker load < ${TAR_FILE}
    print_green "Docker 镜像加载成功！"
}

# 检测 MySQL 连接
detect_mysql() {
    print_blue "检测 MySQL 连接..."
    
    print_green "使用 host 网络模式，容器将直接访问宿主机 MySQL"
    print_yellow "注意: 在 host 网络模式下，应使用 localhost 或 127.0.0.1 连接 MySQL"
    echo ""
    
    # 默认值 - 使用 localhost 来访问宿主机
    default_mysql_host="127.0.0.1"
    default_mysql_port="3306"
    default_mysql_user="root"
    default_mysql_password="Bjdx@123"  # 这里假设是默认密码
    default_mysql_database="logs"
    
    read -p "MySQL 主机地址 [$default_mysql_host]: " mysql_host
    mysql_host=${mysql_host:-$default_mysql_host}
    
    # 提示用户，在 host 网络模式下必须使用 localhost 或 127.0.0.1
    if [[ "$mysql_host" != "localhost" && "$mysql_host" != "127.0.0.1" ]]; then
        print_yellow "警告: 在 host 网络模式下，推荐使用 localhost 或 127.0.0.1 连接 MySQL"
        read -p "是否修改为 localhost? (y/n) [y]: " change_to_localhost
        change_to_localhost=${change_to_localhost:-y}
        
        if [[ $change_to_localhost == "y" || $change_to_localhost == "Y" ]]; then
            mysql_host="127.0.0.1"
            print_green "已修改 MySQL 主机地址为 127.0.0.1"
        fi
    fi
    
    read -p "MySQL 端口 [$default_mysql_port]: " mysql_port
    mysql_port=${mysql_port:-$default_mysql_port}
    
    read -p "MySQL 用户名 [$default_mysql_user]: " mysql_user
    mysql_user=${mysql_user:-$default_mysql_user}
    
    read -p "MySQL 密码 [默认为 ****]: " -s mysql_password
    echo
    mysql_password=${mysql_password:-$default_mysql_password}
    
    read -p "MySQL 数据库名 [$default_mysql_database]: " mysql_database
    mysql_database=${mysql_database:-$default_mysql_database}
    
    # 测试 MySQL 连接
    print_blue "测试 MySQL 连接..."
    
    if command -v mysql &> /dev/null; then
        # 尝试连接 MySQL 进行验证
        if mysql -h "$mysql_host" -P "$mysql_port" -u "$mysql_user" -p"$mysql_password" -e "USE $mysql_database;" &> /dev/null; then
            print_green "MySQL 连接成功！服务运行正常。"
            MYSQL_CONNECTION_OK=true
        else
            print_red "无法连接到 MySQL 服务器，请检查 MySQL 是否运行以及连接信息是否正确"
            read -p "是否继续部署？(y/n) [n]: " continue_deploy
            continue_deploy=${continue_deploy:-n}
            if [[ $continue_deploy != "y" && $continue_deploy != "Y" ]]; then
                exit 1
            fi
            MYSQL_CONNECTION_OK=false
        fi
    else
        # 如果 mysql 客户端不可用，使用 nc 检查端口
        if command -v nc &> /dev/null; then
            if nc -z -w 5 "$mysql_host" "$mysql_port"; then
                print_green "MySQL 端口可访问，但无法验证凭据"
                MYSQL_CONNECTION_OK=true
            else
                print_red "MySQL 端口不可访问，请检查 MySQL 是否运行"
                read -p "是否继续部署？(y/n) [n]: " continue_deploy
                continue_deploy=${continue_deploy:-n}
                if [[ $continue_deploy != "y" && $continue_deploy != "Y" ]]; then
                    exit 1
                fi
                MYSQL_CONNECTION_OK=false
            fi
        else
            print_yellow "无法检查 MySQL 连接（需要 mysql 或 nc 命令）"
            MYSQL_CONNECTION_OK=true  # 假设可以连接
        fi
    fi
    
    # 设置环境变量
    mysql_password_encrypted="mxFAThKLYCXrt2wDo0Cgbg=="  # 默认加密密码
    encryption_key="my-secret-key-123456789-"  # 加密密钥
    
    export MYSQL_HOST=$mysql_host
    export MYSQL_PORT=$mysql_port
    export MYSQL_USER=$mysql_user
    export MYSQL_PASSWORD_ENCRYPTED=$mysql_password_encrypted
    export MYSQL_DATABASE=$mysql_database
    export ENCRYPTION_KEY=$encryption_key
}

# 创建配置文件
create_config() {
    print_blue "创建配置目录和文件..."
    
    # 创建配置目录
    sudo mkdir -p $CONFIG_DIR
    
    # 创建配置文件
    cat << EOF | sudo tee $CONFIG_FILE > /dev/null
---
mysql:
  host: "\${MYSQL_HOST:-$MYSQL_HOST}"
  port: "\${MYSQL_PORT:-$MYSQL_PORT}"
  user: "\${MYSQL_USER:-$MYSQL_USER}"
  password: "\${MYSQL_PASSWORD_ENCRYPTED:-$MYSQL_PASSWORD_ENCRYPTED}"
  database: "\${MYSQL_DATABASE:-$MYSQL_DATABASE}"
  charset: "utf8mb4"
  parseTime: true
  loc: "Local"
  maxOpenConns: \${MYSQL_MAX_OPEN_CONNS:-10}
  maxIdleConns: \${MYSQL_MAX_IDLE_CONNS:-5}
  connMaxLifetime: \${MYSQL_CONN_MAX_LIFETIME:-60s}
encryptionKey: "\${ENCRYPTION_KEY:-$ENCRYPTION_KEY}"

# 监听所有地址
rest:
  host: "0.0.0.0"
  port: \${REST_PORT:-$HTTP_PORT}
logLevel: "\${LOG_LEVEL:-info}"

Name: logsystem
ListenOn: \${GRPC_LISTEN_ON:-0.0.0.0:$GRPC_PORT}

# 限流配置
RateLimit:
  Limit: \${RATE_LIMIT:-100} # 每秒允许的最大请求数

# 客户端超时配置
Client:
  Timeout: \${CLIENT_TIMEOUT:-3s} # 客户端调用的超时时间
EOF
    
    print_green "配置文件创建成功: $CONFIG_FILE"
}

# 停止现有容器
stop_existing_container() {
    print_blue "检查并停止现有容器..."
    
    if docker ps -a | grep -q $IMAGE_NAME; then
        docker stop $IMAGE_NAME > /dev/null 2>&1 || true
        docker rm $IMAGE_NAME > /dev/null 2>&1 || true
        print_green "已移除现有容器"
    else
        print_blue "未发现现有容器，继续部署..."
    fi
}

# 启动容器
start_container() {
    print_blue "启动 $IMAGE_NAME 容器（使用 host 网络模式）..."
    
    # 使用 host 网络模式启动容器
    # 注意：使用 host 网络模式时不需要映射端口，因为容器直接使用主机网络
    docker run -d --name $IMAGE_NAME \
        --network host \
        --restart always \
        -v $CONFIG_DIR:$CONFIG_DIR \
        -e MYSQL_HOST=$MYSQL_HOST \
        -e MYSQL_PORT=$MYSQL_PORT \
        -e MYSQL_USER=$MYSQL_USER \
        -e MYSQL_PASSWORD_ENCRYPTED=$MYSQL_PASSWORD_ENCRYPTED \
        -e MYSQL_DATABASE=$MYSQL_DATABASE \
        -e ENCRYPTION_KEY=$ENCRYPTION_KEY \
        -e LOG_LEVEL=info \
        $IMAGE_NAME:$VERSION
    
    print_green "容器启动成功！"
}

# 检查容器状态
check_container_status() {
    print_blue "检查容器状态..."
    
    # 等待几秒让容器启动
    sleep 5
    
    # 检查容器是否在运行
    if docker ps | grep -q $IMAGE_NAME; then
        print_green "$IMAGE_NAME 容器正在运行"
        
        # 查看容器日志是否有错误
        if docker logs $IMAGE_NAME 2>&1 | grep -i "error\|fail\|exception"; then
            print_yellow "容器日志中包含错误信息，请仔细检查："
            docker logs $IMAGE_NAME | grep -i "error\|fail\|exception" | tail -10
            
            if docker logs $IMAGE_NAME 2>&1 | grep -i "connection refused\|cannot connect\|access denied"; then
                print_red "似乎存在 MySQL 连接问题，请检查以下几点："
                print_yellow "1. MySQL 是否正在运行: systemctl status mysql"
                print_yellow "2. 确认 MySQL 用户名和密码正确"
                print_yellow "3. 确认 MySQL 数据库是否存在: mysql -e 'SHOW DATABASES;'"
                
                print_blue "尝试以下修复步骤："
                print_yellow "1. 确认 MySQL 状态: systemctl status mysql"
                print_yellow "2. 创建数据库（如果不存在）: mysql -e 'CREATE DATABASE IF NOT EXISTS $MYSQL_DATABASE;'"
                print_yellow "3. 重启容器: docker restart $IMAGE_NAME"
            fi
        else
            print_green "容器日志正常"
        fi
        
        # 检查各端口是否开放
        if command -v nc &> /dev/null; then
            if nc -z localhost $GRPC_PORT; then
                print_green "gRPC 端口 $GRPC_PORT 已开放"
            else
                print_red "警告：gRPC 端口 $GRPC_PORT 未开放"
            fi
            
            if nc -z localhost $HTTP_PORT; then
                print_green "HTTP 端口 $HTTP_PORT 已开放"
            else
                print_red "警告：HTTP 端口 $HTTP_PORT 未开放"
            fi
            
            if nc -z localhost $METRICS_PORT; then
                print_green "指标端口 $METRICS_PORT 已开放"
            else
                print_red "警告：指标端口 $METRICS_PORT 未开放"
            fi
        else
            print_yellow "无法检查端口状态（需要 nc 命令）"
        fi
    else
        print_red "错误：容器未在运行，请检查日志："
        docker logs $IMAGE_NAME
        exit 1
    fi
}

# 显示使用说明
show_usage() {
    print_blue "======= $IMAGE_NAME 部署完成 ======="
    print_green "服务已成功部署（使用 host 网络模式），可通过以下方式访问："
    
    echo "gRPC 服务：localhost:$GRPC_PORT"
    echo "HTTP 服务：http://localhost:$HTTP_PORT"
    echo "指标监控：http://localhost:$METRICS_PORT/metrics"
    
    print_blue "有用的命令："
    echo "1. 查看容器状态：docker ps | grep $IMAGE_NAME"
    echo "2. 查看容器日志：docker logs -f $IMAGE_NAME"
    echo "3. 停止服务：docker stop $IMAGE_NAME"
    echo "4. 启动服务：docker start $IMAGE_NAME"
    echo "5. 重启服务：docker restart $IMAGE_NAME"
    
    print_yellow "注意：配置文件位于 $CONFIG_FILE，修改后需重启容器"
    
    print_blue "使用 host 网络模式的好处："
    print_green "1. 容器直接使用宿主机网络，无需配置复杂的网络连接"
    print_green "2. 容器内可以直接使用 localhost 访问宿主机服务"
    print_green "3. 避免了 Docker 网络的权限和访问限制问题"
    
    print_yellow "注意事项："
    print_yellow "1. 使用 host 网络模式时，容器和宿主机共享网络栈"
    print_yellow "2. 如果修改配置，确保 MySQL 主机地址为 localhost 或 127.0.0.1"
}

# 主函数
main() {
    print_blue "===== 开始部署 $IMAGE_NAME:$VERSION (host网络模式) ====="
    
    check_prerequisites
    load_docker_image
    detect_mysql
    create_config
    stop_existing_container
    start_container
    check_container_status
    show_usage
    
    print_green "===== 部署成功完成！ ====="
}

# 执行主函数
main 