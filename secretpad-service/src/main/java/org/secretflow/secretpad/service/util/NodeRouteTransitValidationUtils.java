/*
 * Copyright 2023 Ant Group Co., Ltd.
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

package org.secretflow.secretpad.service.util;

import org.secretflow.secretpad.common.errorcode.NodeRouteErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.NodeRouteDO;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.NodeRouteRepository;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Node route transit configuration validation utility class
 * Used to validate transit routing configuration parameters
 *
 * @author yangfangfan
 * @date 2025/01/15
 */
@Slf4j
@Component
public class NodeRouteTransitValidationUtils {
    
    @Autowired
    private NodeRepository nodeRepository;
    
    @Autowired
    private NodeRouteRepository nodeRouteRepository;
    
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    

    /**
     * Validate transit configuration for node route creation
     * This method validates transit node configuration and ensures proper routing setup
     * 
     * @param isTransit whether this route uses transit node
     * @param transitNodeId transit node ID (required when isTransit is true)
     * @param srcNodeId source node ID
     * @param dstNodeId destination node ID
     */
    public void validateTransitConfiguration(Boolean isTransit, String transitNodeId, String srcNodeId, String dstNodeId) {
        log.info("Validating transit configuration: isTransit={}, transitNodeId={}, srcNodeId={}, dstNodeId={}", 
                isTransit, transitNodeId, srcNodeId, dstNodeId);
        
        // If not a transit route, transitNodeId should be null or empty
        if (isTransit == null || !isTransit) {
            if (StringUtils.isNotBlank(transitNodeId)) {
                log.warn("Transit node ID should be empty when isTransit is false: transitNodeId={}", transitNodeId);
                throw SecretpadException.of(NodeRouteErrorCode.NODE_ROUTE_CONFIG_ERROR, 
                        "Transit node ID should be empty when route is not configured as transit");
            }
            return;
        }
        
        // If it's a transit route, transitNodeId is required
        if (StringUtils.isBlank(transitNodeId)) {
            log.error("Transit node ID is required when isTransit is true");
            throw SecretpadException.of(NodeRouteErrorCode.NODE_ROUTE_CONFIG_ERROR, 
                    "Transit node ID is required when route is configured as transit");
        }
        
        // Validate transit node exists and has correct masterNodeId
        NodeDO transitNode = nodeRepository.findByNodeId(transitNodeId);
        if (transitNode == null) {
            log.error("Transit node does not exist: transitNodeId={}", transitNodeId);
            throw SecretpadException.of(NodeRouteErrorCode.NODE_ROUTE_CONFIG_ERROR, 
                    "Transit node does not exist: " + transitNodeId);
        }
        
        // Validate that transit node's masterNodeId equals 'master'
        if (!"master".equals(transitNode.getMasterNodeId())) {
            log.error("Transit node masterNodeId must be 'master': transitNodeId={}, masterNodeId={}", 
                    transitNodeId, transitNode.getMasterNodeId());
            throw SecretpadException.of(NodeRouteErrorCode.NODE_ROUTE_CONFIG_ERROR, 
                    "Transit node must have masterNodeId equal to 'master'");
        }
        
        // Transit node cannot be the same as source or destination node
        if (StringUtils.equals(transitNodeId, srcNodeId)) {
            log.error("Transit node cannot be the same as source node: transitNodeId={}, srcNodeId={}", 
                    transitNodeId, srcNodeId);
            throw SecretpadException.of(NodeRouteErrorCode.NODE_ROUTE_CONFIG_ERROR, 
                    "Transit node cannot be the same as source node");
        }
        
        if (StringUtils.equals(transitNodeId, dstNodeId)) {
            log.error("Transit node cannot be the same as destination node: transitNodeId={}, dstNodeId={}", 
                    transitNodeId, dstNodeId);
            throw SecretpadException.of(NodeRouteErrorCode.NODE_ROUTE_CONFIG_ERROR, 
                    "Transit node cannot be the same as destination node");
        }
        
        // Validate that current node has route to transit node (edge deployment compatible)
        validateTransitRouteChain(transitNodeId);
        
        log.info("Transit configuration validation completed successfully");
    }
    
    /**
     * Validate transit route chain for edge deployment compatibility
     * In edge deployment mode, each node only stores its own routing information.
     * This method only validates that the current node has a route to the transit node,
     * rather than checking the complete routing chain.
     * 
     * @param srcNodeId source node ID
     * @param transitNodeId transit node ID
     * @param dstNodeId destination node ID
     * @throws SecretpadException if current node cannot reach transit node
     */
    private void validateTransitRouteChain(String transitNodeId) {
        // Check if current node has route to transit node
        Optional<NodeRouteDO> currentToTransitRoute = nodeRouteRepository
                .findBySrcNodeIdAndDstNodeId(localNodeId, transitNodeId);
        
        if (currentToTransitRoute.isEmpty()) {
            log.error("Route from current node to transit node does not exist: {} -> {}", 
                    localNodeId, transitNodeId);
            throw SecretpadException.of(NodeRouteErrorCode.NODE_ROUTE_CONFIG_ERROR, 
                    "Route from current node to transit node does not exist: " + localNodeId + " -> " + transitNodeId);
        }
    }
}