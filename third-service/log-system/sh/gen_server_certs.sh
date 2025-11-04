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
CERT_DIR="${CERT_DIR:-/etc/log-system-certs/server}"
DAYS="${DAYS:-3650}"  # 10年有效期
SERVER_NAME="${SERVER_NAME:-log-system}"

# 颜色输出
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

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
Usage: $0 [OPTIONS]

Generate log-system server certificates for mTLS

OPTIONS:
    -d <dir>      Certificate output directory (default: $CERT_DIR)
    -n <name>     Server name/CN (default: $SERVER_NAME)
    -D <days>     Certificate validity in days (default: $DAYS)
    -h            Show this help

EXAMPLES:
    $0                                # Generate with defaults
    $0 -d /opt/certs -n my-log-system # Custom directory and name
    $0 -D 365                         # 1 year validity

OUTPUT FILES:
    \$CERT_DIR/ca.key      - CA private key
    \$CERT_DIR/ca.crt      - CA certificate
    \$CERT_DIR/server.key  - Server private key
    \$CERT_DIR/server.crt  - Server certificate

EOF
}

# 解析命令行参数
while getopts "d:n:D:h" opt; do
    case $opt in
        d) CERT_DIR=$OPTARG ;;
        n) SERVER_NAME=$OPTARG ;;
        D) DAYS=$OPTARG ;;
        h) usage; exit 0 ;;
        \?) log_error "Invalid option: -$OPTARG"; usage; exit 1 ;;
    esac
done

# 创建证书目录
mkdir -p "$CERT_DIR"
cd "$CERT_DIR"

log "开始生成log-system服务端证书"
log "证书目录: $CERT_DIR"
log "服务器名称: $SERVER_NAME"
log "有效期: $DAYS 天"

# 1. 生成CA证书（如果不存在）
if [ -f "ca.key" ] && [ -f "ca.crt" ]; then
    log_warn "CA证书已存在，跳过生成"
else
    log "生成CA私钥..."
    openssl genrsa -out ca.key 2048

    log "生成CA证书..."
    openssl req -x509 -new -nodes -key ca.key \
        -subj "/CN=Log-System-CA" \
        -days $DAYS \
        -out ca.crt

    log "CA证书生成成功"
fi

# 2. 生成服务端私钥
log "生成服务端私钥..."
openssl genpkey -out server.key -algorithm RSA -pkeyopt rsa_keygen_bits:2048

# 3. 生成服务端证书签名请求（CSR）
log "生成服务端CSR..."

# 创建扩展配置文件，添加SAN（Subject Alternative Name）
cat > server_ext.cnf << EOF
[req]
distinguished_name = req_distinguished_name
req_extensions = v3_req

[req_distinguished_name]

[v3_req]
basicConstraints = CA:FALSE
keyUsage = nonRepudiation, digitalSignature, keyEncipherment
extendedKeyUsage = serverAuth
subjectAltName = @alt_names

[alt_names]
DNS.1 = $SERVER_NAME
DNS.2 = localhost
DNS.3 = *.log-system
IP.1 = 127.0.0.1
EOF

openssl req -new -key server.key \
    -subj "/CN=$SERVER_NAME" \
    -out server.csr \
    -config server_ext.cnf

# 4. 使用CA签发服务端证书
log "使用CA签发服务端证书..."
openssl x509 -req -in server.csr \
    -CA ca.crt -CAkey ca.key -CAcreateserial \
    -out server.crt \
    -days $DAYS \
    -sha256 \
    -extensions v3_req \
    -extfile server_ext.cnf

# 清理临时文件
rm -f server.csr server_ext.cnf ca.srl

# 设置文件权限
chmod 600 ca.key server.key
chmod 644 ca.crt server.crt

log "服务端证书生成完成！"
log ""
log "生成的文件："
log "  CA证书:     $CERT_DIR/ca.crt"
log "  CA私钥:     $CERT_DIR/ca.key"
log "  服务端证书: $CERT_DIR/server.crt"
log "  服务端私钥: $CERT_DIR/server.key"
log ""
log "证书信息："
openssl x509 -in server.crt -noout -text | grep -A 2 "Subject:"
openssl x509 -in server.crt -noout -text | grep -A 1 "Validity"
openssl x509 -in server.crt -noout -text | grep -A 5 "Subject Alternative Name"

log ""
log "验证证书："
if openssl verify -CAfile ca.crt server.crt > /dev/null 2>&1; then
    log "✓ 证书验证成功"
else
    log_error "✗ 证书验证失败"
    exit 1
fi



