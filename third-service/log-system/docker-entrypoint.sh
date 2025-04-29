#!/bin/sh
# 文件名: docker-entrypoint.sh

set -e

# 检测环境类型
if [ "$DEPLOYMENT_ENV" = "local" ]; then
  # 本地环境使用默认配置
  echo "Using local configuration"
  cp /etc/log-system/log-system-local.yaml /etc/log-system/log-system.yaml
elif [ "$DEPLOYMENT_ENV" = "docker" ]; then
  # Docker环境使用Docker专用配置
  echo "Using Docker configuration"
  cp /etc/log-system/log-system-docker.yaml /etc/log-system/log-system.yaml
fi

# 执行原始命令
exec /usr/local/bin/log-system -f /etc/log-system/log-system.yaml