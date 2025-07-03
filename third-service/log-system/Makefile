# 项目名称
APP_NAME := log-system

# 项目根目录
ROOT_DIR := $(shell pwd)

# 输出目录
BIN_DIR := $(ROOT_DIR)/bin

# 编译器设置
GOOS := linux
GOARCH := amd64

# LDFLAGS 设置
LDFLAGS := -w -s

# Docker设置
VERSION ?= 1.0.0
IMAGE_NAME := log-system
TAR_FILE := $(IMAGE_NAME)-$(VERSION).tar

# 默认目标
.DEFAULT_GOAL := build

.PHONY: build test build-image clean protobuf help

# 创建 bin 目录
$(BIN_DIR):
	@mkdir -p $(BIN_DIR)

# 生成Protobuf文件
protobuf:
	@echo "Generating Protobuf files..."
	@bash $(ROOT_DIR)/sh/protobuf.sh
	@echo "Protobuf files generated successfully."

# 编译目标
build: protobuf $(BIN_DIR)
	@echo "Building $(APP_NAME)..."
	@GOOS=$(GOOS) GOARCH=$(GOARCH) go build -ldflags "$(LDFLAGS)" -o $(BIN_DIR)/$(APP_NAME) $(ROOT_DIR)/main.go
	@echo "Build complete: $(BIN_DIR)/$(APP_NAME)"

# 运行所有测试
test:
	@echo "Running all tests for $(APP_NAME)..."
	@echo "Running sync tests..."
	@go test -v ./tests/sync_test.go || echo "Sync tests failed"
	@echo "Running error handling tests..."
	@go test -v ./tests/error_handling_test.go || echo "Error handling tests failed"
	@echo "Running partition tests..."
	@go test -v ./tests/partition_test.go || echo "Partition tests failed"
	@echo "Running performance tests..."
	@go test -v ./tests/performance_test.go -timeout 5m || echo "Performance tests failed"
	@echo "Running miscellaneous tests..."
	@go test -v ./tests/miscellaneous_test.go || echo "Miscellaneous tests failed"
	@echo "Running cleaner tests..."
	@go test -v ./tests/cleaner_test.go || echo "Cleaner tests failed"
	@echo "Running integration tests..."
	@go test -v ./tests/integration_test.go -tags=integration || echo "Integration tests failed"
	@echo "All tests completed."

# 构建Docker镜像并导出为tar包
build-image: build
	@echo "Building Docker image: $(IMAGE_NAME):$(VERSION)..."
	@docker build -t $(IMAGE_NAME):$(VERSION) -f Dockerfile .
	@echo "Saving Docker image to tar file: $(TAR_FILE)..."
	@docker save $(IMAGE_NAME):$(VERSION) > $(TAR_FILE)
	@echo "Docker image saved as $(TAR_FILE)"
	@echo "Image size: $(shell du -h $(TAR_FILE) | cut -f1)"

# 清理目标
clean:
	@echo "Cleaning build files..."
	@rm -rf $(BIN_DIR)
	@rm -rf $(ROOT_DIR)/proto/pb
	@docker rmi $(IMAGE_NAME):$(VERSION) >/dev/null 2>&1 || true
	@rm -f $(TAR_FILE) >/dev/null 2>&1 || true
	@echo "Clean complete."

# 帮助信息
help:
	@echo "Available targets:"
	@echo "  build       - Compile the binary"
	@echo "  test        - Run all tests"
	@echo "  build-image - Build Docker image and export as tar file"
	@echo "  clean       - Clean build files and images"
	@echo "  help        - Show this help message" 