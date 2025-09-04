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

package org.secretflow.secretpad.service;

/**
 * Center node service for handling center node voting logic
 *
 * @author yangfangfan
 * @date 2025/08/27
 */
public interface CenterNodeService {

    /**
     * Check if the given node ID is center node
     *
     * @param nodeId node ID to check
     * @return true if it's center node, false otherwise
     */
    boolean isCenterNode(String nodeId);

    /**
     * Get center node ID
     *
     * @return center node ID
     */
    String getCenterNodeId();

    /**
     * Get center node name for display
     *
     * @return center node name
     */
    String getCenterNodeName();

    /**
     * Validate center node for voting operations
     *
     * @param nodeId node ID to validate
     * @return true if validation passes
     */
    boolean validateCenterNodeForVoting(String nodeId);

    /**
     * Ensure center node virtual record exists in database
     * This method creates a virtual node record for center node if it doesn't exist
     *
     * @return true if virtual record is created or already exists
     */
    boolean ensureCenterNodeVirtualRecord();

    /**
     * Check if center node virtual record exists in database
     *
     * @return true if virtual record exists
     */
    boolean centerNodeVirtualRecordExists();
}