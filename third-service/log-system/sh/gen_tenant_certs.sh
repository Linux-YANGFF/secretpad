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
CA_CERT="${CA_CERT:-/etc/log-system-certs/server/ca.crt}"
CA_KEY="${CA_KEY:-/etc/log-system-certs/server/ca.key}"
TENANT_CERTS_DIR="${TENANT_CERTS_DIR:-/etc/log-system-certs/tenants}"
DAYS="${DAYS:-3650}"  # 10年有效期
TENANT_ID=""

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
Usage: $0 -t <tenant_id> [OPTIONS]

Generate tenant client certificates and access tokens for log-system

OPTIONS:
    -t <tenant_id>   Tenant ID (required, e.g., alice, bob)
    -c <ca_cert>     CA certificate file (default: $CA_CERT)
    -k <ca_key>      CA private key file (default: $CA_KEY)
    -d <dir>         Tenant certificates directory (default: $TENANT_CERTS_DIR)
    -D <days>        Certificate validity in days (default: $DAYS)
    -h               Show this help

EXAMPLES:
    $0 -t alice                    # Generate certs for alice
    $0 -t bob -D 365               # Generate certs for bob, 1 year validity
    $0 -t charlie -d /opt/certs    # Custom output directory

OUTPUT FILES:
    \$TENANT_CERTS_DIR/\$TENANT_ID/client.key  - Client private key
    \$TENANT_CERTS_DIR/\$TENANT_ID/client.crt  - Client certificate
    \$TENANT_CERTS_DIR/\$TENANT_ID/ca.crt      - CA certificate (copy)
    \$TENANT_CERTS_DIR/\$TENANT_ID/token       - Access token

NOTE:
    The CA certificate and key must exist. Run gen_server_certs.sh first if needed.

EOF
}

# 解析命令行参数
while getopts "t:c:k:d:D:h" opt; do
    case $opt in
        t) TENANT_ID=$OPTARG ;;
        c) CA_CERT=$OPTARG ;;
        k) CA_KEY=$OPTARG ;;
        d) TENANT_CERTS_DIR=$OPTARG ;;
        D) DAYS=$OPTARG ;;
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

# 验证租户ID格式（仅允许字母、数字、下划线和连字符）
if ! [[ "$TENANT_ID" =~ ^[a-zA-Z0-9_-]+$ ]]; then
    log_error "Invalid tenant ID format: $TENANT_ID"
    log_error "Tenant ID must contain only letters, numbers, underscores, and hyphens"
    exit 1
fi

# 检查CA证书和私钥是否存在
if [ ! -f "$CA_CERT" ]; then
    log_error "CA certificate not found: $CA_CERT"
    log_error "Please run gen_server_certs.sh first to generate CA"
    exit 1
fi

if [ ! -f "$CA_KEY" ]; then
    log_error "CA private key not found: $CA_KEY"
    log_error "Please run gen_server_certs.sh first to generate CA"
    exit 1
fi

# 创建租户证书目录
TENANT_DIR="$TENANT_CERTS_DIR/$TENANT_ID"
mkdir -p "$TENANT_DIR"
cd "$TENANT_DIR"

log "开始为租户生成证书: $TENANT_ID"
log "租户目录: $TENANT_DIR"
log "有效期: $DAYS 天"

# 检查是否已存在证书
if [ -f "client.crt" ] && [ -f "client.key" ]; then
    log_warn "租户证书已存在"
    read -p "是否覆盖现有证书? (y/N): " -n 1 -r
    echo
    if [[ ! $REPLY =~ ^[Yy]$ ]]; then
        log "保留现有证书，退出"
        exit 0
    fi
    log "将覆盖现有证书..."
fi

# 1. 生成客户端私钥（PKCS#8格式，Java兼容）
log "生成客户端私钥..."
openssl genpkey -out client.key -algorithm RSA -pkeyopt rsa_keygen_bits:2048

# 2. 生成客户端证书签名请求（CSR）
log "生成客户端CSR..."
openssl req -new -key client.key \
    -subj "/CN=$TENANT_ID" \
    -out client.csr

# 3. 使用CA签发客户端证书
log "使用CA签发客户端证书..."

# 创建扩展配置文件，设置客户端认证
cat > client_ext.cnf << EOF
basicConstraints = CA:FALSE
keyUsage = nonRepudiation, digitalSignature, keyEncipherment
extendedKeyUsage = clientAuth
EOF

openssl x509 -req -in client.csr \
    -CA "$CA_CERT" -CAkey "$CA_KEY" -CAcreateserial \
    -out client.crt \
    -days $DAYS \
    -sha256 \
    -extfile client_ext.cnf

# 4. 复制CA证书到租户目录
log "复制CA证书..."
cp "$CA_CERT" ca.crt

# 5. 生成访问Token
log "生成访问Token..."
if [ -f "token" ]; then
    log_warn "Token已存在，将生成新Token"
fi

# 生成32字节随机Token（base64编码）
openssl rand -base64 32 | tr -d '\n' > token

# 清理临时文件
rm -f client.csr client_ext.cnf

# 设置文件权限
chmod 600 client.key token
chmod 644 client.crt ca.crt

log "租户证书生成完成！"
log ""
log "生成的文件："
log "  客户端证书: $TENANT_DIR/client.crt"
log "  客户端私钥: $TENANT_DIR/client.key"
log "  CA证书:     $TENANT_DIR/ca.crt"
log "  访问Token:  $TENANT_DIR/token"
log ""
log "证书信息："
openssl x509 -in client.crt -noout -text | grep -A 2 "Subject:"
openssl x509 -in client.crt -noout -text | grep -A 1 "Validity"
openssl x509 -in client.crt -noout -text | grep "Extended Key Usage" -A 1

log ""
log "验证证书："
if openssl verify -CAfile ca.crt client.crt > /dev/null 2>&1; then
    log "✓ 证书验证成功"
else
    log_error "✗ 证书验证失败"
    exit 1
fi

log ""
log "Token (前16字符): $(head -c 16 token)..."
log ""
log "使用提示："
log "1. 将此目录中的所有文件复制到客户端应用"
log "2. 配置客户端使用这些证书和Token连接log-system"
log "3. 证书CN (tenant_id): $TENANT_ID"
log "4. 妥善保管私钥和Token，不要泄露！"



