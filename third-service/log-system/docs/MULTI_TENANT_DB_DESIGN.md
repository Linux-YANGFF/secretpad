# 多租户数据库隔离方案设计

## 概述

本文档描述log-system的多租户数据库隔离方案，采用Database级别隔离策略，平衡安全性和运维成本。

## 隔离方案对比

### 方案A：完全物理隔离
- **描述**：每个租户独立MySQL实例
- **优点**：最高安全性，完全性能隔离
- **缺点**：运维成本高，资源利用率低
- **适用场景**：金融、医疗等高安全需求场景

### 方案B：Database级别隔离 ⭐ 推荐
- **描述**：共享MySQL实例，每个租户独立database
- **优点**：良好的安全性，适度的性能隔离，易于管理
- **缺点**：共享实例可能存在noisy neighbor问题
- **适用场景**：一般企业SaaS场景

### 方案C：Schema级别隔离
- **描述**：共享database，使用schema区分
- **优点**：资源利用率高
- **缺点**：MySQL不支持schema，仅PostgreSQL可用
- **适用场景**：不适用于当前技术栈

## 选定方案：Database级别隔离

### 架构设计

```
MySQL Instance (共享)
├── logs_control (主控数据库)
│   └── tenant_registry (租户注册表)
├── logs_tenant_alice (租户A数据库)
│   ├── syslog (分区表)
│   └── adminlog (分区表)
└── logs_tenant_bob (租户B数据库)
    ├── syslog (分区表)
    └── adminlog (分区表)
```

### 核心组件

#### 1. 租户注册表 (logs_control.tenant_registry)

```sql
CREATE TABLE tenant_registry (
    tenant_id VARCHAR(100) PRIMARY KEY,
    database_name VARCHAR(100) NOT NULL UNIQUE,
    status ENUM('active', 'suspended', 'deleted') DEFAULT 'active',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    syslog_retention_days INT DEFAULT 90,
    adminlog_retention_days INT DEFAULT 180,
    max_storage_gb INT DEFAULT 100,
    INDEX idx_status (status),
    INDEX idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

#### 2. 租户数据库管理器 (TenantDBManager)

```go
type TenantDBManager struct {
    controlDB     sqlx.SqlConn          // 主控数据库连接
    tenantDBs     map[string]sqlx.SqlConn // 租户数据库连接池
    config        *TenantDBConfig
    mu            sync.RWMutex
}

type TenantInfo struct {
    TenantID             string
    DatabaseName         string
    Status               string
    SyslogRetentionDays  int
    AdminlogRetentionDays int
}
```

**主要功能：**
- `GetTenantDB(tenantID string) (sqlx.SqlConn, error)` - 获取租户数据库连接
- `CreateTenant(tenantID string) error` - 创建新租户数据库
- `DeleteTenant(tenantID string) error` - 删除租户数据库
- `SuspendTenant(tenantID string) error` - 暂停租户
- `RefreshConnections() error` - 刷新连接池

#### 3. LogModel 改造

```go
type LogModel struct {
    // 移除单一conn，改用管理器
    dbManager *TenantDBManager
}

func (m *LogModel) BatchWriteSysLogs(ctx context.Context, tenantID string, logs []WriteSysLogParams) error {
    // 1. 从context或参数获取tenantID
    // 2. 通过dbManager获取租户专属数据库连接
    tenantDB, err := m.dbManager.GetTenantDB(tenantID)
    if err != nil {
        return err
    }
    // 3. 使用租户数据库连接执行操作
    // ... 原有写入逻辑
}
```

### 数据流程

#### 1. 租户创建流程

```
1. 管理员调用 CreateTenant("alice")
2. TenantDBManager:
   a. 在控制数据库中注册租户
   b. 创建租户专属database: logs_tenant_alice
   c. 在租户database中创建表结构（syslog, adminlog）
   d. 设置分区表
   e. 初始化连接池
3. 返回成功
```

#### 2. 日志写入流程

```
1. gRPC请求到达 → AuthInterceptor认证
2. 提取tenantID → 注入到context
3. LogService.WriteSysLog(ctx, request)
4. LogModel从context获取tenantID
5. TenantDBManager.GetTenantDB(tenantID)
6. 使用租户专属连接写入数据
```

#### 3. 日志查询流程

```
1. gRPC请求到达 → AuthInterceptor认证
2. 提取tenantID → 注入到context
3. LogService.QuerySysLogs(ctx, request)
4. LogModel从context获取tenantID
5. TenantDBManager.GetTenantDB(tenantID)
6. 使用租户专属连接查询数据
```

### 配置变更

#### log-system.yaml 配置增强

```yaml
mysql:
  # 主控数据库配置
  control:
    host: "localhost"
    port: "3306"
    user: "root"
    password: "encrypted_password"
    database: "logs_control"
    
  # 租户数据库配置模板
  tenant:
    host: "localhost"  # 所有租户共享同一实例
    port: "3306"
    user: "root"
    password: "encrypted_password"
    database_prefix: "logs_tenant_"  # 租户数据库名前缀
    max_open_conns: 10
    max_idle_conns: 5
    conn_max_lifetime: "60s"

# 租户管理配置
tenant:
  auto_create_db: true  # 首次认证时自动创建数据库
  default_syslog_retention: 90  # 默认系统日志保留天数
  default_adminlog_retention: 180  # 默认管理日志保留天数
```

### 安全考虑

#### 1. 访问控制
- ✅ 认证层：mTLS/Token双重认证确保租户身份
- ✅ 数据层：物理数据库隔离，无法跨库访问
- ✅ 应用层：Context传递tenantID，所有操作验证

#### 2. 资源隔离
- ✅ 存储隔离：每个租户独立database
- ✅ 连接池隔离：每个租户独立连接池
- ⚠️ CPU/Memory隔离：共享MySQL实例（可通过资源限制缓解）

#### 3. 防御措施
- ✅ SQL注入防护：使用参数化查询
- ✅ 连接池泄漏：超时和最大连接数限制
- ✅ 存储配额：tenant_registry中设置max_storage_gb

### 实施步骤

#### Phase 2.2.1: 创建主控数据库和表结构
1. 创建 `db/migration/V2__create_control_database.sql`
2. 定义tenant_registry表结构

#### Phase 2.2.2: 实现TenantDBManager
1. 创建 `model/tenant_db_manager.go`
2. 实现连接池管理
3. 实现租户CRUD操作

#### Phase 2.2.3: 改造LogModel
1. 修改 `model/log_model.go`
2. 移除单一conn，改用dbManager
3. 所有方法增加tenantID参数

#### Phase 2.2.4: 改造Service层
1. 修改 `service/service.go`
2. 从context提取tenantID
3. 传递tenantID到Model层

#### Phase 2.2.5: 租户管理工具
1. 更新 `sh/add-tenant.sh` - 创建数据库
2. 更新 `sh/remove-tenant.sh` - 删除数据库
3. 创建 `sh/list-tenants.sh` - 列出所有租户

### 运维指南

#### 创建租户
```bash
./sh/add-tenant.sh alice
# 自动完成：
# 1. 在tenant_registry注册
# 2. 创建logs_tenant_alice数据库
# 3. 初始化表结构和分区
# 4. 生成证书和token
```

#### 删除租户
```bash
./sh/remove-tenant.sh alice
# 执行：
# 1. 标记为deleted状态
# 2. 备份数据
# 3. 删除数据库（可选）
```

#### 数据迁移
```bash
# 备份租户数据
mysqldump -u root -p logs_tenant_alice > alice_backup.sql

# 恢复到新实例
mysql -u root -p -h new_host -e "CREATE DATABASE logs_tenant_alice"
mysql -u root -p -h new_host logs_tenant_alice < alice_backup.sql
```

### 监控指标

#### 1. 租户级别指标
- 数据库大小：`SELECT SUM(data_length + index_length) FROM information_schema.tables WHERE table_schema = 'logs_tenant_alice'`
- 连接数：每个租户连接池活跃连接数
- 日志写入速率：QPS per tenant

#### 2. 系统级别指标
- 总租户数：`SELECT COUNT(*) FROM tenant_registry WHERE status='active'`
- 总数据库大小：所有租户数据库大小总和
- 连接池健康度：空闲/活跃连接比例

### 迁移策略

#### 从当前单库迁移到多库

```sql
-- 1. 备份现有数据
CREATE TABLE syslog_backup AS SELECT * FROM syslog;
CREATE TABLE adminlog_backup AS SELECT * FROM adminlog;

-- 2. 按tenant_id拆分数据
CREATE DATABASE logs_tenant_alice;
USE logs_tenant_alice;
-- 创建表结构
SOURCE V1__create_partition_log_tables.sql;
-- 迁移数据
INSERT INTO syslog SELECT * FROM logs.syslog WHERE tenant_id = 'alice';
INSERT INTO adminlog SELECT * FROM logs.adminlog WHERE tenant_id = 'alice';

-- 3. 重复上述步骤为每个租户创建数据库

-- 4. 验证数据完整性
SELECT tenant_id, COUNT(*) FROM logs.syslog GROUP BY tenant_id;
-- 对比新数据库中的数量
SELECT COUNT(*) FROM logs_tenant_alice.syslog;

-- 5. 确认无误后，删除旧表
DROP TABLE logs.syslog;
DROP TABLE logs.adminlog;
```

### 性能优化

#### 1. 连接池优化
- 根据租户活跃度动态调整连接数
- 空闲超时自动回收连接
- 预热热门租户连接

#### 2. 查询优化
- 继续使用分区表优化时间范围查询
- 为高频租户创建专用只读副本
- 使用连接池复用减少建立连接开销

#### 3. 存储优化
- 定期压缩和归档历史数据
- 为大租户单独配置存储
- 使用SSD提升I/O性能

### 故障恢复

#### 场景1：租户数据库损坏
```bash
# 1. 将租户标记为suspended
# 2. 从备份恢复
# 3. 验证数据完整性
# 4. 恢复为active
```

#### 场景2：主控数据库故障
```bash
# 1. 主控数据库有定期备份
# 2. 恢复tenant_registry表
# 3. 重新初始化连接池
```

## 总结

Database级别隔离方案提供了：
- ✅ **高安全性**：物理数据库隔离，防止跨租户数据泄露
- ✅ **良好性能**：每个租户独立连接池，减少资源竞争
- ✅ **易于管理**：统一的MySQL实例，降低运维复杂度
- ✅ **灵活扩展**：可独立备份、迁移、扩容租户
- ⚠️ **适度成本**：需要管理多个数据库，但共享实例降低硬件成本

该方案适合大多数企业级SaaS场景，在安全性和成本之间取得良好平衡。



