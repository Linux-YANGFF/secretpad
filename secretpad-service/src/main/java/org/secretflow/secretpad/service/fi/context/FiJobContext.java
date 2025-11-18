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

package org.secretflow.secretpad.service.fi.context;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.fi.strategy.DeploymentStrategy;

import lombok.Builder;
import lombok.Data;

import java.util.HashMap;
import java.util.Map;

/**
 * FI job execution context
 * Encapsulates all contextual information needed during job execution
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Data
@Builder
public class FiJobContext {
    
    /**
     * The FI project job entity
     */
    private FiProjectJobDO job;
    
    /**
     * Deployment strategy for this job
     */
    private DeploymentStrategy deploymentStrategy;
    
    /**
     * Metadata for sharing data between stages
     */
    @Builder.Default
    private Map<String, Object> metadata = new HashMap<>();
    
    /**
     * 协作式停止标志 - 用于优雅地停止任务执行
     * 使用 volatile 确保多线程可见性
     */
    @Builder.Default
    private volatile boolean stopRequested = false;
    
    /**
     * Get job ID
     */
    public String getJobId() {
        return job != null ? job.getJobId() : null;
    }
    
    /**
     * Get project ID
     */
    public String getProjectId() {
        return job != null ? job.getProjectId() : null;
    }
    
    /**
     * Get current job status
     */
    public String getStatus() {
        return job != null ? job.getStatus() : null;
    }
    
    /**
     * Get current execution stage based on job status
     */
    public FiJobStateMachine.ExecutionStage getCurrentStage() {
        if (job == null) {
            return null;
        }
        
        // Simplified status to stage mapping
        String status = job.getStatus();
        if ("RUNNING".equals(status)) {
            return FiJobStateMachine.ExecutionStage.PSI;
        } else if ("FI_PSI_COMPLETED".equals(status)) {
            return FiJobStateMachine.ExecutionStage.SERVING_CREATION;
        } else if ("FI_SERVING_READY".equals(status) || "PREDICTING".equals(status)) {
            return FiJobStateMachine.ExecutionStage.PREDICTION;
        }
        
        return null;
    }
    
    /**
     * Check if current node is the initiator
     */
    public boolean isInitiator() {
        return job != null && deploymentStrategy != null 
            && deploymentStrategy.isInitiatorNode(job);
    }
    
    /**
     * Get initiator node ID
     */
    public String getInitiatorNodeId() {
        return job != null ? job.getInitiatorNodeIdFromParties() : null;
    }
    
    /**
     * Get partner node ID
     */
    public String getPartnerNodeId() {
        return job != null ? job.getPartnerNodeIdFromParties() : null;
    }
    
    /**
     * Put metadata
     */
    public void putMetadata(String key, Object value) {
        if (metadata == null) {
            metadata = new HashMap<>();
        }
        metadata.put(key, value);
    }
    
    /**
     * Get metadata
     */
    public Object getMetadata(String key) {
        return metadata != null ? metadata.get(key) : null;
    }
    
    /**
     * Get metadata with type cast
     */
    @SuppressWarnings("unchecked")
    public <T> T getMetadata(String key, Class<T> type) {
        Object value = getMetadata(key);
        if (value != null && type.isInstance(value)) {
            return (T) value;
        }
        return null;
    }
    
    /**
     * 请求停止任务执行
     * 设置停止标志，通知正在执行的阶段优雅退出
     */
    public void requestStop() {
        this.stopRequested = true;
    }
    
    /**
     * 检查是否收到停止请求
     * 各个阶段应该在关键检查点调用此方法
     * 
     * @return true 如果收到停止请求, false 否则
     */
    public boolean isStopRequested() {
        return this.stopRequested;
    }
    
    /**
     * 检查停止信号并抛出异常
     * 用于在关键检查点快速中断执行流程
     * 
     * @throws StopRequestedException 如果收到停止请求
     */
    public void checkStopSignal() throws StopRequestedException {
        if (stopRequested) {
            throw new StopRequestedException("Job stop requested: " + getJobId());
        }
    }
    
    /**
     * 停止请求异常
     * 用于标识任务被用户主动停止，而非执行失败
     */
    public static class StopRequestedException extends RuntimeException {
        public StopRequestedException(String message) {
            super(message);
        }
    }
}



