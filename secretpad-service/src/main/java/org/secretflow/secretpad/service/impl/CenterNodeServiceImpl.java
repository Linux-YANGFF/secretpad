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

package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.service.CenterNodeService;
import org.secretflow.secretpad.service.EnvService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Center node service implementation
 *
 * @author yangfangfan
 * @date 2025/08/27
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CenterNodeServiceImpl implements CenterNodeService {

    private final EnvService envService;
    private final NodeRepository nodeRepository;

    @Override
    public boolean isCenterNode(String nodeId) {
        if (StringUtils.isBlank(nodeId)) {
            return false;
        }
        return envService.isCenter() && StringUtils.equals(nodeId, envService.getPlatformNodeId());
    }

    @Override
    public String getCenterNodeId() {
        return envService.isCenter() ? envService.getPlatformNodeId() : null;
    }

    @Override
    public String getCenterNodeName() {
        return "Center Node";
    }

    @Override
    public boolean validateCenterNodeForVoting(String nodeId) {
        // For center node, we skip database validation since it's not stored in NodeDO table
        return isCenterNode(nodeId);
    }

    @Override
    public boolean ensureCenterNodeVirtualRecord() {
        if (!envService.isCenter()) {
            log.warn("Not in center mode, skip center node validation");
            return false;
        }

        String centerNodeId = getCenterNodeId();
        if (StringUtils.isBlank(centerNodeId)) {
            log.warn("Center node ID is blank, cannot validate center node");
            return false;
        }

        // For center node, we don't need to create database records
        // Center node validation is handled through configuration and environment service
        log.debug("Center node validation passed for node: {}", centerNodeId);
        return true;
    }

    @Override
    public boolean centerNodeVirtualRecordExists() {
        if (!envService.isCenter()) {
            return false;
        }

        String centerNodeId = getCenterNodeId();
        if (StringUtils.isBlank(centerNodeId)) {
            return false;
        }

        // Center node existence is determined by configuration, not database records
        // If we're in center mode and have a valid center node ID, the center node "exists"
        return true;
    }
}