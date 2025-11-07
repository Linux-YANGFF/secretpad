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
        
        // This will be improved when we integrate with the state machine
        String status = job.getStatus();
        if ("RUNNING".equals(status)) {
            return FiJobStateMachine.ExecutionStage.PSI;
        } else if ("PSI_COMPLETED".equals(status) || "SERVING_CREATING".equals(status)) {
            return FiJobStateMachine.ExecutionStage.SERVING_CREATION;
        } else if ("SERVING_READY".equals(status) || "PREDICTING".equals(status)) {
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
}



