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

package org.secretflow.secretpad.common.util;

import org.secretflow.secretpad.common.enums.PlatformTypeEnum;

/**
 * Deployment mode utility class for handling different deployment scenarios
 * Provides unified logic for job operation permissions and status handling
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
public class DeploymentModeUtils {

    /**
     * Check if current node has job operation permission based on deployment mode
     * 
     * @param platformType current platform type
     * @param requestNodeId requesting node ID
     * @param initiatorNodeId job initiator node ID
     * @return true if has permission, false otherwise
     */
    public static boolean hasJobOperationPermission(PlatformTypeEnum platformType, 
                                                   String requestNodeId, 
                                                   String initiatorNodeId) {
        // P2P mode: only initiator can operate
        if (PlatformTypeEnum.AUTONOMY.equals(platformType)) {
            return requestNodeId.equals(initiatorNodeId);
        }
        
        // Center and Edge mode: center node can operate all jobs
        if (PlatformTypeEnum.CENTER.equals(platformType) || PlatformTypeEnum.EDGE.equals(platformType)) {
            return true; // Center node has permission to operate all jobs
        }
        
        // Default case: only initiator can operate
        return requestNodeId.equals(initiatorNodeId);
    }

    /**
     * Check if current node should process job status update based on deployment mode
     * 
     * @param platformType current platform type
     * @param currentNodeId current node ID
     * @param initiatorNodeId job initiator node ID
     * @return true if should process, false otherwise
     */
    public static boolean shouldProcessJobStatusUpdate(PlatformTypeEnum platformType,
                                                      String currentNodeId,
                                                      String initiatorNodeId) {
        // P2P mode: only initiator processes status updates
        if (PlatformTypeEnum.AUTONOMY.equals(platformType)) {
            return currentNodeId.equals(initiatorNodeId);
        }
        
        // Center and Edge mode: center node processes all job status updates
        if (PlatformTypeEnum.CENTER.equals(platformType) || PlatformTypeEnum.EDGE.equals(platformType)) {
            return true; // Center node processes all job status updates
        }
        
        // Default case: only initiator processes
        return currentNodeId.equals(initiatorNodeId);
    }

    /**
     * Get initial job status based on deployment mode
     * 
     * @param platformType current platform type
     * @return initial job status
     */
    public static String getInitialJobStatus(PlatformTypeEnum platformType) {
        // Center mode: initial status is CREATED
        // Edge and P2P mode: initial status is PENDING_APPROVAL
        if (PlatformTypeEnum.CENTER.equals(platformType)) {
            return "CREATED";
        } else {
            return "PENDING_APPROVAL";
        }
    }

    /**
     * Determine the initiator node for serving based on deployment mode
     * 
     * @param platformType platform deployment type
     * @param servingParties serving parties list
     * @param partyConfigs party configurations
     * @param envService environment service for additional checks
     * @return initiator node ID
     */
    public static String determineServingInitiator(PlatformTypeEnum platformType,
            java.util.List<?> servingParties,
            java.util.List<?> partyConfigs,
            Object envService) {
        switch (platformType) {
            case AUTONOMY:
                // P2P模式：使用当前节点实例中的参与方
                // 由于类型复杂，这里简化处理，返回第一个配置的节点
                try {
                    java.lang.reflect.Method getNodeIdMethod = partyConfigs.get(0).getClass().getMethod("getNodeId");
                    return (String) getNodeIdMethod.invoke(partyConfigs.get(0));
                } catch (Exception e) {
                    // 兜底逻辑
                    return "default-node";
                }
            case CENTER:
            case EDGE:
                // 中心化和边缘模式：使用平台节点作为发起方
                try {
                    java.lang.reflect.Method getPlatformNodeIdMethod = envService.getClass().getMethod("getPlatformNodeId");
                    return (String) getPlatformNodeIdMethod.invoke(envService);
                } catch (Exception e) {
                    // 兜底逻辑
                    try {
                        java.lang.reflect.Method getNodeIdMethod = partyConfigs.get(0).getClass().getMethod("getNodeId");
                        return (String) getNodeIdMethod.invoke(partyConfigs.get(0));
                    } catch (Exception ex) {
                        return "default-node";
                    }
                }
            default:
                // 兜底逻辑
                try {
                    java.lang.reflect.Method getNodeIdMethod = partyConfigs.get(0).getClass().getMethod("getNodeId");
                    return (String) getNodeIdMethod.invoke(partyConfigs.get(0));
                } catch (Exception e) {
                    return "default-node";
                }
        }
    }

    /**
     * Determine serving initiator based on deployment mode
     * 
     * @param platformType current platform type
     * @param platformNodeId platform node ID
     * @param fallbackNodeId fallback node ID when no suitable initiator found
     * @return initiator node ID
     */
    public static String determineServingInitiator(PlatformTypeEnum platformType,
                                                  String platformNodeId,
                                                  String fallbackNodeId) {
        // P2P mode: use current node instance participant
        if (PlatformTypeEnum.AUTONOMY.equals(platformType)) {
            // This should be handled by caller with specific logic for finding node in current instance
            return fallbackNodeId;
        }
        
        // Center and Edge mode: center node acts as initiator
        if (PlatformTypeEnum.CENTER.equals(platformType) || PlatformTypeEnum.EDGE.equals(platformType)) {
            return platformNodeId;
        }
        
        // Fallback logic
        return fallbackNodeId;
    }

    /**
     * Check if deployment mode is centralized (CENTER or EDGE)
     * 
     * @param platformType current platform type
     * @return true if centralized, false otherwise
     */
    public static boolean isCentralized(PlatformTypeEnum platformType) {
        return PlatformTypeEnum.CENTER.equals(platformType) || PlatformTypeEnum.EDGE.equals(platformType);
    }

    /**
     * Check if deployment mode is P2P (AUTONOMY)
     * 
     * @param platformType current platform type
     * @return true if P2P, false otherwise
     */
    public static boolean isP2P(PlatformTypeEnum platformType) {
        return PlatformTypeEnum.AUTONOMY.equals(platformType);
    }

    /**
     * Check if deployment mode is center
     * 
     * @param platformType current platform type
     * @return true if center, false otherwise
     */
    public static boolean isCenter(PlatformTypeEnum platformType) {
        return PlatformTypeEnum.CENTER.equals(platformType);
    }

    /**
     * Check if deployment mode is edge
     * 
     * @param platformType current platform type
     * @return true if edge, false otherwise
     */
    public static boolean isEdge(PlatformTypeEnum platformType) {
        return PlatformTypeEnum.EDGE.equals(platformType);
    }
}