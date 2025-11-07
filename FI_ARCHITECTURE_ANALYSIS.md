# 联合预测(FI)系统架构全面分析报告

## 执行流程概览

```
任务创建 → 审批 → PSI阶段 → Serving创建 → 预测执行 → 结果保存
   ↓         ↓        ↓           ↓            ↓           ↓
FiProjectJobServiceImpl → JobSubmitHandler → PsiJobSyncProcessor → FiPredictionJobListener → FiJobExecutor → FiServingServiceImpl
```

## 一、架构层面问题

### 🔴 严重问题 (Critical)

#### 1. **事件驱动架构的单点故障风险**

**问题描述**:
- 当前系统高度依赖Spring事件机制(`FiProjectJobDO.StatusChangeEvent`)
- JobManager故障会导致事件无法发布，整个流程中断
- 边缘节点的`FiPredictionJobListener`依赖事件触发，缺乏主动拉取机制

**影响**:
- 边缘节点JobManager故障后，任务卡在`FI_SERVING_READY`状态
- 需要5分钟超时后才能通过定时任务恢复
- 系统可用性降低

**代码位置**:
```java
// FiPredictionJobListener.java:124
@EventListener
public void onJobStatusChange(FiProjectJobDO.StatusChangeEvent event) {
    // 完全依赖事件，没有主动查询机制
}

// PsiJobSyncProcessor.java:363
eventPublisher.publishEvent(event);  // 如果失败，没有重试机制
```

**建议优化**:
```java
// 方案1: 添加主动轮询机制作为backup
@Scheduled(fixedRate = 30000) // 每30秒
public void pollJobStatus() {
    List<FiProjectJobDO> jobs = fiProjectJobRepository
        .findByStatusIn(Arrays.asList(
            CommonJobStatusEnum.FI_PSI_COMPLETED.name(),
            CommonJobStatusEnum.FI_SERVING_READY.name()
        ));
    
    for (FiProjectJobDO job : jobs) {
        // 主动检查并触发下一阶段
        processJobIfNeeded(job);
    }
}

// 方案2: 使用消息队列替代Spring事件
// 使用RabbitMQ/Kafka等持久化消息队列，确保事件不丢失
```

#### 2. **分布式状态不一致风险**

**问题描述**:
- 中心节点和边缘节点各自维护任务状态
- 缺乏分布式锁或版本控制机制
- 可能出现状态不一致的情况

**代码位置**:
```java
// FiJobExecutor.java:331
private void updateJobStatus(FiProjectJobDO job, CommonJobStatusEnum status, String errorMessage) {
    job.setStatus(status.name());
    fiProjectJobRepository.save(job);  // 没有乐观锁或版本控制
}
```

**影响**:
- 并发修改可能导致状态覆盖
- 边缘节点和中心节点状态不同步
- 难以追踪状态变更历史

**建议优化**:
```java
// 方案1: 添加版本号字段
@Version
private Long version;  // JPA乐观锁

// 方案2: 使用分布式锁
@Transactional(rollbackFor = Exception.class)
public void updateJobStatus(String jobId, CommonJobStatusEnum newStatus) {
    String lockKey = "fi_job_lock:" + jobId;
    RLock lock = redissonClient.getLock(lockKey);
    
    try {
        lock.lock(10, TimeUnit.SECONDS);
        FiProjectJobDO job = fiProjectJobRepository.findByJobId(jobId)
            .orElseThrow();
        
        // 状态机校验
        validateStateTransition(job.getStatus(), newStatus.name());
        
        job.setStatus(newStatus.name());
        job.setVersion(job.getVersion() + 1);
        fiProjectJobRepository.save(job);
    } finally {
        lock.unlock();
    }
}

// 方案3: 添加状态变更历史表
CREATE TABLE fi_job_status_history (
    id BIGINT PRIMARY KEY,
    job_id VARCHAR(64),
    from_status VARCHAR(32),
    to_status VARCHAR(32),
    node_id VARCHAR(64),
    change_time TIMESTAMP,
    change_reason TEXT
);
```

#### 3. **Serving资源泄漏风险仍然存在**

**问题描述**:
虽然添加了`ServingResourceCleanupTask`，但仍存在问题：
- 清理任务间隔5分钟，可能在高并发场景下积累大量serving
- 如果清理任务本身失败，没有告警机制
- 缺乏serving配额限制

**代码位置**:
```java
// ServingResourceCleanupTask.java:68
@Scheduled(fixedRate = 300000, initialDelay = 120000) // 5分钟太长
public void cleanupOrphanedServingResources() {
    // 没有并发控制，可能多实例重复执行
}
```

**建议优化**:
```java
// 方案1: 减少清理间隔，增加并发控制
@Scheduled(fixedRate = 60000) // 改为1分钟
public void cleanupOrphanedServingResources() {
    String lockKey = "serving_cleanup_lock";
    RLock lock = redissonClient.getLock(lockKey);
    
    if (!lock.tryLock()) {
        log.debug("Another instance is cleaning, skip");
        return;
    }
    
    try {
        doCleanup();
    } finally {
        lock.unlock();
    }
}

// 方案2: 添加serving配额限制
@Service
public class ServingQuotaManager {
    private static final int MAX_SERVINGS_PER_NODE = 10;
    
    public void checkQuotaBeforeCreate(String nodeId) {
        long count = projectModelServiceRepository
            .countByInitiatorAndStatusNot(nodeId, "DELETED");
        
        if (count >= MAX_SERVINGS_PER_NODE) {
            throw new QuotaExceededException(
                "Node " + nodeId + " has reached max serving limit: " + count);
        }
    }
}

// 方案3: 添加监控告警
if (errorCount > 3) {
    alertService.sendAlert(
        AlertLevel.HIGH,
        "Serving cleanup failed multiple times",
        "errorCount: " + errorCount
    );
}
```

### 🟡 中等问题 (Medium)

#### 4. **事务边界不清晰**

**问题描述**:
- 部分关键操作缺少事务保护
- 事务粒度过大，可能导致长事务
- 跨服务调用时事务传播行为不明确

**代码位置**:
```java
// FiJobExecutor.java:143
private void executePsiStage(JobContext context) {
    updateJobStatus(context.getJob(), CommonJobStatusEnum.RUNNING, null);  // 事务1
    
    // ... 中间可能有长时间操作
    
    var kusciaRequest = fiKusciaJobConverter.convert(context.getJob());
    jobManager.createJob(kusciaRequest);  // 事务2？不清楚
}

// FiProjectJobServiceImpl.java:165
@Transactional(rollbackFor = Exception.class)  // 事务太大
public CreateFiProjectJobVO createJob(CreateFiProjectJobRequest request) {
    validateJobCreationRequirements(request);  // 多次数据库查询
    checkDataTable(request.getProjectId(), partiesMap);  // 多次数据库查询
    createAndSaveFiJob(jobId, request);  // 保存
    projectJobLogService.addJobLog(...);  // 另一个表
}
```

**建议优化**:
```java
// 方案1: 拆分事务边界
@Transactional(rollbackFor = Exception.class, 
               propagation = Propagation.REQUIRES_NEW)
public void updateJobStatusInNewTransaction(String jobId, CommonJobStatusEnum status) {
    // 独立事务，快速提交
}

@Transactional(rollbackFor = Exception.class, timeout = 30)
public CreateFiProjectJobVO createJob(CreateFiProjectJobRequest request) {
    // 主事务，设置超时
    validateJobCreationRequirements(request);
    String jobId = createJobIdempotent(request);
    
    // 日志记录使用独立事务
    addJobLogAsync(jobId, "Job created");
    
    return buildResponse(jobId);
}

// 方案2: 使用编程式事务
public void executePsiStage(JobContext context) {
    // 状态更新用短事务
    transactionTemplate.executeWithoutResult(status -> {
        updateJobStatus(context.getJob(), CommonJobStatusEnum.RUNNING, null);
    });
    
    // Kuscia调用不需要事务
    var kusciaRequest = fiKusciaJobConverter.convert(context.getJob());
    jobManager.createJob(kusciaRequest);
}
```

#### 5. **异常处理不够细化**

**问题描述**:
- 大量使用泛型`Exception`捕获
- 异常信息不够详细，难以定位问题
- 缺乏异常分类处理机制

**代码位置**:
```java
// FiJobExecutor.java:128-140
try {
    // ... 执行逻辑
} catch (SecretpadException e) {
    if (isInitiator) {
        handleJobFailure(context, e);
    }
    return FiJobResult.failed(e.getErrorCode().getCode(), e.getMessage());
} catch (Exception e) {  // 过于宽泛
    LOGGER.error("FI job execution failed: jobId={}", jobId, e);
    SecretpadException wrappedException = SecretpadException.of(
        FiErrorCode.FI_INTERNAL_ERROR, e.getMessage());  // 丢失了原始异常类型
}
```

**建议优化**:
```java
// 方案1: 细化异常类型
public FiJobResult execute(String jobId, ExecuteStage stage) {
    try {
        return doExecute(jobId, stage);
    } catch (JobStoppedException e) {
        return FiJobResult.skipped("Job stopped: " + e.getMessage());
    } catch (NetworkException e) {
        // 网络异常可以重试
        return handleNetworkError(jobId, e);
    } catch (KusciaException e) {
        // Kuscia异常
        return handleKusciaError(jobId, e);
    } catch (DataValidationException e) {
        // 数据验证失败，不需要重试
        return FiJobResult.failed(e.getErrorCode(), e.getMessage());
    } catch (SecretpadException e) {
        return handleSecretpadException(jobId, e);
    } catch (Exception e) {
        // 未预期的异常
        LOGGER.error("Unexpected error in FI job execution", e);
        alertService.sendAlert(AlertLevel.CRITICAL, 
            "Unexpected FI job error", e);
        return FiJobResult.failed(
            FiErrorCode.FI_INTERNAL_ERROR.getCode(), 
            "Internal error: " + e.getClass().getSimpleName());
    }
}

// 方案2: 异常上下文增强
public class FiJobException extends SecretpadException {
    private final String jobId;
    private final ExecuteStage stage;
    private final String nodeId;
    private final Map<String, Object> context;
    
    // 保留完整上下文便于问题追踪
}
```

#### 6. **并发控制不够严格**

**问题描述**:
- 使用`ConcurrentHashMap` + `AtomicBoolean`实现幂等性
- 但在事务失败后，清理逻辑可能未执行
- 可能导致永久锁定

**代码位置**:
```java
// FiProjectJobServiceImpl.java:171-175
AtomicBoolean isCreating = creatingJobs.computeIfAbsent(idempotencyKey, k -> new AtomicBoolean(false));
if (!isCreating.compareAndSet(false, true)) {
    throw SecretpadException.of(JobErrorCode.PROJECT_JOB_CREATE_ERROR, 
        "Job creation already in progress");
}

// finally块清理
finally {
    creatingJobs.remove(idempotencyKey);  // 如果JVM崩溃，永远不会清理
}
```

**建议优化**:
```java
// 方案1: 使用Redis分布式锁，带超时
public CreateFiProjectJobVO createJob(CreateFiProjectJobRequest request) {
    String lockKey = "fi_job_create:" + generateJobIdempotencyKey(request);
    RLock lock = redissonClient.getLock(lockKey);
    
    try {
        // 30秒超时，防止永久锁定
        if (!lock.tryLock(1, 30, TimeUnit.SECONDS)) {
            throw SecretpadException.of(
                JobErrorCode.PROJECT_JOB_CREATE_ERROR, 
                "Job creation already in progress or timeout");
        }
        
        return doCreateJob(request);
    } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new RuntimeException("Job creation interrupted", e);
    } finally {
        if (lock.isHeldByCurrentThread()) {
            lock.unlock();
        }
    }
}

// 方案2: 添加锁状态监控
@Scheduled(fixedRate = 60000)
public void monitorLocks() {
    creatingJobs.forEach((key, value) -> {
        if (value.get()) {
            // 检查是否超时
            log.warn("Long-running job creation detected: {}", key);
        }
    });
}
```

### 🟢 轻微问题 (Minor)

#### 7. **日志记录不够结构化**

**问题描述**:
- 缺乏统一的日志格式
- 关键操作缺少trace ID
- 难以进行日志聚合分析

**建议优化**:
```java
// 使用MDC添加上下文
public void execute(String jobId, ExecuteStage stage) {
    MDC.put("jobId", jobId);
    MDC.put("stage", stage.name());
    MDC.put("traceId", UUID.randomUUID().toString());
    MDC.put("nodeId", envService.getPlatformNodeId());
    
    try {
        LOGGER.info("FI job execution started");
        // ... 执行逻辑
    } finally {
        MDC.clear();
    }
}

// 结构化日志输出
LOGGER.info("Job status changed: oldStatus={}, newStatus={}, elapsed={}ms", 
    oldStatus, newStatus, elapsedTime);
```

#### 8. **配置管理不灵活**

**问题描述**:
- 大量硬编码的常量
- 缺乏动态配置能力
- 难以针对不同环境调整

**建议优化**:
```java
// 使用配置类
@ConfigurationProperties(prefix = "secretpad.fi")
@Data
public class FiJobConfig {
    private int servingReadyTimeoutMinutes = 5;
    private int recoveryCheckIntervalSeconds = 60;
    private int maxRetries = 3;
    private int servingCleanupIntervalSeconds = 300;
    private int maxConcurrentJobs = 100;
    
    // 支持热更新
    @RefreshScope
    public void refresh() {
        // 配置刷新逻辑
    }
}
```

## 二、性能优化建议

### 1. **批量操作优化**

**当前问题**:
```java
// ServingResourceCleanupTask.java:96-106
for (ProjectModelServingDO serving : allServings) {
    try {
        if (shouldCleanupServing(serving)) {
            cleanupServing(serving);  // 逐个处理，效率低
        }
    } catch (Exception e) {
        // ...
    }
}
```

**优化方案**:
```java
// 批量查询，批量删除
List<String> toCleanupIds = allServings.stream()
    .filter(this::shouldCleanupServing)
    .map(ProjectModelServingDO::getServingId)
    .collect(Collectors.toList());

if (!toCleanupIds.isEmpty()) {
    // 批量删除Kuscia serving
    batchDeleteKusciaServings(toCleanupIds);
    
    // 批量删除数据库记录
    projectModelServiceRepository.deleteAllById(toCleanupIds);
}
```

### 2. **查询优化**

**建议**:
```java
// 添加索引
CREATE INDEX idx_fi_job_status_modified 
ON fi_project_job(status, gmt_modified) 
WHERE is_deleted = 0;

CREATE INDEX idx_serving_initiator 
ON project_model_serving(initiator);

// 使用缓存
@Cacheable(value = "fiJob", key = "#jobId", unless = "#result == null")
public Optional<FiProjectJobDO> findByJobIdCached(String jobId) {
    return fiProjectJobRepository.findByJobId(jobId);
}
```

### 3. **异步处理优化**

**建议**:
```java
// 使用线程池异步执行非关键操作
@Async("fiJobExecutor")
public CompletableFuture<Void> executeStreamPredictionAsync(
    String servingId, String projectId, String initiatorNodeId,
    String inputFilePath, String inputColumnName,
    String outputResultColumn) {
    
    return CompletableFuture.runAsync(() -> {
        executeStreamPrediction(servingId, projectId, initiatorNodeId,
            inputFilePath, inputColumnName, outputResultColumn);
    }, executor);
}

// 配置专用线程池
@Configuration
public class AsyncConfig {
    @Bean(name = "fiJobExecutor")
    public Executor fiJobExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("fi-job-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
```

## 三、可靠性增强建议

### 1. **断路器模式**

```java
// 对Kuscia调用添加断路器
@Service
public class ResilientKusciaClient {
    
    @CircuitBreaker(name = "kuscia", fallbackMethod = "createJobFallback")
    @Retry(name = "kuscia", fallbackMethod = "createJobFallback")
    public void createJob(Job.CreateJobRequest request) {
        jobManager.createJob(request);
    }
    
    private void createJobFallback(Job.CreateJobRequest request, Exception e) {
        LOGGER.error("Kuscia job creation failed after retries", e);
        // 记录到失败队列，稍后重试
        failedJobQueue.add(request);
    }
}
```

### 2. **健康检查**

```java
@Component
public class FiSystemHealthIndicator implements HealthIndicator {
    
    @Override
    public Health health() {
        try {
            // 检查关键组件
            checkJobManagerConnection();
            checkServingQuota();
            checkStuckJobs();
            
            return Health.up()
                .withDetail("activeJobs", getActiveJobCount())
                .withDetail("stuckJobs", getStuckJobCount())
                .withDetail("servingCount", getServingCount())
                .build();
        } catch (Exception e) {
            return Health.down()
                .withDetail("error", e.getMessage())
                .build();
        }
    }
}
```

### 3. **数据一致性校验**

```java
@Scheduled(cron = "0 0 2 * * ?") // 每天凌晨2点
public void validateDataConsistency() {
    // 1. 检查serving和job的一致性
    List<ProjectModelServingDO> orphanedServings = findOrphanedServings();
    if (!orphanedServings.isEmpty()) {
        alertService.sendAlert("Found orphaned servings", orphanedServings);
    }
    
    // 2. 检查状态机合法性
    List<FiProjectJobDO> invalidStateJobs = findInvalidStateJobs();
    if (!invalidStateJobs.isEmpty()) {
        alertService.sendAlert("Found invalid state jobs", invalidStateJobs);
    }
    
    // 3. 检查长时间运行的任务
    List<FiProjectJobDO> longRunningJobs = findLongRunningJobs();
    if (!longRunningJobs.isEmpty()) {
        alertService.sendAlert("Found long running jobs", longRunningJobs);
    }
}
```

## 四、监控告警建议

### 1. **关键指标监控**

```java
@Component
public class FiMetricsCollector {
    
    @Scheduled(fixedRate = 60000)
    public void collectMetrics() {
        // 任务统计
        meterRegistry.gauge("fi.jobs.total", getTotal JobCount());
        meterRegistry.gauge("fi.jobs.running", getRunningJobCount());
        meterRegistry.gauge("fi.jobs.stuck", getStuckJobCount());
        
        // Serving统计
        meterRegistry.gauge("fi.servings.total", getTotalServingCount());
        meterRegistry.gauge("fi.servings.active", getActiveServingCount());
        
        // 性能指标
        meterRegistry.timer("fi.job.duration").record(getAverageJobDuration());
        meterRegistry.counter("fi.job.failures").increment(getFailureCount());
    }
}
```

### 2. **告警规则**

```yaml
# Prometheus告警规则
groups:
  - name: fi_job_alerts
    rules:
      - alert: FiJobStuckTooLong
        expr: fi_jobs_stuck > 0
        for: 10m
        annotations:
          summary: "FI jobs stuck for more than 10 minutes"
          
      - alert: ServingResourceLeak
        expr: fi_servings_total - fi_servings_active > 10
        for: 5m
        annotations:
          summary: "Potential serving resource leak detected"
          
      - alert: HighJobFailureRate
        expr: rate(fi_job_failures_total[5m]) > 0.1
        annotations:
          summary: "High FI job failure rate detected"
```

## 五、优先级建议

### 🔥 立即处理 (P0)
1. 添加分布式锁，防止状态不一致
2. 缩短serving清理间隔，防止资源泄漏
3. 添加serving配额限制

### ⚡ 近期处理 (P1)
4. 优化事务边界
5. 添加主动轮询机制作为事件驱动的backup
6. 细化异常处理

### 📅 中期规划 (P2)
7. 引入消息队列替代Spring事件
8. 添加断路器和重试机制
9. 完善监控告警体系

### 🎯 长期优化 (P3)
10. 架构重构：考虑使用Saga模式管理分布式事务
11. 引入服务网格(Service Mesh)
12. 实现任务编排引擎

## 六、总结

当前系统的主要问题在于：
1. **过度依赖事件驱动**，缺乏容错机制
2. **分布式一致性保证不足**
3. **资源清理机制不够及时**

建议采取渐进式优化策略：
- 短期：修复关键bug，添加必要的容错机制
- 中期：优化架构，引入更可靠的基础设施
- 长期：考虑重构为更健壮的微服务架构

经过本次改进（超时恢复+定时清理），系统可靠性已有显著提升，但仍需要持续关注和优化。





