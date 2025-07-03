#!/bin/bash
# Protobuf 和 gRPC Go 代码生成脚本

set -o errexit
set -o nounset
set -o pipefail

PROTOC=protoc

# 确保Go bin目录在PATH中
export GOPATH="${GOPATH:-$(go env GOPATH)}"
export PATH="$GOPATH/bin:$PATH"

# 项目根目录
PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd -P)"
LOG_SYSTEM_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
PROTO_ROOT_PATH="${LOG_SYSTEM_ROOT}/proto"  # proto 文件目录
PB_OUTPUT_PATH="${PROTO_ROOT_PATH}/pb"  # pb 文件生成目录

# 准备工作
function pre_install() {
  echo "Setting up Go environment..."
  echo "GOPATH: $GOPATH"
  echo "PATH includes Go bin: $(echo $PATH | grep -o "$GOPATH/bin" || echo "NOT FOUND")"
  
  # 安装 protoc-gen-go 工具
  if ! command -v protoc-gen-go &>/dev/null; then
    echo "Installing protoc-gen-go..."
    GO111MODULE=on go install google.golang.org/protobuf/cmd/protoc-gen-go@latest
  else
    echo "protoc-gen-go already installed at $(which protoc-gen-go)"
  fi

  # 安装 protoc-gen-go-grpc 工具
  if ! command -v protoc-gen-go-grpc &>/dev/null; then
    echo "Installing protoc-gen-go-grpc..."
    GO111MODULE=on go install google.golang.org/grpc/cmd/protoc-gen-go-grpc@latest
  else
    echo "protoc-gen-go-grpc already installed at $(which protoc-gen-go-grpc)"
  fi
}

# 生成 pb 文件
function generate_pb() {
  echo "Generating Protobuf and gRPC code..."

  # 确保 pb 输出目录存在
  mkdir -p "${PB_OUTPUT_PATH}"

  # 遍历 proto 文件并生成 pb 文件
  for proto_file in "${PROTO_ROOT_PATH}"/*.proto; do
    [[ -e "${proto_file}" ]] || continue

    echo "Processing ${proto_file}..."
    ${PROTOC} \
      --proto_path="${PROTO_ROOT_PATH}" \
      --go_out="${PB_OUTPUT_PATH}" \
      --go-grpc_out="${PB_OUTPUT_PATH}" \
      --go_opt=paths=source_relative \
      --go-grpc_opt=paths=source_relative \
      "${proto_file}"
  done

  echo "Protobuf and gRPC code generated successfully in ${PB_OUTPUT_PATH}"
}

# 主函数
function main() {
  pre_install
  generate_pb
}

main
