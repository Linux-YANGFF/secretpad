# 项目名称
APP_NAME := log-system

# 项目根目录
ROOT_DIR := $(shell pwd)

# 源文件主目录
SRC_DIR := $(ROOT_DIR)

# 输出目录
BIN_DIR := $(ROOT_DIR)/bin

# Proto 文件目录和生成目录
PROTO_DIR := $(ROOT_DIR)/proto
PB_DIR := $(ROOT_DIR)/proto/pb

# 配置文件路径
CONFIG_FILE := $(SRC_DIR)/etc/log-system.yaml

# 编译器设置
GOOS := linux
GOARCH := amd64

# 默认构建目标
.DEFAULT_GOAL := build

# 编译目标
BUILD_TARGET := $(BIN_DIR)/$(APP_NAME)

# LDFLAGS 设置
LDFLAGS := -w -s

# Makefile 规则
.PHONY: build clean run test test-unit test-integration test-e2e test-all protobuf docker-build docker-tar build-all

# 创建 bin 目录
$(BIN_DIR):
	@mkdir -p $(BIN_DIR)

# 创建 proto 生成目录
$(PB_DIR):
	@mkdir -p $(PB_DIR)

# 调用 protobuf.sh 脚本生成 Protobuf 文件
protobuf:
	@echo "Generating Protobuf files..."
	bash $(ROOT_DIR)/protobuf.sh
	@echo "Protobuf files generated successfully."

# 编译目标
build: protobuf $(BIN_DIR)
	@echo "Building $(APP_NAME)..."
	GOOS=$(GOOS) GOARCH=$(GOARCH) go build -ldflags "$(LDFLAGS)" -o $(BUILD_TARGET) $(SRC_DIR)/main.go
	@echo "Build complete: $(BUILD_TARGET)"

# 清理目标
clean:
	@echo "Cleaning up..."
	@rm -rf $(BIN_DIR) $(PB_DIR)
	@echo "Clean complete."

# 运行服务
run: build
	@echo "Running $(APP_NAME)..."
	@$(BUILD_TARGET) -f $(CONFIG_FILE)

# 单元测试
test-unit:
	@echo "Running unit tests..."
	@go test ./tests/unit/... -v

# 集成测试
test-integration:
	@echo "Running integration tests..."
	@go test ./tests/integration/... -v

# 端到端测试
test-e2e:
	@echo "Running end-to-end tests..."
	@go test ./tests/e2e/... -v

# 运行所有测试
test-all: test-unit test-integration test-e2e
	@echo "All tests completed."

# 测试（向后兼容）
test: test-all

# 设置版本变量
VERSION ?= 1.0.0
IMAGE_NAME = log-system
TAR_FILE = $(IMAGE_NAME)-$(VERSION).tar

# Docker 构建与打包
.PHONY: docker-build docker-tar

# 构建 Docker 镜像
docker-build: build
	@echo "构建 Docker 镜像: $(IMAGE_NAME):$(VERSION)..."
	docker build -t $(IMAGE_NAME):$(VERSION) -f Dockerfile ..

# 将 Docker 镜像保存为 tar 文件
docker-tar: docker-build
	@echo "将镜像保存为 tar 文件: $(TAR_FILE)..."
	docker save $(IMAGE_NAME):$(VERSION) > $(TAR_FILE)
	@echo "Docker 镜像已保存为 $(TAR_FILE)"
	@echo "请将此文件和 deploy-log-system.sh 脚本一起传输到目标环境"

# 构建所有内容（包括 Docker 镜像和 tar 包）
build-all: clean build docker-tar
	@echo "构建所有内容完成!"
