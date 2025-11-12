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

package org.secretflow.secretpad.service.fi.serving;

import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.errorcode.ServingErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.manager.integration.serving.AbstractKusciaServingManager;
import org.secretflow.secretpad.persistence.entity.ProjectModelServingDO;
import org.secretflow.secretpad.persistence.repository.ProjectModelServiceRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;

import org.secretflow.v1alpha1.kusciaapi.Serving;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Serving lifecycle service
 * Handles serving creation, deletion, and query operations
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Service
public class ServingLifecycleService extends AbstractKusciaServingManager {
    
    private final ProjectModelServiceRepository projectModelServiceRepository;
    private final EnvService envService;
    private final ServingConfigService servingConfigService;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    
    public ServingLifecycleService(
            ProjectModelServiceRepository projectModelServiceRepository,
            EnvService envService,
            ServingConfigService servingConfigService) {
        this.projectModelServiceRepository = projectModelServiceRepository;
        this.envService = envService;
        this.servingConfigService = servingConfigService;
    }
    
    /**
     * Create serving
     *
     * @param servingId serving ID
     * @param projectId project ID
     * @param modelId model ID
     * @param partyConfigs party configurations
     * @return serving ID
     */
    public String createServing(String servingId, String projectId, String modelId, 
                               List<?> partyConfigs) {
        // Check permissions
        if (!hasServingCreationPermission(partyConfigs)) {
            log.debug("Skip serving creation: no permission, platformType={}, nodeId={}", 
                    platformType, envService.getPlatformNodeId());
            return servingId;
        }
        
        // Check if already exists
        Optional<ProjectModelServingDO> existingServing = projectModelServiceRepository.findById(servingId);
        if (existingServing.isPresent()) {
            log.info("Serving already exists, returning existing servingId: {}", servingId);
            return servingId;
        }
        
        try {
            // Build serving configuration
            // Note: jobId is same as servingId, targetNode is current platform node ID
            String jobId = servingId;
            String targetNode = envService.getPlatformNodeId();
            
            ServingConfigService.ServingConfigInfo configInfo = 
                servingConfigService.buildServingConfig(projectId, modelId, jobId, partyConfigs, targetNode);
            
            // Create Kuscia serving
            createKusciaServing(servingId, configInfo);
            
            // Save to database
            saveServingToDatabase(projectId, servingId, configInfo);
            
            return servingId;
            
        } catch (Exception e) {
            log.error("Create serving failed: projectId={}, modelId={}", projectId, modelId, e);
            throw SecretpadException.of(ServingErrorCode.CREATE_SERVING_ERROR, e.getMessage());
        }
    }
    
    /**
     * Delete serving
     *
     * @param servingId serving ID
     */
    public void deleteServing(String servingId) {
        log.info("Starting serving deletion: servingId={}", servingId);
        
        try {
            // Check permissions
            if (!hasServingDeletionPermission(servingId)) {
                if (PlatformTypeEnum.EDGE.name().equals(platformType)) {
                    log.debug("Skip serving deletion: no permission, servingId={}", servingId);
                    return;
                }
                throw SecretpadException.of(ServingErrorCode.DELETE_SERVING_ERROR, 
                        "No permission to delete serving");
            }
            
            // Check if serving exists in database
            Optional<ProjectModelServingDO> servingOpt = projectModelServiceRepository.findById(servingId);
            if (servingOpt.isEmpty()) {
                log.info("Serving not found in database, skip deletion: servingId={}", servingId);
                return;
            }
            
            boolean kusciaDeleteSuccess = false;
            
            // Step 1: Try to delete from Kuscia
            try {
                Serving.DeleteServingRequest deleteRequest = Serving.DeleteServingRequest.newBuilder()
                        .setServingId(servingId)
                        .build();
                
                super.delete(deleteRequest);
                kusciaDeleteSuccess = true;
                log.info("Kuscia serving deleted successfully: servingId={}", servingId);
            } catch (Exception e) {
                log.warn("Failed to delete Kuscia serving (will still delete DB record): servingId={}, error={}", 
                        servingId, e.getMessage());
            }
            
            // Step 2: Delete from database
            try {
                projectModelServiceRepository.deleteById(servingId);
                log.info("Database serving record deleted successfully: servingId={}", servingId);
            } catch (Exception e) {
                log.error("Failed to delete serving from database: servingId={}, error={}", 
                        servingId, e.getMessage(), e);
                throw SecretpadException.of(ServingErrorCode.DELETE_SERVING_ERROR, 
                        "Failed to delete serving from database: " + e.getMessage());
            }
            
            // Log final status
            if (kusciaDeleteSuccess) {
                log.info("Serving deletion completed successfully (Kuscia + DB): servingId={}", servingId);
            } else {
                log.warn("Serving deletion partially completed (DB only, Kuscia failed): servingId={}", servingId);
            }
            
        } catch (SecretpadException e) {
            throw e;
        } catch (Exception e) {
            if (PlatformTypeEnum.EDGE.name().equals(platformType)) {
                log.debug("Edge node delete exception ignored: servingId={}", servingId);
                return;
            }
            log.error("Delete serving failed with unexpected error: servingId={}", servingId, e);
            throw SecretpadException.of(ServingErrorCode.DELETE_SERVING_ERROR, 
                    "Delete serving failed: " + e.getMessage());
        }
    }
    
    /**
     * Query serving status
     *
     * @param servingId serving ID
     * @return serving status VO
     */
    public ServingStatusVO queryServingStatus(String servingId) {
        try {
            Serving.QueryServingRequest queryRequest = Serving.QueryServingRequest.newBuilder()
                    .setServingId(servingId)
                    .build();
            
            Serving.QueryServingResponse response = super.query(queryRequest);
            
            if (response.getStatus().getCode() != 0 || !response.hasData()) {
                if (PlatformTypeEnum.EDGE.name().equals(platformType)) {
                    log.debug("Edge node serving not found: servingId={}", servingId);
                    return null;
                }
                throw SecretpadException.of(ServingErrorCode.QUERY_SERVING_ERROR, 
                        "Query serving failed: " + response.getStatus().getMessage());
            }
            
            return buildServingStatusVO(servingId, response.getData());
            
        } catch (Exception e) {
            if (PlatformTypeEnum.EDGE.name().equals(platformType)) {
                log.debug("Edge node query exception: servingId={}", servingId);
                return null;
            }
            log.error("Query serving status failed: servingId={}", servingId, e);
            throw SecretpadException.of(ServingErrorCode.QUERY_SERVING_ERROR, 
                    "Query serving status failed: " + e.getMessage());
        }
    }
    
    /**
     * Check if serving exists
     *
     * @param servingId serving ID
     * @return true if exists, false otherwise
     */
    public boolean exists(String servingId) {
        return projectModelServiceRepository.findById(servingId).isPresent();
    }
    
    // Private helper methods
    
    private void createKusciaServing(String servingId, ServingConfigService.ServingConfigInfo configInfo) {
        Serving.CreateServingRequest createServingRequest = Serving.CreateServingRequest.newBuilder()
                .setInitiator(configInfo.getInitiator())
                .setServingId(servingId)
                .setServingInputConfig(configInfo.getServingInputConfig())
                .addAllParties(configInfo.getServingParties())
                .build();
        
        Serving.CreateServingResponse response = super.create(createServingRequest);
        log.info("Create serving result: {}", response.getStatus());
        
        if (response.getStatus().getCode() != 0) {
            throw SecretpadException.of(ServingErrorCode.CREATE_SERVING_ERROR, 
                "Create serving failed: " + response.getStatus().getMessage());
        }
        
        log.info("Serving created successfully: servingId={}, initiator={}", servingId, configInfo.getInitiator());
    }
    
    private void saveServingToDatabase(String projectId, String servingId, 
                                      ServingConfigService.ServingConfigInfo configInfo) {
        ProjectModelServingDO projectModelServingDO = ProjectModelServingDO.builder()
                .servingId(servingId)
                .projectId(projectId)
                .servingStats("init")
                .parties(configInfo.getServingPartiesStrJson())
                .servingInputConfig(configInfo.getServingInputConfig())
                .initiator(configInfo.getInitiator())
                .build();
        
        projectModelServiceRepository.save(projectModelServingDO);
    }
    
    private ServingStatusVO buildServingStatusVO(String servingId, Serving.QueryServingResponseData responseData) {
        ServingStatusVO.ServingStatusVOBuilder builder = ServingStatusVO.builder()
                .servingId(servingId);
        
        if (responseData.getStatus() != null) {
            builder.state(responseData.getStatus().getState())
                   .available("Available".equals(responseData.getStatus().getState()))
                   .createTime(responseData.getStatus().getCreateTime());
            
            // CRITICAL: Extract party statuses (including endpoints)
            if (responseData.getStatus().getPartyStatusesCount() > 0) {
                List<ServingStatusVO.PartyStatus> partyStatuses = new ArrayList<>();
                
                for (Serving.PartyServingStatus partyStatus : responseData.getStatus().getPartyStatusesList()) {
                    // Extract endpoints
                    Map<String, String> endpoints = new HashMap<>();
                    for (Serving.ServingPartyEndpoint endpoint : partyStatus.getEndpointsList()) {
                        endpoints.put(endpoint.getPortName(), endpoint.getEndpoint());
                    }
                    
                    ServingStatusVO.PartyStatus party = ServingStatusVO.PartyStatus.builder()
                            .nodeId(partyStatus.getDomainId())
                            .nodeName(partyStatus.getDomainId())  // Use domain_id as name
                            .state(partyStatus.getState())
                            .endpoints(endpoints)
                            .build();
                    
                    partyStatuses.add(party);
                }
                
                builder.partyStatuses(partyStatuses);
            }
        } else {
            builder.state("Unknown")
                   .available(false);
        }
        
        return builder.build();
    }
    
    private boolean hasServingCreationPermission(List<?> partyConfigs) {
        // Simplified permission check
        return true; // Will be implemented with proper permission manager
    }
    
    private boolean hasServingDeletionPermission(String servingId) {
        // Simplified permission check
        return true; // Will be implemented with proper permission manager
    }
}



