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

import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.fi.error.ErrorHandlingStrategy;
import org.secretflow.secretpad.service.fi.error.impl.DefaultErrorHandlingStrategy;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.fi.sync.SyncMechanism;
import org.secretflow.secretpad.service.fi.sync.impl.PollingSync;
import org.secretflow.secretpad.service.fi.sync.impl.RemoteNotifySync;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;

/**
 * Centralized deployment strategy implementation
 * In centralized mode, center node manages serving, edge nodes execute prediction
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@RequiredArgsConstructor
public class CentralizedDeploymentStrategy implements DeploymentStrategy {
    
    private final EnvService envService;
    private final PollingSync pollingSync;
    private final RemoteNotifySync remoteNotifySync;
    private final DefaultErrorHandlingStrategy errorHandlingStrategy;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    
    /**
     * Get local node ID from environment service
     * This is more reliable than using @Value injection
     */
    private String getLocalNodeId() {
        return envService.getPlatformNodeId();
    }
    
    @Override
    public boolean shouldExecuteStage(FiProjectJobDO job, FiJobStateMachine.ExecutionStage stage) {
        return switch (stage) {
            case PSI -> {
                // PSI stage: center node executes (submits kuscia job with all parties)
                yield isCenterNode();
            }
            case SERVING_CREATION -> {
                // Serving creation: center node executes
                yield isCenterNode();
            }
            case PREDICTION -> {
                // Prediction: initiator node (edge) executes with local data
                yield isInitiatorNode(job);
            }
        };
    }
    
    @Override
    public String getExecutionNode(FiProjectJobDO job, FiJobStateMachine.ExecutionStage stage) {
        return switch (stage) {
            case PSI -> "center"; // PSI executed by center node
            case SERVING_CREATION -> "center"; // Serving creation by center node
            case PREDICTION -> job.getInitiatorNodeIdFromParties(); // Prediction by initiator
        };
    }
    
    @Override
    public SyncMechanism getSyncMechanism(FiJobStateMachine.ExecutionStage stage) {
        return switch (stage) {
            case PSI -> pollingSync;  // Center polls Kuscia job status
            case SERVING_CREATION -> pollingSync;  // Center polls serving status
            case PREDICTION -> remoteNotifySync;  // Edge notifies center when prediction completes
        };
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

        log.debug("Checking initiator node: jobId={}, initiatorNodeId={}, localNodeId={}", 
                job.getJobId(), job.getInitiatorNodeIdFromParties(), getLocalNodeId());
        
        String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        if (initiatorNodeId == null) {
            log.warn("Initiator node ID is null: jobId={}", job.getJobId());
            return false;
        }
        
        String localNodeId = getLocalNodeId();
        if (localNodeId == null) {
            log.warn("Local node ID is null, cannot determine node role");
            return false;
        }
        
        // In centralized mode, check if current node is the initiator edge node
        return localNodeId.equals(initiatorNodeId) && envService.isEdge();
    }
    
    @Override
    public boolean isCenterNode() {
        return envService.isCenter();
    }
    
    @Override
    public boolean isEdgeNode() {
        return envService.isEdge();
    }   
    
    @Override
    public DeploymentMode getDeploymentMode() {
        return DeploymentMode.CENTRALIZED;
    }
}



