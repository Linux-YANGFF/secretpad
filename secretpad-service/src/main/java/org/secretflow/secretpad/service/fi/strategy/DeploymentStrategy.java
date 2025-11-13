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
import org.secretflow.secretpad.service.fi.error.ErrorHandlingStrategy;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.fi.sync.SyncMechanism;

/**
 * Deployment strategy interface
 * Abstracts deployment mode-specific logic for FI job execution
 *
 * @author refactoring team
 * @date 2025/01/08
 */
public interface DeploymentStrategy {
    
    /**
     * Determine if current node should execute a specific stage
     *
     * @param job   the FI job
     * @param stage the execution stage
     * @return true if current node should execute this stage, false otherwise
     */
    boolean shouldExecuteStage(FiProjectJobDO job, FiJobStateMachine.ExecutionStage stage);
    
    /**
     * Get the node that should execute a specific stage
     *
     * @param job   the FI job
     * @param stage the execution stage
     * @return node ID that should execute the stage
     */
    String getExecutionNode(FiProjectJobDO job, FiJobStateMachine.ExecutionStage stage);
    
    /**
     * Get the synchronization mechanism for a specific stage
     *
     * @param stage the execution stage
     * @return synchronization mechanism
     */
    SyncMechanism getSyncMechanism(FiJobStateMachine.ExecutionStage stage);
    
    /**
     * Get the error handling strategy
     *
     * @return error handling strategy
     */
    ErrorHandlingStrategy getErrorHandlingStrategy();
    
    /**
     * Check if current node is the initiator node for the job
     *
     * @param job the FI job
     * @return true if current node is initiator, false otherwise
     */
    boolean isInitiatorNode(FiProjectJobDO job);
    
    /**
     * Check if current node is a center node (for centralized deployment)
     *
     * @return true if current node is center, false otherwise
     */
    boolean isCenterNode();
    
    /**
     * Check if current node is an edge node (for centralized deployment)
     *
     * @return true if current node is edge, false otherwise
     */
    boolean isEdgeNode();
    
    /**
     * Get the deployment mode type
     *
     * @return deployment mode
     */
    DeploymentMode getDeploymentMode();
    
    /**
     * Deployment mode enumeration
     */
    enum DeploymentMode {
        P2P,           // Peer-to-peer mode
        CENTRALIZED    // Centralized mode (center-edge)
    }
}



