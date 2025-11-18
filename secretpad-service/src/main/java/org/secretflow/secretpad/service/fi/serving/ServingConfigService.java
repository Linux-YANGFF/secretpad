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

import org.secretflow.secretpad.common.constant.KusciaDataSourceConstants;
import org.secretflow.secretpad.common.constant.ServingConstants;
import org.secretflow.secretpad.common.errorcode.ServingErrorCode;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.common.util.ProtoUtils;
import org.secretflow.secretpad.manager.integration.data.DataManager;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.constant.JobConstants;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;
import org.secretflow.secretpad.service.model.serving.ResourceVO;
import secretflow.serving.*;
import secretflow.serving.kuscia.ServingConfig;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.util.JsonFormat;
import org.secretflow.v1alpha1.kusciaapi.Domaindata;
import org.secretflow.v1alpha1.kusciaapi.Serving;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

import static org.secretflow.secretpad.service.util.JobUtils.parseMemorySize;

/**
 * Serving configuration service
 * Handles serving configuration building and validation
 * 
 * This implementation provides COMPLETE serving configuration building,
 * including feature mappings, model configs, resource optimization, etc.
 * Migrated from FiServingServiceImpl for new architecture.
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServingConfigService {
    
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final FiProjectJobRepository fiProjectJobRepository;
    private final DataManager dataManager;
    
    private static final String PROTOCOL_HTTP = "http";
    
    // JsonFormat.TypeRegistry for protobuf serialization
    private final JsonFormat.TypeRegistry typeRegistry = JsonFormat.TypeRegistry.newBuilder()
            .add(ServingConfig.KusciaServingConfig.getDescriptor())
            .add(ServingConfig.KusciaServingConfig.PartyConfig.getDescriptor())
            .add(ModelConfigOuterClass.ModelConfig.getDescriptor())
            .add(FeatureConfig.FeatureSourceConfig.getDescriptor())
            .add(ServerConfigOuterClass.ServerConfig.getDescriptor())
            .add(ClusterConfigOuterClass.ChannelDesc.getDescriptor())
            .build();
    
    /**
     * Build serving configuration with COMPLETE logic migrated from FiServingServiceImpl
     *
     * @param projectId project ID
     * @param modelId model ID
     * @param jobId job ID  
     * @param partyConfigs party configurations (expected to be List<PredictModelServingRequest.PartyConfig>)
     * @param targetNode target node for data query
     * @return serving configuration info
     */
    public ServingConfigInfo buildServingConfig(String projectId, String modelId, String jobId,
                                                List<?> partyConfigs, String targetNode) {
        log.info("Building COMPLETE serving config: projectId={}, modelId={}, jobId={}", 
                projectId, modelId, jobId);
        
        try {
            // Parse party configs
            List<PredictModelServingRequest.PartyConfig> typedPartyConfigs = parsePartyConfigs(partyConfigs);
            
            // Use ServingConfigBuilder to build complete configuration
            ServingConfigBuilder builder = new ServingConfigBuilder(jobId); // Pass jobId for PSI output file name
            typedPartyConfigs.forEach(party -> builder.addPartyConfig(modelId, party, targetNode));
            
            ServingConfigInfo configInfo = builder.build(projectId, jobId, typedPartyConfigs);
            
            log.info("Built complete serving config: parties={}, initiator={}", 
                    configInfo.getServingParties().size(), configInfo.getInitiator());
            
            return configInfo;
            
        } catch (Exception e) {
            log.error("Failed to build serving config: {}", e.getMessage(), e);
            throw SecretpadException.of(ServingErrorCode.CREATE_SERVING_ERROR,
                    "Failed to build serving config: " + e.getMessage());
        }
    }
    
    /**
     * Parse party configs from generic list
     */
    @SuppressWarnings("unchecked")
    private List<PredictModelServingRequest.PartyConfig> parsePartyConfigs(List<?> partyConfigs) {
        if (partyConfigs == null || partyConfigs.isEmpty()) {
            throw SecretpadException.of(ServingErrorCode.PARAM_ERROR,
                    "Party configs cannot be null or empty");
        }
        
        // If already typed, return directly
        if (partyConfigs.get(0) instanceof PredictModelServingRequest.PartyConfig) {
            return (List<PredictModelServingRequest.PartyConfig>) partyConfigs;
        }
        
        // Otherwise, try to parse from JSON
        try {
            String json = objectMapper.writeValueAsString(partyConfigs);
            return objectMapper.readValue(json, 
                    new TypeReference<List<PredictModelServingRequest.PartyConfig>>() {});
        } catch (Exception e) {
            throw SecretpadException.of(ServingErrorCode.PARAM_ERROR,
                    "Failed to parse party configs: " + e.getMessage());
        }
    }
    
    /**
     * Configuration builder - unified logic for building serving configuration
     * Migrated from FiServingServiceImpl.ServingConfigBuilder
     */
    private class ServingConfigBuilder {
        private final List<Serving.ServingParty> servingParties = new ArrayList<>();
        private final List<String> servingPartiesStr = new ArrayList<>();
        private final ServingConfig.KusciaServingConfig.Builder kusciaConfigBuilder = ServingConfig.KusciaServingConfig.newBuilder();
        private final List<String> inputFeaturelist = new ArrayList<>();
        private final String jobId; // CRITICAL: Used to construct PSI output file name
        
        public ServingConfigBuilder(String jobId) {
            this.jobId = jobId;
        }
        
        public void addPartyConfig(String modelId, PredictModelServingRequest.PartyConfig party, String targetNode) {
            String domainId = party.getNodeId();
            Map<String, String> featureMapping = processFeatures(party);
            Domaindata.DomainData domainData = dataManager.queryDomainData(domainId, modelId, targetNode);
            
            // Build and add party config
            kusciaConfigBuilder.putPartyConfigs(domainId, createPartyConfig(featureMapping, modelId, domainData, party));
            
            // Build and add serving party
            Serving.ServingParty servingParty = createServingParty(domainId, party);
            servingParties.add(servingParty);
            servingPartiesStr.add(ProtoUtils.toJsonString(servingParty, typeRegistry));
        }
        
        private Map<String, String> processFeatures(PredictModelServingRequest.PartyConfig party) {
            Map<String, String> featureMapping = new HashMap<>();
            party.getFeatures().forEach(feature -> {
                validateFeatureNames(feature);
                inputFeaturelist.add(feature.getOfflineName());
                featureMapping.put(feature.getOnlineName(), feature.getOfflineName());
            });
            return featureMapping;
        }
        
        private void validateFeatureNames(PredictModelServingRequest.PartyConfig.Feature feature) {
            if (!feature.getOnlineName().equals(feature.getOfflineName())) {
                throw SecretpadException.of(ServingErrorCode.PARAM_ERROR, 
                    String.format("Feature name mismatch: %s != %s", feature.getOnlineName(), feature.getOfflineName()));
            }
        }
        
        private ServingConfig.KusciaServingConfig.PartyConfig createPartyConfig(
                Map<String, String> featureMapping, String modelId, Domaindata.DomainData domainData, 
                PredictModelServingRequest.PartyConfig party) {
            return ServingConfig.KusciaServingConfig.PartyConfig.newBuilder()
                .setServerConfig(ServerConfigOuterClass.ServerConfig.newBuilder()
                    .putAllFeatureMapping(featureMapping).build())
                .setModelConfig(createModelConfig(modelId, domainData))
                .setFeatureSourceConfig(createFeatureSourceConfig(party, jobId)) // Pass jobId
                .setChannelDesc(ClusterConfigOuterClass.ChannelDesc.newBuilder()
                    .setProtocol(PROTOCOL_HTTP).build())
                .build();
        }
        
        private Serving.ServingParty createServingParty(String domainId, PredictModelServingRequest.PartyConfig party) {
            Serving.ServingParty.Builder builder = Serving.ServingParty.newBuilder()
                .setDomainId(domainId)
                .setAppImage(JobConstants.SECRETFLOW_SERVING_IMAGE);
            
            party.getResources().forEach(resource -> ServingResourceManager.addResourceToParty(resource, party.getNodeId(), builder));
            return builder.build();
        }
        
        public ServingConfigInfo build(String projectId, String jobId, 
                List<PredictModelServingRequest.PartyConfig> partyConfigs) {
            return new ServingConfigInfo(
                ServingResourceManager.optimizeResourceConfig(servingParties),
                servingPartiesStr,
                ProtoUtils.toJsonString(kusciaConfigBuilder.build(), typeRegistry),
                determineInitiator(projectId, jobId, servingParties, partyConfigs)
            );
        }
    }
    
    /**
     * Create model configuration
     */
    private ModelConfigOuterClass.ModelConfig createModelConfig(String modelId, Domaindata.DomainData domainData) {
        return ModelConfigOuterClass.ModelConfig.newBuilder()
                .setModelId(modelId)
                .setBasePath("/")
                .setSourcePath(domainData.getDomaindataId())
                .setSourceType(ModelConfigOuterClass.SourceType.ST_DP)
                .build();
    }
    
    private FeatureConfig.FeatureSourceConfig createFeatureSourceConfig(
            PredictModelServingRequest.PartyConfig party, String jobId) {
        FeatureConfig.FeatureSourceConfig featureSourceConfig = FeatureConfig.FeatureSourceConfig.newBuilder().build();
        
        String psiOutputFileName = buildPsiOutputFileName(jobId);
        String kusciaDataPath = KusciaDataSourceConstants.DEFAULT_DATA_SOURCE_PATH + "/" + psiOutputFileName;
        
        log.debug("Constructed PSI output file path for party {}: {}", party.getNodeId(), kusciaDataPath);
        
        return featureSourceConfig.toBuilder()
                .setCsvOpts(FeatureConfig.CsvOptions.newBuilder()
                        .setFilePath(kusciaDataPath)
                        .setIdName(party.getJoinId())
                        .build())
                .build();
    }
    
    private String buildPsiOutputFileName(String jobId) {
        FiProjectJobDO fiJob = fiProjectJobRepository.findByJobId(jobId)
                .orElseThrow(() -> SecretpadException.of(ServingErrorCode.PARAM_ERROR,
                        "FI job not found: " + jobId));
        
        String initiatorNodeId = fiJob.getInitiatorNodeIdFromParties();
        if (initiatorNodeId == null || initiatorNodeId.isEmpty()) {
            throw SecretpadException.of(ServingErrorCode.PARAM_ERROR,
                    "Cannot determine initiator node ID for FI job: " + jobId);
        }
        
        String psiOutputFileName = String.format("fi-psi-%s-%s-output", initiatorNodeId, jobId);
        
        log.info("Built PSI output file name: {} for job: {}, initiator: {}", 
                psiOutputFileName, jobId, initiatorNodeId);
        
        return psiOutputFileName;
    }
    
    /**
     * Resource manager - unified logic for resource configuration
     * Migrated from FiServingServiceImpl.ServingResourceManager
     */
    private static class ServingResourceManager {
        
        /**
         * Add resource configuration to party
         */
        public static void addResourceToParty(ResourceVO resource, String nodeId, Serving.ServingParty.Builder servingPartyBuilder) {
            validateResourceConfig(resource, nodeId);
            
            Serving.Resource.Builder resourceBuilder = Serving.Resource.newBuilder()
                    .setMinCpu(resource.getMinCPU())
                    .setMaxCpu(resource.getMaxCPU())
                    .setMinMemory(resource.getMinMemory())
                    .setMaxMemory(resource.getMaxMemory());
            
            servingPartyBuilder.addResources(resourceBuilder);
        }

        /**
         * Optimize resource configuration
         */
        public static List<Serving.ServingParty> optimizeResourceConfig(List<Serving.ServingParty> servingParties) {
            return servingParties.stream()
                    .map(ServingResourceManager::optimizePartyResource)
                    .collect(Collectors.toList());
        }
        
        /**
         * Optimize single party resource configuration
         */
        private static Serving.ServingParty optimizePartyResource(Serving.ServingParty originalParty) {
            Serving.ServingParty.Builder filteredBuilder = originalParty.toBuilder();
            filteredBuilder.clearResources();
            
            for (Serving.Resource resource : originalParty.getResourcesList()) {
                addOptimizedResource(resource, originalParty.getDomainId(), filteredBuilder);
            }
            
            return filteredBuilder.build();
        }

        /**
         * Add optimized resource configuration
         */
        private static void addOptimizedResource(Serving.Resource resource, String domainId, Serving.ServingParty.Builder filteredBuilder) {
            ResourceValues values = parseResourceValues(resource, domainId);
            
            if (isInvalidResource(values)) {
                log.warn("Invalid resource configuration for node: {}, skipping", domainId);
                return;
            }
            
            ResourceValues optimizedValues = optimizeResourceValues(values);
            Serving.Resource optimizedResource = buildOptimizedResource(optimizedValues);
            
            filteredBuilder.addResources(optimizedResource);
        }
        
        /**
         * Parse resource values
         */
        private static ResourceValues parseResourceValues(Serving.Resource resource, String domainId) {
            return new ResourceValues(
                stringToDouble(resource.getMinCpu(), domainId),
                stringToDouble(resource.getMaxCpu(), domainId),
                parseMemorySize(resource.getMinMemory(), domainId),
                parseMemorySize(resource.getMaxMemory(), domainId)
            );
        }
        
        /**
         * Check if resource configuration is invalid
         */
        private static boolean isInvalidResource(ResourceValues values) {
            return values.maxCPU == 0 && values.minCPU == values.maxCPU && 
                   values.maxMemory == 0 && values.minMemory == values.maxMemory;
        }
        
        /**
         * Optimize resource values
         */
        private static ResourceValues optimizeResourceValues(ResourceValues values) {
            double minCPU = buildMinCpuValue(values.minCPU);
            double minMemory = buildMinMemoryValue(values.minMemory);
            double maxCPU = buildMaxCpuValue(values.maxCPU, minCPU);
            double maxMemory = buildMaxMemoryValue(values.maxMemory, minMemory);
            
            return new ResourceValues(minCPU, maxCPU, minMemory, maxMemory);
        }
        
        /**
         * Build optimized resource object
         */
        private static Serving.Resource buildOptimizedResource(ResourceValues values) {
            return Serving.Resource.newBuilder()
                    .setMinCpu(String.valueOf(values.minCPU))
                    .setMaxCpu(String.valueOf(values.maxCPU))
                    .setMinMemory(String.valueOf(values.minMemory).concat(ServingConstants.DEFAULT_MEMORY_UNIT))
                    .setMaxMemory(String.valueOf(values.maxMemory).concat(ServingConstants.DEFAULT_MEMORY_UNIT))
                    .build();
        }
        
        /**
         * Resource values wrapper class
         */
        private static class ResourceValues {
            final double minCPU;
            final double maxCPU;
            final double minMemory;
            final double maxMemory;
            
            ResourceValues(double minCPU, double maxCPU, double minMemory, double maxMemory) {
                this.minCPU = minCPU;
                this.maxCPU = maxCPU;
                this.minMemory = minMemory;
                this.maxMemory = maxMemory;
            }
        }
        
        /**
         * Validate resource configuration
         */
        private static void validateResourceConfig(ResourceVO resource, String nodeId) {
            double minCPU = stringToDouble(resource.getMinCPU(), nodeId);
            double maxCPU = stringToDouble(resource.getMaxCPU(), nodeId);
            if (minCPU > maxCPU || maxCPU < 0) {
                throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "CPU value setting error for nodeId: " + nodeId);
            }

            double minMemory = parseMemorySize(resource.getMinMemory(), nodeId);
            double maxMemory = parseMemorySize(resource.getMaxMemory(), nodeId);
            if (minMemory > maxMemory || maxMemory < 0) {
                throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, "Memory value setting error for nodeId: " + nodeId);
            }
        }
        
        /**
         * String to double conversion
         */
        private static double stringToDouble(String str, String nodeId) {
            try {
                return Double.parseDouble(str);
            } catch (NumberFormatException e) {
                throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, e, "Invalid resource value for nodeId: " + nodeId);
            }
        }
        
        /**
         * Build minimum CPU value
         */
        private static double buildMinCpuValue(double minCpu) {
            return Math.max(minCpu, ServingConstants.DEFAULT_CPU);
        }
        
        /**
         * Build maximum CPU value
         */
        private static double buildMaxCpuValue(double maxCpu, double minCpu) {
            maxCpu = Math.max(maxCpu, ServingConstants.DEFAULT_CPU);
            return Math.max(maxCpu, minCpu);
        }
        
        /**
         * Build minimum memory value
         */
        private static double buildMinMemoryValue(double minMemory) {
            return Math.max(minMemory, ServingConstants.DEFAULT_MEMORY);
        }
        
        /**
         * Build maximum memory value
         */
        private static double buildMaxMemoryValue(double maxMemory, double minMemory) {
            maxMemory = Math.max(maxMemory, ServingConstants.DEFAULT_MEMORY);
            return Math.max(maxMemory, minMemory);
        }
    }
    
    /**
     * Determine initiator node
     * Priority: find role=initiator in FiProjectJobDO parties field
     */
    private String determineInitiator(String projectId, String jobId, 
            List<Serving.ServingParty> servingParties, 
            List<PredictModelServingRequest.PartyConfig> partyConfigs) {
        
        // Try to find initiator from FiProjectJobDO
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(jobId);
        if (jobOpt.isPresent()) {
            String initiatorFromJob = jobOpt.get().getInitiatorNodeIdFromParties();
            if (initiatorFromJob != null && !initiatorFromJob.isEmpty()) {
                log.info("Initiator determined from job parties: {}", initiatorFromJob);
                return initiatorFromJob;
            }
        }
        
        // Fallback: use first party config
        if (!partyConfigs.isEmpty()) {
            String fallbackInitiator = partyConfigs.get(0).getNodeId();
            log.warn("Initiator not found in job, using first party as fallback: {}", fallbackInitiator);
            return fallbackInitiator;
        }
        
        // Last resort: use first serving party
        if (!servingParties.isEmpty()) {
            String lastResortInitiator = servingParties.get(0).getDomainId();
            log.warn("Initiator not found, using first serving party as last resort: {}", lastResortInitiator);
            return lastResortInitiator;
        }
        
        throw SecretpadException.of(ServingErrorCode.CREATE_SERVING_ERROR, 
                "Cannot determine initiator: no parties found");
    }
    
    /**
     * Serving configuration information
     */
    @Data
    public static class ServingConfigInfo {
        private final List<Serving.ServingParty> servingParties;
        private final List<String> servingPartiesStr;
        private final String servingInputConfig;
        private final String initiator;
        
        public ServingConfigInfo(List<Serving.ServingParty> servingParties,
                                List<String> servingPartiesStr,
                                String servingInputConfig,
                                String initiator) {
            this.servingParties = servingParties;
            this.servingPartiesStr = servingPartiesStr;
            this.servingInputConfig = servingInputConfig;
            this.initiator = initiator;
        }
        
        public String getServingPartiesStrJson() {
            return JsonUtils.toJSONString(servingPartiesStr);
        }
    }
}
