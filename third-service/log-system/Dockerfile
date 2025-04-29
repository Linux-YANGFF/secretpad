# 使用本地已有的 golang 镜像
FROM golang:1.23-alpine AS builder

# 注释掉代理设置，因为已有本地镜像
ENV http_proxy=http://172.16.20.240:8010
ENV https_proxy=http://172.16.20.240:8010

# 但如果构建过程中需要下载依赖，可能仍需代理
# 如果需要，请取消下面两行的注释并设置正确的凭据
# ENV http_proxy=http://用户名:密码@172.16.20.240:8010
# ENV https_proxy=http://用户名:密码@172.16.20.240:8010
ENV GOPROXY=https://goproxy.cn,direct
ENV GO111MODULE=on

# 设置工作目录
WORKDIR /app

# 安装依赖 - 添加bash
RUN apk add --no-cache make protoc protobuf-dev git bash

# 先复制 go.mod 和 go.sum 文件（如果存在）
COPY go.mod go.sum* ./

# 下载依赖
RUN go mod download

# 复制源代码
COPY . .

# 进入 log-system 目录并构建
# 使用 -mod=mod 强制使用 go.mod 中的依赖
RUN cd log-system && GOOS=linux GOARCH=amd64 go build -mod=mod -ldflags "-w -s" -o /app/bin/log-system main.go

# 使用本地已有的 alpine 镜像
FROM alpine:latest

# 安装运行时依赖
RUN apk add --no-cache ca-certificates tzdata

# 设置时区
ENV TZ=Asia/Shanghai

# 创建配置目录
RUN mkdir -p /etc/log-system

# 从构建阶段复制二进制文件
COPY --from=builder /app/bin/log-system /usr/local/bin/log-system
COPY --from=builder /app/log-system/etc/log-system.yaml /etc/log-system/log-system.yaml

# 设置工作目录
WORKDIR /usr/local/bin

# 暴露服务端口
EXPOSE 50052

# 健康检查
HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
  CMD grpc_health_probe -addr=localhost:50052 || exit 1

# 复制启动脚本
COPY ./log-system/docker-entrypoint.sh /usr/local/bin/
RUN chmod +x /usr/local/bin/docker-entrypoint.sh

# 复制所有配置文件
COPY ./log-system/etc/log-system*.yaml /etc/log-system/

# 入口点改为启动脚本
ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
