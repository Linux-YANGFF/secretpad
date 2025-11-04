# 日志系统部署指南

## 快速开始

### 前置要求

- Docker 20.10+
- Docker Compose 2.0+ (可选)
- Bash 4.0+
- OpenSSL 1.1+
- 8GB+ RAM
- 50GB+ 磁盘空间

### 基础部署

1. **生成服务端证书**

```bash
cd third-service/log-system/sh
./gen_server_certs.sh -d /etc/log-system-certs/server
```

2. **添加租户**

```bash
./add-tenant.sh -t alice
./add-tenant.sh -t bob
```

3. **部署log-system**

```bash
# 使用默认配置
docker run -d --name log-system \
    --network kuscia-exchange \
    -v /etc/log-system-certs:/etc/log-system-certs \
    -e LOG_SYSTEM_AUTH_MODE=both \
    -e LOG_SYSTEM_ENABLE_CLEANUP=true \
    -p 50052:50052 \
    log-system:1.0.0
```

## 环境变量配置

### 认证配置

```bash
# 认证模式: disabled/cert_only/token_only/both
LOG_SYSTEM_AUTH_MODE=both

# 证书配置
LOG_SYSTEM_CA_CERT=/etc/log-system-certs/server/ca.crt
LOG_SYSTEM_SERVER_CERT=/etc/log-system-certs/server/server.crt
LOG_SYSTEM_SERVER_KEY=/etc/log-system-certs/server/server.key
LOG_SYSTEM_TENANT_CERTS_DIR=/etc/log-system-certs/tenants

# Token配置
LOG_SYSTEM_TOKEN_TYPE=hmac  # hmac 或 jwt
LOG_SYSTEM_HMAC_SECRET=your-secret-key
LOG_SYSTEM_TOKEN_CONFIG=/etc/log-system/tokens.json
```

### 日志清理配置

```bash
# 启用自动清理
LOG_SYSTEM_ENABLE_CLEANUP=true

# 系统日志保留90天
LOG_SYSTEM_SYSLOG_RETENTION_DAYS=90

# 管理日志保留180天
LOG_SYSTEM_ADMINLOG_RETENTION_DAYS=180

# 清理时间（小时，0-23）
LOG_SYSTEM_CLEANUP_HOUR=2

# 清理间隔
LOG_SYSTEM_CLEANUP_INTERVAL=24h
```

### 服务配置

```bash
# gRPC端口
LOG_SERVICE_PORT=50052

# 并发工作线程数
LOG_SERVICE_CONCURRENCY=10

# 健康检查端口
HEALTH_CHECK_PORT=8866
```

## Docker Compose部署

创建`docker-compose.yml`：

```yaml
version: '3.8'

services:
  # MySQL for alice
  mysql-alice:
    image: mysql:8.0
    container_name: mysql-alice
    restart: always
    networks:
      - kuscia-exchange
    environment:
      MYSQL_ROOT_PASSWORD: Bjdx@123
      MYSQL_DATABASE: logs
    volumes:
      - ~/mysql-data-alice:/var/lib/mysql
    ports:
      - "3307:3306"

  # MySQL for bob
  mysql-bob:
    image: mysql:8.0
    container_name: mysql-bob
    restart: always
    networks:
      - kuscia-exchange
    environment:
      MYSQL_ROOT_PASSWORD: Bjdx@123
      MYSQL_DATABASE: logs
    volumes:
      - ~/mysql-data-bob:/var/lib/mysql
    ports:
      - "3308:3306"

  # Log System
  log-system:
    image: log-system:1.0.0
    container_name: log-system
    restart: always
    networks:
      - kuscia-exchange
    environment:
      LOG_SYSTEM_AUTH_MODE: both
      LOG_SYSTEM_ENABLE_CLEANUP: "true"
      LOG_SYSTEM_SYSLOG_RETENTION_DAYS: 90
      LOG_SYSTEM_ADMINLOG_RETENTION_DAYS: 180
    volumes:
      - /etc/log-system-certs:/etc/log-system-certs:ro
      - /etc/log-system:/etc/log-system:ro
    ports:
      - "50052:50052"
      - "8866:8866"
    depends_on:
      - mysql-alice
      - mysql-bob

networks:
  kuscia-exchange:
    external: true
```

启动：

```bash
docker-compose up -d
```

## 客户端配置

### Java客户端示例

```java
// 配置gRPC channel
GoApiConfig config = new GoApiConfig();
config.setHost("log-system");
config.setPort(50052);
config.setCertFile("/path/to/client.crt");
config.setKeyFile("/path/to/client.key");
config.setCaCertFile("/path/to/ca.crt");
config.setToken("your-token-here");

// 创建client
GoApiClient client = new GoApiClient(config);
LogService logService = new LogServiceImpl(client);

// 写入日志
WriteAdminLogRequest request = new WriteAdminLogRequest();
// ... 设置日志内容
logService.writeAdminLogs(request);
```

## 监控和维护

### 健康检查

```bash
# HTTP健康检查
curl http://localhost:8866/health

# Prometheus指标
curl http://localhost:8866/metrics
```

### 查看日志

```bash
# 查看log-system日志
docker logs -f log-system

# 查看MySQL日志
docker logs -f mysql-alice
```

### 性能调优

```bash
# 增加并发处理能力
LOG_SERVICE_CONCURRENCY=20

# 调整MySQL连接池
MYSQL_MAX_OPEN_CONNS=50
MYSQL_MAX_IDLE_CONNS=10
```

## 故障排查

### 常见问题

**1. 证书验证失败**

```bash
# 检查证书有效期
openssl x509 -in client.crt -noout -dates

# 验证证书链
openssl verify -CAfile ca.crt client.crt
```

**2. 数据库连接失败**

```bash
# 测试连接
docker exec mysql-alice mysqladmin ping

# 检查网络
docker network inspect kuscia-exchange
```

**3. 端口被占用**

```bash
# 查找占用端口的进程
lsof -i :50052

# 或使用ss
ss -tulpn | grep 50052
```

## 升级指南

### 升级步骤

1. 备份数据

```bash
# 备份MySQL数据
docker exec mysql-alice mysqldump -u root -p logs > backup.sql

# 备份证书
tar czf certs-backup.tar.gz /etc/log-system-certs
```

2. 停止服务

```bash
docker stop log-system
```

3. 更新镜像

```bash
docker pull log-system:new-version
```

4. 启动新版本

```bash
docker run -d --name log-system \
    # ... 相同配置
    log-system:new-version
```

5. 验证

```bash
curl http://localhost:8866/health
docker logs log-system
```

## 备份和恢复

### 自动备份脚本

```bash
#!/bin/bash
# /opt/scripts/backup-logs.sh

BACKUP_DIR=/backup/logs
DATE=$(date +%Y%m%d)

# 备份MySQL
docker exec mysql-alice mysqldump -u root -pBjdx@123 logs | \
    gzip > $BACKUP_DIR/alice-logs-$DATE.sql.gz

# 保留最近30天的备份
find $BACKUP_DIR -name "*.sql.gz" -mtime +30 -delete
```

添加到crontab：

```bash
0 3 * * * /opt/scripts/backup-logs.sh
```

## 安全加固

1. 使用非root用户运行容器
2. 限制容器资源使用
3. 启用Docker日志驱动
4. 定期更新镜像
5. 实施网络隔离

## 参考资料

- [Docker官方文档](https://docs.docker.com/)
- [gRPC部署指南](https://grpc.io/docs/guides/)
- [MySQL Docker部署](https://hub.docker.com/_/mysql)



