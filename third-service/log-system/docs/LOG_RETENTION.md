# 日志保留和清理策略文档

## 概述

日志系统实现了自动化的日志保留和清理机制，通过MySQL分区表和定期清理任务，确保日志数据不会无限增长，同时满足合规要求。

## 保留策略

### 默认保留期

| 日志类型 | 保留期 | 环境变量 |
|---------|--------|----------|
| 系统日志 (syslog) | 90天 | `LOG_SYSTEM_SYSLOG_RETENTION_DAYS` |
| 管理日志 (adminlog) | 180天 | `LOG_SYSTEM_ADMINLOG_RETENTION_DAYS` |

### 自定义保留期

可以通过环境变量自定义保留期：

```bash
# 系统日志保留180天
export LOG_SYSTEM_SYSLOG_RETENTION_DAYS=180

# 管理日志保留365天
export LOG_SYSTEM_ADMINLOG_RETENTION_DAYS=365
```

### 合规要求

不同行业的合规要求可能不同：

- **金融行业**: 通常要求保留7-10年
- **医疗行业**: HIPAA要求至少6年
- **一般企业**: SOC2建议至少90天

根据您的合规要求调整保留期。

## 分区管理

### 分区策略

日志表使用按月分区的RANGE分区：

```sql
PARTITION BY RANGE (TO_DAYS(log_time)) (
    PARTITION p_history VALUES LESS THAN (TO_DAYS('2024-05-01')),
    PARTITION p_202405 VALUES LESS THAN (TO_DAYS('2024-06-01')),
    PARTITION p_202406 VALUES LESS THAN (TO_DAYS('2024-07-01')),
    ...
    PARTITION p_future VALUES LESS THAN MAXVALUE
)
```

### 分区命名规则

- `p_history`: 历史分区（2024-05之前）
- `p_YYYYMM`: 月度分区（如p_202411表示2024年11月）
- `p_future`: 未来分区（MAXVALUE）

### 自动分区创建

系统会自动创建未来3个月的分区，防止数据写入失败。

## 清理机制

### 清理时间

**默认清理时间:** 每天凌晨2点

**自定义清理时间:**
```bash
# 设置清理时间为凌晨3点
export LOG_SYSTEM_CLEANUP_HOUR=3

# 设置清理间隔为12小时
export LOG_SYSTEM_CLEANUP_INTERVAL=12h
```

### 清理流程

1. **分区识别**: 识别所有月度分区
2. **过期判断**: 检查分区是否超过保留期
3. **保护机制**: 保留最近2个分区（防止误删）
4. **执行删除**: DROP PARTITION删除过期分区
5. **分区创建**: 创建未来分区

### 清理日志

```
[INFO] 开始定期清理表 syslog 的日志数据
[INFO] 清理表 syslog 的过期数据，保留期：90天，过期界限日期：2024-08-01
[INFO] 删除过期分区 p_202407 (早于 202408)
[INFO] 已清理 1 个过期分区
[INFO] 共加载 1 个租户证书
```

## 手动清理

### 立即执行清理

如果需要立即执行清理而不是等待定时任务：

```bash
# 连接到数据库
docker exec -it <mysql-container> mysql -u root -p

# 手动删除过期分区
ALTER TABLE syslog DROP PARTITION p_202401;
ALTER TABLE adminlog DROP PARTITION p_202401;
```

### 清理特定分区

```sql
-- 查看当前分区
SELECT 
    PARTITION_NAME,
    PARTITION_EXPRESSION,
    PARTITION_DESCRIPTION,
    TABLE_ROWS
FROM information_schema.PARTITIONS
WHERE TABLE_SCHEMA = 'logs' AND TABLE_NAME = 'syslog'
ORDER BY PARTITION_ORDINAL_POSITION;

-- 删除特定分区
ALTER TABLE syslog DROP PARTITION p_202403;
```

## 性能优化

### 查询优化

分区剪枝可以显著提升查询性能：

```sql
-- 好的查询（会使用分区剪枝）
SELECT * FROM syslog 
WHERE log_time BETWEEN '2024-11-01' AND '2024-11-30'
AND tenant_id = 'alice';

-- 差的查询（无法使用分区剪枝）
SELECT * FROM syslog 
WHERE DATE_FORMAT(log_time, '%Y-%m') = '2024-11';
```

### 索引策略

主键必须包含分区键：

```sql
PRIMARY KEY (id, log_time)
```

二级索引应包含常用查询字段：

```sql
KEY idx_time_service_level (log_time, service_name, level)
KEY idx_tenant_time (tenant_id, log_time)
```

## 监控和告警

### 监控指标

建议监控以下指标：

1. **分区数量**: 避免分区过多影响性能
2. **最旧分区日期**: 确保清理正常运行
3. **表大小**: 监控数据增长趋势
4. **清理失败次数**: 及时发现问题

### 查询监控数据

```sql
-- 检查分区数量
SELECT TABLE_NAME, COUNT(*) as partition_count
FROM information_schema.PARTITIONS
WHERE TABLE_SCHEMA = 'logs'
GROUP BY TABLE_NAME;

-- 检查最旧的分区
SELECT TABLE_NAME, MIN(PARTITION_DESCRIPTION) as oldest_partition
FROM information_schema.PARTITIONS
WHERE TABLE_SCHEMA = 'logs' 
AND PARTITION_NAME != 'p_history'
AND PARTITION_NAME != 'p_future'
GROUP BY TABLE_NAME;

-- 检查表大小
SELECT 
    TABLE_NAME,
    ROUND(SUM(DATA_LENGTH + INDEX_LENGTH) / 1024 / 1024, 2) AS size_mb
FROM information_schema.PARTITIONS
WHERE TABLE_SCHEMA = 'logs'
GROUP BY TABLE_NAME;
```

### 告警配置

推荐配置以下告警：

- 分区数量超过50个
- 最旧分区超过保留期+30天
- 清理任务连续3次失败
- 磁盘使用率超过80%

## 备份策略

### 备份建议

在删除分区前：

1. **全量备份**: 定期进行全量备份
2. **增量备份**: 每天进行增量备份
3. **分区备份**: 在删除前备份分区数据

### 备份脚本示例

```bash
#!/bin/bash
# 备份即将过期的分区

MYSQL_CONTAINER="mysql-alice"
BACKUP_DIR="/backup/logs"
DATE=$(date +%Y%m%d)

# 备份指定分区
docker exec $MYSQL_CONTAINER mysqldump \
    -u root -p logs \
    syslog --no-create-info \
    --where="TO_DAYS(log_time) >= TO_DAYS('2024-01-01') 
             AND TO_DAYS(log_time) < TO_DAYS('2024-02-01')" \
    > $BACKUP_DIR/syslog_p_202401_$DATE.sql
```

## 数据归档

### 归档策略

对于需要长期保留的数据，可以归档到冷存储：

1. **导出数据**: 导出即将删除的分区数据
2. **压缩存储**: 压缩后存储到对象存储（S3、OSS等）
3. **建立索引**: 维护归档数据索引便于查询
4. **定期审计**: 定期审计归档数据完整性

### 归档脚本示例

```bash
#!/bin/bash
# 归档过期日志到S3

PARTITION="p_202401"
EXPORT_FILE="/tmp/${PARTITION}.sql"

# 导出数据
docker exec $MYSQL_CONTAINER mysqldump \
    -u root -p logs syslog --no-create-info \
    --where="..." > $EXPORT_FILE

# 压缩
gzip $EXPORT_FILE

# 上传到S3
aws s3 cp ${EXPORT_FILE}.gz s3://my-log-archive/logs/

# 删除本地文件
rm ${EXPORT_FILE}.gz
```

## 故障排查

### 清理失败

**症状**: 分区未被删除，日志显示清理失败

**可能原因:**
1. 数据库连接失败
2. 权限不足
3. 分区被锁定
4. 磁盘空间不足

**解决方法:**
```bash
# 检查数据库连接
docker exec mysql-container mysqladmin ping

# 检查权限
SHOW GRANTS FOR 'user'@'host';

# 检查锁定
SHOW OPEN TABLES WHERE In_use > 0;

# 检查磁盘空间
df -h
```

### 分区创建失败

**症状**: 新数据写入失败，提示分区不存在

**解决方法:**
```sql
-- 手动创建缺失的分区
ALTER TABLE syslog ADD PARTITION (
    PARTITION p_202412 VALUES LESS THAN (TO_DAYS('2025-01-01'))
);

-- 重新组织未来分区
ALTER TABLE syslog REORGANIZE PARTITION p_future INTO (
    PARTITION p_202412 VALUES LESS THAN (TO_DAYS('2025-01-01')),
    PARTITION p_future VALUES LESS THAN MAXVALUE
);
```

## 最佳实践

1. ✅ **定期监控**: 每周检查清理日志
2. ✅ **测试清理**: 在测试环境先验证清理逻辑
3. ✅ **备份优先**: 在清理前确保备份完整
4. ✅ **分阶段清理**: 不要一次删除太多分区
5. ✅ **文档记录**: 记录清理策略和时间表

## 参考资料

- [MySQL分区表文档](https://dev.mysql.com/doc/refman/8.0/en/partitioning.html)
- [日志保留最佳实践](https://www.loggly.com/blog/log-retention-best-practices/)



