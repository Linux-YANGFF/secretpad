/*
 * Copyright 2025 Ant Group Co., Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.secretflow.secretpad.service.fi.lock;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Job Lock Service
 * 
 * <p>Provides locking mechanism to prevent concurrent operations on the same job.
 * 
 * <p><b>Use Cases:</b>
 * <ul>
 *   <li>Job status updates</li>
 *   <li>Job recovery operations</li>
 *   <li>Serving resource cleanup</li>
 * </ul>
 * 
 * <p><b>CRITICAL LIMITATION:</b> Current implementation uses JVM-level locks
 * (ReentrantLock + ConcurrentHashMap). This works <b>ONLY</b> in single-instance deployments.
 * 
 * <p><b>For multi-instance/distributed deployments:</b> This implementation <b>MUST</b> be
 * replaced with a real distributed lock (Redis RedLock, Zookeeper, etc.) to prevent
 * race conditions across multiple JVM instances.
 * 
 * @author yangfangfan (architect)
 * @date 2025/01/08
 * @deprecated Use with caution in distributed environments. Replace with distributed lock for production.
 */
@Slf4j
@Service
public class JobLockService {
    
    @Value("${secretpad.lock.acquire-timeout-seconds:10}")
    private int acquireTimeoutSeconds;
    
    @Value("${secretpad.lock.hold-timeout-seconds:60}")
    private int holdTimeoutSeconds;
    
    /**
     * JVM-level lock mapping: jobId -> Lock
     * 
     * <p><b>WARNING:</b> Not thread-safe across JVM instances!
     * Replace with Redis/Zookeeper for distributed deployments.
     */
    private final ConcurrentHashMap<String, Lock> lockMap = new ConcurrentHashMap<>();
    
    /**
     * 使用锁执行操作
     * 
     * @param jobId 任务ID
     * @param action 需要执行的操作
     * @param <T> 返回值类型
     * @return 操作结果
     * @throws LockAcquireException 获取锁失败
     */
    public <T> T executeWithLock(String jobId, Supplier<T> action) {
        Lock lock = getLock(jobId);
        
        boolean acquired = false;
        try {
            // 尝试获取锁（带超时）
            acquired = lock.tryLock(acquireTimeoutSeconds, TimeUnit.SECONDS);
            
            if (!acquired) {
                log.error("Failed to acquire lock for job: {}, timeout: {}s", 
                    jobId, acquireTimeoutSeconds);
                throw new LockAcquireException(
                    "Failed to acquire lock for job: " + jobId + 
                    " within " + acquireTimeoutSeconds + " seconds");
            }
            
            log.debug("Lock acquired for job: {}", jobId);
            
            // 执行操作
            return action.get();
            
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Lock acquisition interrupted for job: {}", jobId, e);
            throw new LockAcquireException("Lock acquisition interrupted", e);
        } finally {
            if (acquired) {
                lock.unlock();
                log.debug("Lock released for job: {}", jobId);
            }
        }
    }
    
    /**
     * 使用锁执行操作（无返回值）
     * 
     * @param jobId 任务ID
     * @param action 需要执行的操作
     * @throws LockAcquireException 获取锁失败
     */
    public void executeWithLock(String jobId, Runnable action) {
        executeWithLock(jobId, () -> {
            action.run();
            return null;
        });
    }
    
    /**
     * 尝试获取锁并执行操作（不等待，立即返回）
     * 
     * @param jobId 任务ID
     * @param action 需要执行的操作
     * @param <T> 返回值类型
     * @return 操作结果，如果获取锁失败返回null
     */
    public <T> T tryExecuteWithLock(String jobId, Supplier<T> action) {
        Lock lock = getLock(jobId);
        
        boolean acquired = false;
        try {
            // 立即尝试获取锁（不等待）
            acquired = lock.tryLock();
            
            if (!acquired) {
                log.warn("Failed to acquire lock immediately for job: {}, skipping", jobId);
                return null;
            }
            
            log.debug("Lock acquired immediately for job: {}", jobId);
            
            // 执行操作
            return action.get();
            
        } finally {
            if (acquired) {
                lock.unlock();
                log.debug("Lock released for job: {}", jobId);
            }
        }
    }
    
    /**
     * 检查锁是否被持有
     * 
     * @param jobId 任务ID
     * @return 是否被持有
     */
    public boolean isLocked(String jobId) {
        Lock lock = lockMap.get(jobId);
        if (lock instanceof ReentrantLock) {
            return ((ReentrantLock) lock).isLocked();
        }
        return false;
    }
    
    /**
     * 清理不再使用的锁
     * 
     * @param jobId 任务ID
     */
    public void cleanupLock(String jobId) {
        Lock lock = lockMap.remove(jobId);
        if (lock != null) {
            log.debug("Cleaned up lock for job: {}", jobId);
        }
    }
    
    /**
     * 获取或创建锁
     * 
     * @param jobId 任务ID
     * @return 锁对象
     */
    private Lock getLock(String jobId) {
        return lockMap.computeIfAbsent(jobId, k -> {
            log.debug("Creating new lock for job: {}", jobId);
            return new ReentrantLock(true); // 公平锁
        });
    }
    
    /**
     * 获取锁统计信息（用于监控）
     * 
     * @return 锁统计
     */
    public LockStats getLockStats() {
        int totalLocks = lockMap.size();
        long lockedCount = lockMap.values().stream()
            .filter(lock -> lock instanceof ReentrantLock)
            .filter(lock -> ((ReentrantLock) lock).isLocked())
            .count();
        
        return new LockStats(totalLocks, (int) lockedCount);
    }
    
    /**
     * 锁统计信息
     */
    public record LockStats(
        int totalLocks,
        int activeLocks
    ) {}
    
    /**
     * 锁获取异常
     */
    public static class LockAcquireException extends RuntimeException {
        public LockAcquireException(String message) {
            super(message);
        }
        
        public LockAcquireException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}

