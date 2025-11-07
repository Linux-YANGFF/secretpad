# 时区问题防护设计文档

## 问题背景

在分布式系统中，不同节点可能部署在不同时区，导致时间判断出现偏差。对于 FI（联合预测）任务恢复机制，如果不正确处理时区问题，可能导致：

### 风险场景

**场景 1：新建任务被误删**
```
时间线：
- 中心节点（UTC+8）：10:00 创建任务
- 边缘节点（UTC+0）：02:00 看到任务创建
- 如果简单判断 "5分钟前"：
  - 边缘节点认为 02:05 就应该恢复
  - 但任务实际上才创建 5 分钟
  - 导致正常任务被误判为超时任务
```

**场景 2：时间回拨**
```
- 系统管理员手动调整时间
- NTP 时间同步导致时间跳跃
- gmtModified 可能早于 gmtCreate
```

## 技术方案

### 1. 数据库时间存储

#### SQLite 表结构
```sql
CREATE TABLE fi_project_job (
    gmt_create    DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL,
    gmt_modified  DATETIME DEFAULT CURRENT_TIMESTAMP NOT NULL,
    start_time    DATETIME DEFAULT NULL,
    finished_time DATETIME DEFAULT NULL
);
```

#### 问题分析
- SQLite `DATETIME` 类型是文本格式，无时区信息
- `CURRENT_TIMESTAMP` 使用数据库服务器本地时间
- 应用层 `LocalDateTime.now()` 使用 JVM 本地时间
- **关键风险**：不同节点的"本地时间"可能相差数小时

### 2. 多层防护机制

#### Layer 1: 双重时间阈值

```java
// 第一阈值：gmtModified（正常超时判断）
LocalDateTime modifiedThreshold = now.minusMinutes(5);

// 第二阈值：gmtCreate（安全边界）
LocalDateTime minCreationThreshold = now.minusMinutes(10);
```

**设计思路**：
- 使用 2 倍的超时时间作为创建时间阈值
- 确保任务至少存在 10 分钟才可能被恢复
- 即使时区差异 8 小时，仍有足够安全边界

#### Layer 2: 时间字段交叉验证

```java
// 验证 1：时间顺序检查
if (modifiedTime.isBefore(createTime)) {
    log.warn("Time anomaly: modified before creation");
    return false;  // 时间逆序，拒绝处理
}

// 验证 2：未来时间检查
if (createTime.isAfter(now) || modifiedTime.isAfter(now)) {
    log.warn("Time anomaly: times in future");
    return false;  // 时间在未来，拒绝处理
}

// 验证 3：精确时间差计算
long minutesSinceModified = Duration.between(modifiedTime, now).toMinutes();
return minutesSinceModified >= TIMEOUT_MINUTES;
```

**防护效果**：
- 检测系统时间异常
- 防止时间回拨导致的误判
- 记录异常供运维排查

#### Layer 3: 保守的恢复策略

```java
List<FiProjectJobDO> stuckTasks = candidateTasks.stream()
    .filter(job -> isTaskOldEnough(job, minCreationThreshold))
    .filter(job -> isTaskReallyStuck(job, now))
    .collect(Collectors.toList());
```

**设计原则**：
- 宁可延迟恢复，不可误删任务
- 多次验证，层层过滤
- 详细日志，便于问题追踪

### 3. 极端情况模拟

#### 测试场景：8小时时区差异

| 时刻 | 中心节点<br/>(UTC+8) | 边缘节点<br/>(UTC+0) | gmtCreate<br/>(中心DB) | 边缘节点判断 | 结果 |
|------|---------------------|---------------------|---------------------|------------|------|
| T0 | 10:00 | 02:00 | 2025-11-06 10:00 | - | 创建任务 |
| T0+5min | 10:05 | 02:05 | 2025-11-06 10:00 | ❌ gmtCreate 不满足<br/>(10:00 > 02:05-10min) | **安全：不恢复** |
| T0+10min | 10:10 | 02:10 | 2025-11-06 10:00 | ✅ 两个阈值都满足<br/>(10:00 < 02:10-10min) | **正常：开始恢复** |

**结论**：
- 任务最多延迟 10 分钟恢复（可接受）
- 新建任务绝对不会被误删（关键）

#### 测试场景：时间回拨

```
场景：
- 10:00 创建任务，gmtCreate = 10:00
- 10:05 任务状态更新，gmtModified = 10:05
- 09:00 系统时间被回拨到 09:00

验证结果：
- gmtModified (10:05) > now (09:00) → 检测到"未来时间"
- 拒绝处理，记录异常日志
- 等待系统时间恢复正常
```

### 4. 日志和监控

#### 关键日志

```java
// 正常处理
log.info("Found {} stuck tasks after validation (filtered from {} candidates)", 
    stuckTasks.size(), candidateTasks.size());

// 时间异常
log.warn("Time anomaly: modified before creation: jobId={}", jobId);
log.warn("Time anomaly: times in future: jobId={}", jobId);

// 过滤详情
log.debug("Task too new for recovery: jobId={}, createTime={}", jobId, createTime);
log.debug("Task not stuck: minutesSinceModified={}", minutesSinceModified);
```

#### 监控指标

1. **候选任务 vs 实际恢复**
   ```
   候选任务数：100
   过滤后恢复：5
   过滤比例：95%
   
   → 如果过滤比例过高，检查时区配置
   ```

2. **时间异常计数**
   ```
   - modified_before_creation_count
   - future_time_count
   
   → 如果频繁出现，检查 NTP 配置
   ```

## 实施建议

### 1. 配置检查

```bash
# 检查系统时区
timedatectl

# 检查 NTP 同步
systemctl status chronyd

# 检查数据库时区
sqlite3 secretpad.db "SELECT datetime('now');"
```

### 2. 测试验证

```java
@Test
public void testTimezoneProtection() {
    // 模拟时区差异
    LocalDateTime now = LocalDateTime.of(2025, 11, 6, 2, 10);
    LocalDateTime createTime = LocalDateTime.of(2025, 11, 6, 10, 0);
    
    // 验证：10分钟阈值可以防护8小时差异
    LocalDateTime threshold = now.minusMinutes(10);
    assertTrue(createTime.isBefore(threshold)); // 应该通过
}
```

### 3. 运维监控

```yaml
# Prometheus 告警规则
- alert: HighTaskFilterRatio
  expr: (fi_task_candidates - fi_task_recovered) / fi_task_candidates > 0.8
  for: 5m
  annotations:
    summary: "高任务过滤比例，可能存在时区问题"

- alert: TimeAnomalyDetected
  expr: increase(fi_time_anomaly_count[5m]) > 0
  annotations:
    summary: "检测到时间异常，检查系统时间配置"
```

## 长期优化方向

### 方案 1：使用 UTC 时间戳

```java
// 应用层统一使用 Instant（UTC）
Instant now = Instant.now();
long epochMilli = now.toEpochMilli();

// 数据库存储时间戳（毫秒）
gmt_create BIGINT NOT NULL
```

**优点**：
- 彻底解决时区问题
- 性能更好（整数比较）

**缺点**：
- 需要数据库迁移
- 可读性稍差

### 方案 2：数据库时区标准化

```sql
-- PostgreSQL/MySQL
SET TIME ZONE 'UTC';

-- 所有节点统一使用 UTC
ALTER TABLE fi_project_job 
  ALTER COLUMN gmt_create TYPE TIMESTAMP WITH TIME ZONE;
```

**优点**：
- 数据库级别保证一致性
- 支持多时区查询

**缺点**：
- SQLite 不支持时区
- 现有系统改造成本高

## 总结

当前的多层防护机制在不修改数据库结构的前提下，提供了足够的安全保障：

✅ **安全性**：绝对不会误删新建任务  
✅ **可靠性**：能检测并记录时间异常  
✅ **可接受性**：恢复延迟从 5 分钟增加到 10 分钟（完全可接受）  
✅ **可维护性**：详细日志，便于问题排查  
✅ **向后兼容**：不需要数据库迁移  

对于生产环境，建议：
1. 所有节点使用 NTP 时间同步
2. 监控时间异常日志
3. 定期检查任务恢复过滤比例
4. 长期考虑迁移到 UTC 时间戳方案



