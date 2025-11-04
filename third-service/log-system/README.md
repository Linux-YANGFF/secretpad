# Log-System

一个高性能的分布式日志管理系统，支持多租户隔离、证书+Token双重认证、自动日志分区和清理。

## 📚 文档导航

- **[部署指南](docs/DEPLOYMENT.md)** - 完整的部署流程和配置说明
- **[安全配置](docs/SECURITY.md)** - 认证机制、租户隔离和安全最佳实践
- **[日志保留策略](docs/LOG_RETENTION.md)** - 日志保留期配置和分区管理

## ✨ 核心特性

- 🔐 **双重认证**：支持mTLS证书认证和Token认证，可组合使用
- 🏢 **多租户隔离**：基于tenant_id的逻辑隔离，支持独立数据库隔离
- 🗂️ **自动分区管理**：MySQL分区表自动创建和清理过期数据
- 📊 **日志分类**：系统日志(syslog)和管理日志(adminlog)分开存储
- ⚡ **高性能**：基于go-zero框架，支持高并发日志写入
- 🐳 **容器化部署**：Docker镜像打包，一键部署

## 🚀 快速开始

### 前提条件

- Go 1.18+
- Docker
- MySQL 8.0+

### 本地开发

```bash
# 克隆代码
git clone <repository_url>
cd third-service/log-system

# 启动开发环境
docker-compose up -d

# 运行测试
make test

# 构建Docker镜像
make build-all
```

### 生产部署

详细的部署步骤请参考 [部署指南](docs/DEPLOYMENT.md)。

## 📖 完整部署指南

本文档提供了完整的 log-system 服务打包与部署流程，包括在开发环境中构建 Docker 镜像并打包，以及在生产环境中部署并连接到本地 MySQL 数据库。

## 目录

1. [前提条件](#前提条件)
2. [开发环境构建](#开发环境构建)
3. [测试](#测试)
4. [运行环境部署](#运行环境部署)
5. [配置说明](#配置说明)
6. [故障排除](#故障排除)
7. [常用操作](#常用操作)
8. [完整开发流程](#完整开发流程)

## 前提条件

### 开发环境
- Go 1.18+
- Docker
- Make
- Git

### 运行环境
- Docker
- MySQL（本地安装，非容器）

## 开发环境构建

### 1. 克隆代码仓库

```bash
git clone <repository_url>
cd third-service
```

### 2. 使用 Makefile 构建 Docker 镜像并打包

```bash
cd log-system
make build-all
```

这将执行以下步骤：
- 清理之前的构建产物
- 编译 log-system 二进制文件
- 构建 Docker 镜像
- 将 Docker 镜像保存为 tar 文件

完成后，你将获得：
- `log-system-1.0.0.tar` - Docker 镜像文件
- `deploy-log-system.sh` - 部署脚本

### 3. 测试

```bash
docker-compose up -d
make test
```

### 4. 传输文件到运行环境

将以下文件传输到运行环境：
- `log-system-1.0.0.tar`
- `deploy-log-system.sh`

可以使用 scp 或其他文件传输工具：

```bash
scp log-system-1.0.0.tar deploy-log-system.sh user@target-server:/path/to/destination/
```

## 运行环境部署

### 1. 准备

确保目标环境满足以下条件：
- Docker 已安装并正常运行
- MySQL 已安装并启动（在本地，非容器）
- MySQL 已创建名为 `logs` 的数据库（或您指定的其他数据库名）
- MySQL 允许本地连接

### 2. 一键部署

在运行环境中，执行部署脚本：

```bash
chmod +x deploy-log-system.sh
./deploy-log-system.sh
```

部署脚本将：
1. 检查必要的环境条件
2. 加载 Docker 镜像
3. 检测并配置 MySQL 连接
4. 创建必要的配置文件
5. 停止并移除现有的 log-system 容器（如果存在）
6. 启动新的 log-system 容器
7. 检查容器运行状态
8. 显示使用说明

### 3. 验证部署

部署完成后，可以使用以下方式验证服务是否正常运行：

```bash
# 检查容器状态
docker ps | grep log-system

# 查看容器日志
docker logs log-system

# 测试 gRPC 服务（如果安装了 grpcurl）
grpcurl -plaintext localhost:50052 grpc.health.v1.Health/Check

# 测试 HTTP 服务
curl http://localhost:9001/health

# 查看指标
curl http://localhost:9091/metrics
```

## 4. 配置说明

### 4.1 配置文件位置

主配置文件位于：`/etc/log-system/log-system.yaml`

### 4.2 重要配置参数

| 参数 | 说明 | 默认值 |
|------|------|--------|
| mysql.host | MySQL 主机地址 | localhost |
| mysql.port | MySQL 端口 | 3306 |
| mysql.user | MySQL 用户名 | root |
| mysql.password | MySQL 加密密码 | (加密的默认密码) |
| mysql.database | MySQL 数据库名 | logs |
| encryptionKey | 用于密码加密的密钥 | my-secret-key-123456789- |
| logLevel | 日志级别 | info |

### 4.3 修改配置

修改配置后需要重启容器：

```bash
# 修改配置文件
sudo vi /etc/log-system/log-system.yaml

# 重启容器
docker restart log-system
```

## 5. 故障排除

### 5.1 MySQL 连接问题

1. **错误：无法连接到 MySQL**

   **解决方案**：
   - 确认 MySQL 服务是否正在运行: `systemctl status mysql`
   - 检查 MySQL 是否监听正确的地址和端口:
     ```bash
     sudo netstat -tlnp | grep mysql
     ```
   - 确认 MySQL 允许从容器网络访问:
     ```sql
     -- 在 MySQL 中执行
     CREATE USER 'root'@'%' IDENTIFIED BY 'your_password';
     GRANT ALL PRIVILEGES ON *.* TO 'root'@'%';
     FLUSH PRIVILEGES;
     ```
   - 检查 MySQL 配置文件中的 `bind-address` 设置:
     ```bash
     sudo grep bind-address /etc/mysql/mysql.conf.d/mysqld.cnf
     ```
     确保设置为 `bind-address = 0.0.0.0` 或已注释掉

2. **错误：MySQL 认证失败**

   **解决方案**：
   - 确认用户名和密码正确
   - 检查加密密钥是否正确
   - 尝试手动连接 MySQL 验证凭据:
     ```bash
     mysql -h localhost -u root -p
     ```

### 5.2 容器启动问题

1. **错误：容器无法启动**

   **解决方案**：
   - 查看容器日志: `docker logs log-system`
   - 检查配置文件权限: `ls -la /etc/log-system/`
   - 确认端口未被占用: `netstat -tlnp | grep -E '50052|9001|9091'`

2. **错误：端口被占用**

   **解决方案**：
   - 查找占用端口的进程:
     ```bash
     sudo lsof -i :50052
     sudo lsof -i :9001
     sudo lsof -i :9091
     ```
   - 停止占用端口的进程或修改 log-system 配置使用其他端口

## 6. 常用操作

### 6.1 容器管理

```bash
# 查看容器状态
docker ps -a | grep log-system

# 查看容器日志
docker logs -f log-system

# 停止容器
docker stop log-system

# 启动容器
docker start log-system

# 重启容器
docker restart log-system

# 移除容器（需先停止）
docker rm log-system
```

### 6.2 数据库操作

```bash
# 手动连接 MySQL 数据库
mysql -h localhost -u root -p logs

# 查看 logs 数据库中的表
mysql -u root -p -e "USE logs; SHOW TABLES;"

# 备份日志数据
mysqldump -u root -p logs > logs_backup.sql
```

### 6.3 处理容器崩溃

如果容器持续崩溃，可以尝试：

1. 检查并修复日志配置:
   ```bash
   sudo vi /etc/log-system/log-system.yaml
   ```

2. 以调试模式启动容器:
   ```bash
   docker run -it --rm \
     -v /etc/log-system:/etc/log-system \
     -e LOG_LEVEL=debug \
     log-system:1.0.0 /bin/sh
   ```

3. 重新部署容器:
   ```bash
   ./deploy-log-system.sh
   ```

如有其他问题，请联系系统管理员或查阅项目文档。
```

## 7. 完整开发流程

1. 在开发环境执行：
```bash
cd third-service/log-system
make build-all  # 创建 tar 包和部署脚本
```

2. 将生成的文件传输到运行环境：
```bash
scp log-system-1.0.0.tar deploy-log-system.sh user@target-server:/tmp/
```

3. 在运行环境执行：
```bash
cd /tmp
chmod +x deploy-log-system.sh
./deploy-log-system.sh  # 一键部署
```