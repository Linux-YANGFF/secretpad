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

package org.secretflow.secretpad.service.fi.strategy;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.fi.error.ErrorHandlingStrategy;
import org.secretflow.secretpad.service.fi.error.impl.DefaultErrorHandlingStrategy;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.fi.sync.SyncMechanism;
import org.secretflow.secretpad.service.fi.sync.impl.PollingSync;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;

/**
 * P2P deployment strategy implementation
 * In P2P mode, each node executes jobs independently
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@RequiredArgsConstructor
public class P2pDeploymentStrategy implements DeploymentStrategy {
    
    private final EnvService envService;
    private final PollingSync pollingSync;
    private final DefaultErrorHandlingStrategy errorHandlingStrategy;
    
    /**
     * Get local node ID from environment service
     * This is more reliable than using @Value injection
     */
    private String getLocalNodeId() {
        return envService.getPlatformNodeId();
    }
    
    @Override
    public boolean shouldExecuteStage(FiProjectJobDO job, FiJobStateMachine.ExecutionStage stage) {
        String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        
        // In P2P mode, only initiator node executes stages
        return isInitiatorNode(job) || 
               envService.isCurrentNodeEnvironment(initiatorNodeId);
    }
    
    @Override
    public String getExecutionNode(FiProjectJobDO job, FiJobStateMachine.ExecutionStage stage) {
        // In P2P mode, initiator node executes all stages
        return job.getInitiatorNodeIdFromParties();
    }
    
    @Override
    public SyncMechanism getSyncMechanism(FiJobStateMachine.ExecutionStage stage) {
        // P2P mode uses polling for all stages
        return pollingSync;
    }
    
    @Override
    public ErrorHandlingStrategy getErrorHandlingStrategy() {
        return errorHandlingStrategy;
    }
    
    @Override
    public boolean isInitiatorNode(FiProjectJobDO job) {
        if (job == null) {
            return false;
        }
        
        String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        if (initiatorNodeId == null) {
            return false;
        }
        
        // Check using envService first (more reliable)
        if (envService.isCurrentNodeEnvironment(initiatorNodeId)) {
            return true;
        }
        
        // Fallback to local node ID comparison with null check
        String localNodeId = getLocalNodeId();
        if (localNodeId == null) {
            log.warn("Local node ID is null, cannot determine node role");
            return false;
        }
        
        return localNodeId.equals(initiatorNodeId);
    }
    
    @Override
    public boolean isCenterNode() {
        // P2P mode has no center node
        return false;
    }
    
    @Override
    public boolean isEdgeNode() {
        // P2P mode has no edge node concept, all nodes are equal
        return false;
    }
    
    @Override
    public DeploymentMode getDeploymentMode() {
        return DeploymentMode.P2P;
    }
}



