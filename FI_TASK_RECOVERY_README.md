# FI任务恢复与Serving资源清理改进

## 概述

本次改进解决了边缘节点JobManager故障导致的FI任务卡在FI_SERVING_READY状态，以及Serving资源无法释放的问题。

## 改进内容

### 1. FiProjectJobServiceImpl - 任务完成时立即清理Serving

**文件**: `secretpad-service/src/main/java/org/secretflow/secretpad/service/impl/FiProjectJobServiceImpl.java`

**功能**:
- 在 `handleStatusNotification` 方法中，当接收到边缘节点的任务完成通知时
- 任务状态更新为终态（SUCCEED/FAILED）后，立即清理 serving 资源
- 不再等待定时任务（最多5分钟），实现即时资源释放
- 使用 try-catch 保护，清理失败不影响任务状态更新
- 清理失败时会由 ServingResourceCleanupTask 兜底

**关键修改**:
```java
// 在任务状态更新后立即清理 serving
if (CommonJobStatusEnum.SUCCEED.equals(newStatus) || CommonJobStatusEnum.FAILED.equals(newStatus)) {
    cleanupServingResourcesImmediately(request.getJobId());
}
```

### 2. FiPredictionJobListener - 超时任务自动恢复（含时区保护）

**文件**: `secretpad-service/src/main/java/org/secretflow/secretpad/service/listener/FiPredictionJobListener.java`

**功能**:
- 添加了定时扫描任务，每60秒执行一次
- 自动检测FI_SERVING_READY状态超过5分钟的任务
- **多层时间验证机制**，防止时区问题导致误判：
  - 第一层：检查 `gmtModified` 是否超过5分钟未更新
  - 第二层：检查 `gmtCreate` 确保任务至少存在10分钟（2倍超时时间）
  - 第三层：交叉验证时间字段，检测时间异常（如未来时间、逆序时间）
- 对于超时任务：
  - 如果当前节点是initiator，尝试重新触发prediction执行
  - 如果不是initiator或重新触发失败，标记任务为FAILED并清理serving

**关键配置**:
```java
private static final int SERVING_READY_TIMEOUT_MINUTES = 5;
private static final int RECOVERY_CHECK_INTERVAL_SECONDS = 60;
```

**时区保护机制**:
```java
// 第一层：修改时间阈值（5分钟）
LocalDateTime modifiedThreshold = now.minusMinutes(5);

// 第二层：创建时间阈值（10分钟）- 防止时区问题
LocalDateTime minCreationThreshold = now.minusMinutes(10);

// 第三层：时间异常检测
// - 检查 gmtCreate vs gmtModified 顺序
// - 检查时间是否在未来
// - 计算实际时间差
```

### 3. ServingResourceCleanupTask - 独立的资源清理定时任务

**文件**: `secretpad-service/src/main/java/org/secretflow/secretpad/service/schedule/ServingResourceCleanupTask.java`

**功能**:
- 每5分钟执行一次serving资源扫描（作为兜底机制）
- 检查所有serving记录，对比对应的FI任务状态
- 如果任务已处于终态(SUCCEED/FAILED/STOPPED/CANCELED/REJECTED)但serving仍存在，则自动清理
- 只有中心节点或P2P模式的initiator节点才执行清理

**关键配置**:
```java
@Scheduled(fixedRate = 300000, initialDelay = 120000) // 5分钟间隔，2分钟初始延迟
```

### 4. FiJobExecutor - 增强的Serving清理重试机制

**文件**: `secretpad-service/src/main/java/org/secretflow/secretpad/service/fi/FiJobExecutor.java`

**改进**:
- `cleanupServingResources`方法添加了重试机制（最多3次）
- 使用指数退避策略（1秒、2秒、3秒）
- 更详细的日志记录每次重试尝试
- 优雅处理线程中断

### 5. FiServingServiceImpl - 改进的deleteServing容错能力

**文件**: `secretpad-service/src/main/java/org/secretflow/secretpad/service/impl/FiServingServiceImpl.java`

**改进**:
- 分两步删除：先删除Kuscia serving，再删除数据库记录
- 即使Kuscia删除失败，也会继续删除数据库记录，避免资源泄漏
- 更详细的日志记录每个步骤的执行状态
- 明确区分部分成功和完全成功的情况

### 6. FiProjectJobRepository - 新增查询方法

**文件**: `secretpad-persistence/src/main/java/org/secretflow/secretpad/persistence/repository/FiProjectJobRepository.java`

**新增方法**:
```java
List<FiProjectJobDO> findByStatusAndGmtModifiedBefore(String status, LocalDateTime beforeTime);
```
用于查询指定状态且修改时间在指定时间之前的任务。

## 时区问题处理 ⚠️

### 问题分析

SQLite 数据库的 `DATETIME` 类型不包含时区信息，可能导致：
- 应用服务器使用本地时间（`LocalDateTime.now()`）
- 数据库使用 `CURRENT_TIMESTAMP`（本地时间）
- 不同节点可能在不同时区
- 系统时间可能被手动调整或 NTP 同步跳跃

**风险**：如果中心节点和边缘节点时区相差较大（如 8 小时），可能导致：
- 刚创建的任务被误判为超时任务
- 任务被错误地清理或恢复

### 多层防护方案

#### 1. 双重时间阈值
```java
// 第一层：gmtModified 阈值（5分钟）
LocalDateTime modifiedThreshold = now.minusMinutes(5);

// 第二层：gmtCreate 阈值（10分钟）- 安全边界
LocalDateTime minCreationThreshold = now.minusMinutes(10);
```

#### 2. 时间字段交叉验证
```java
// 检查 1: gmtModified 不能早于 gmtCreate
if (modifiedTime.isBefore(createTime)) {
    // 时间异常，跳过处理
}

// 检查 2: 时间不能在未来
if (createTime.isAfter(now) || modifiedTime.isAfter(now)) {
    // 时间异常，跳过处理
}

// 检查 3: 计算精确时间差
long minutesSinceModified = Duration.between(modifiedTime, now).toMinutes();
```

#### 3. 保守的恢复策略
- 只处理创建时间 >= 10分钟的任务
- 即使时区相差 8 小时，仍有 2 分钟的安全边界
- 记录所有时间异常情况，便于排查

### 最坏情况分析

假设极端情况：中心节点（UTC+8）和边缘节点（UTC+0）时区相差 8 小时

| 时间点 | 中心节点时间 | 边缘节点时间 | 任务状态 | 恢复机制判断 |
|-------|------------|------------|---------|------------|
| 任务创建 | 10:00 | 02:00 | FI_SERVING_READY | - |
| +5分钟 | 10:05 | 02:05 | FI_SERVING_READY | ❌ 不恢复（创建时间 < 10分钟） |
| +10分钟 | 10:10 | 02:10 | FI_SERVING_READY | ✅ 开始恢复（两个阈值都满足） |

**结论**：即使存在 8 小时时区差异，任务最多延迟 10 分钟恢复，不会误删新建任务。

## 故障恢复流程

### 场景1: 边缘节点JobManager故障

1. **t0**: 中心节点PSI完成，更新任务状态为FI_SERVING_READY
2. **t0-t10min**: 边缘节点JobManager故障，无法接收状态变更事件
3. **t10min**: FiPredictionJobListener的定时任务检测到超时任务（通过多层验证）
4. **t10min+**: 
   - 如果是initiator节点：尝试重新触发prediction执行
   - 如果重试成功：任务继续执行
   - 如果重试失败：标记任务FAILED并清理serving
5. **t15min**: ServingResourceCleanupTask确保所有失败任务的serving被清理

### 场景2: Serving清理失败

1. **尝试1**: FiJobExecutor在任务失败时触发serving清理
2. **失败**: Kuscia或网络临时故障导致删除失败
3. **尝试2-3**: 自动重试（1秒、2秒后重试）
4. **仍失败**: 等待ServingResourceCleanupTask定时任务清理（最多5分钟）
5. **最终**: ServingResourceCleanupTask确保serving被清理

## 资源清理保证

### 时间保证

- **正常情况**: 
  - 任务完成时（成功/失败）**立即清理** serving（约1-3秒）
  - 任务失败时立即清理serving（3次重试，总计约6秒）
- **异常情况**: 最长不超过10分钟完成清理
  - 5分钟任务超时检测
  - 5分钟serving清理任务间隔（兜底机制）

### 多层保障机制

1. **第一层：任务完成时立即清理** (新增)
   - 边缘节点通知中心节点任务完成
   - 中心节点更新任务状态为终态（SUCCEED/FAILED）
   - 立即触发 serving 清理
   - 响应时间：< 3秒

2. **第二层：任务执行失败时清理**
   - FiJobExecutor 检测到任务失败
   - 调用 cleanupServingResources（带重试）
   - 响应时间：< 10秒

3. **第三层：定时任务兜底清理**
   - ServingResourceCleanupTask 每5分钟扫描
   - 清理所有终态任务的 serving
   - 响应时间：< 5分钟

### 权限控制

- **中心化模式**:
  - 中心节点负责所有serving的清理
  - 边缘节点不执行清理操作
  
- **P2P模式**:
  - 每个节点只清理自己作为initiator的serving
  - 避免重复清理和权限冲突

## 配置参数

### FiPredictionJobListener

| 参数 | 默认值 | 说明 |
|-----|--------|------|
| SERVING_READY_TIMEOUT_MINUTES | 5 | FI_SERVING_READY状态超时时间（分钟）|
| RECOVERY_CHECK_INTERVAL_SECONDS | 60 | 恢复任务检查间隔（秒）|
| RECOVERY_INITIAL_DELAY_SECONDS | 60 | 恢复任务初始延迟（秒）|

### ServingResourceCleanupTask

| 参数 | 默认值 | 说明 |
|-----|--------|------|
| fixedRate | 300000 | 清理任务执行间隔（毫秒，5分钟）|
| initialDelay | 120000 | 清理任务初始延迟（毫秒，2分钟）|

### FiJobExecutor

| 参数 | 默认值 | 说明 |
|-----|--------|------|
| maxRetries | 3 | Serving清理最大重试次数 |
| backoff | 1s, 2s, 3s | 重试间隔（指数退避）|

## 日志监控

### 关键日志

1. **任务完成时立即清理** (新增):
```
INFO: Received status notification from edge node: jobId={}, nodeId={}, status={}
INFO: Job status updated successfully: jobId={}, oldStatus={}, newStatus={}
INFO: Cleaning up serving resources after job completion: servingId={}
INFO: Serving cleanup completed successfully after job completion: servingId={}
WARN: Failed to cleanup serving immediately (will be cleaned by scheduled task): servingId={}, error={}
```

2. **任务恢复**:
```
INFO: Found {} stuck tasks in FI_SERVING_READY status, attempting recovery
INFO: Attempting to recover stuck task: jobId={}, currentNode={}, initiator={}
INFO: Successfully re-triggered prediction for stuck task: jobId={}
```

3. **Serving清理**:
```
INFO: Serving cleanup completed: servingId={}, attempt={}
WARN: Failed to cleanup serving: servingId={}, attempt={}
ERROR: All serving cleanup attempts failed: servingId={}
```

4. **资源清理任务**:
```
INFO: Found {} serving resources, checking for cleanup candidates
INFO: Serving cleanup task completed: cleaned={}, errors={}
INFO: Cleaning up serving resource: servingId={}, projectId={}
```

### 监控建议

1. 监控"stuck tasks"的数量和频率
2. 监控serving清理失败的情况
3. 监控serving资源泄漏（serving存在但任务已完成）
4. 定期检查Kuscia内存使用情况
5. **监控时间异常日志**：
   - `Time anomaly detected: modified time is before creation time`
   - `Time anomaly detected: task times are in the future`
   - 如果频繁出现，检查系统时间同步配置
6. **监控任务恢复过滤情况**：
   - 关注 `filtered from X candidates` 日志
   - 如果过滤比例过高，可能存在时区配置问题

## 测试建议

### 单元测试

1. 测试FiPredictionJobListener的超时任务扫描逻辑
2. 测试ServingResourceCleanupTask的清理逻辑
3. 测试FiJobExecutor的重试机制

### 集成测试

1. 模拟JobManager故障场景
2. 模拟Kuscia网络故障场景
3. 验证serving资源最终被清理
4. **时区测试场景**：
   - 模拟不同时区的节点
   - 验证新建任务不会被误删
   - 验证超时任务能正确恢复
   - 模拟系统时间调整场景

### 负载测试

1. 同时创建多个FI任务
2. 验证serving资源不会堆积
3. 验证Kuscia内存使用在可控范围内

## 兼容性

- 向后兼容现有代码
- 不影响正常的任务执行流程
- 只在异常情况下触发恢复和清理逻辑

## 版本信息

- 初始版本日期: 2025-11-05
- 最后更新: 2025-11-06
- 作者: yangfangfan
- 相关Issue: 
  - 边缘节点JobManager故障导致FI任务卡死
  - 中心节点任务完成后serving未立即清理
  - 时区差异可能导致新建任务被误删

## 改进历史

### v1.1 (2025-11-06)
- ✅ 添加任务完成时立即清理serving机制
- ✅ 增加时区问题多层防护
- ✅ 添加时间字段交叉验证
- ✅ 增加双重时间阈值（5分钟 + 10分钟）
- ✅ 完善日志监控和异常检测

### v1.0 (2025-11-05)
- 初始版本：超时任务恢复 + 定时清理



