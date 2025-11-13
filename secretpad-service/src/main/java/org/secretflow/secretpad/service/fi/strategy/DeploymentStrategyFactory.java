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
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.fi.error.impl.DefaultErrorHandlingStrategy;
import org.secretflow.secretpad.service.fi.sync.impl.PollingSync;
import org.secretflow.secretpad.service.fi.sync.impl.RemoteNotifySync;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Deployment strategy factory
 * Creates appropriate deployment strategy based on platform type
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeploymentStrategyFactory {
    
    private final EnvService envService;
    private final PollingSync pollingSync;
    private final RemoteNotifySync remoteNotifySync;
    private final DefaultErrorHandlingStrategy errorHandlingStrategy;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    
    /**
     * Get deployment strategy based on platform configuration
     *
     * @return deployment strategy
     */
    public DeploymentStrategy getStrategy() {
        PlatformTypeEnum platformTypeEnum = PlatformTypeEnum.valueOf(platformType);
        
        if (envService.isAutonomy() || platformTypeEnum == PlatformTypeEnum.AUTONOMY) {
            log.debug("Creating P2P deployment strategy");
            return new P2pDeploymentStrategy(envService, pollingSync, errorHandlingStrategy);
        } else {
            log.debug("Creating centralized deployment strategy for platform type: {}", platformType);
            return new CentralizedDeploymentStrategy(
                envService, pollingSync, remoteNotifySync, errorHandlingStrategy);
        }
    }
    
    /**
     * Get deployment strategy for specific platform type (for testing)
     *
     * @param platformTypeEnum platform type
     * @return deployment strategy
     */
    public DeploymentStrategy getStrategy(PlatformTypeEnum platformTypeEnum) {
        if (platformTypeEnum == PlatformTypeEnum.AUTONOMY) {
            return new P2pDeploymentStrategy(envService, pollingSync, errorHandlingStrategy);
        } else {
            return new CentralizedDeploymentStrategy(
                envService, pollingSync, remoteNotifySync, errorHandlingStrategy);
        }
    }
}



