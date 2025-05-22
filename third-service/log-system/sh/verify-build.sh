#!/bin/bash
# 验证docker镜像构建结果脚本

set -e

IMAGE_NAME=log-system
VERSION=${1:-1.0.0}
FULL_IMAGE_NAME=${IMAGE_NAME}:${VERSION}

echo "验证镜像 $FULL_IMAGE_NAME 构建结果..."

# 检查镜像是否存在
if ! docker image inspect $FULL_IMAGE_NAME &>/dev/null; then
  echo "错误: 镜像 $FULL_IMAGE_NAME 不存在!"
  exit 1
fi

# 创建临时容器检查文件
echo "正在创建临时容器检查迁移文件..."
CONTAINER_ID=$(docker create $FULL_IMAGE_NAME)

# 列出迁移文件
echo "检查SQL迁移文件..."
docker cp $CONTAINER_ID:/etc/log-system/db/migration /tmp/migration-check

echo "迁移目录内容:"
ls -la /tmp/migration-check

# 验证V1文件存在并包含正确的表结构
if grep -q "syslog_core" /tmp/migration-check/V1*.sql; then
  echo "错误: V1脚本仍包含旧的表结构定义(syslog_core)!"
  exit 1
elif ! grep -q "CREATE TABLE IF NOT EXISTS syslog" /tmp/migration-check/V1*.sql; then
  echo "错误: V1脚本不包含新的表结构(syslog)!"
  exit 1
fi

# 确保不存在V2迁移文件
if ls /tmp/migration-check/V2*.sql &>/dev/null; then
  echo "错误: 不应存在V2迁移文件!"
  exit 1
fi

# 检查是否存在DELIMITER语句
if grep -q "DELIMITER" /tmp/migration-check/*.sql; then
  echo "警告: 检测到SQL文件中存在DELIMITER语法，可能导致初始化失败!"
  grep -l "DELIMITER" /tmp/migration-check/*.sql
  exit 1
fi

# 清理
docker rm $CONTAINER_ID
rm -rf /tmp/migration-check

echo "验证通过: 镜像包含正确的迁移文件!"
exit 0 