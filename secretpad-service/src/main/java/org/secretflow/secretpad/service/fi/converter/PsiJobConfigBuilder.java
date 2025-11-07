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

package org.secretflow.secretpad.service.fi.converter;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.service.constant.DatatableConstants;
import org.secretflow.secretpad.service.handler.CommonDatasourceHandler;

import org.secretflow.v1alpha1.kusciaapi.Job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * PSI job configuration builder
 * Builds Kuscia job configuration using Protocol Buffers builders
 * This replaces the string template approach for better type safety and maintainability
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PsiJobConfigBuilder {
    
    private final CommonDatasourceHandler commonDatasourceHandler;
    
    private static final String DEFAULT_KEY_COLUMN = "id";
    
    /**
     * Build Kuscia job creation request for PSI task
     *
     * @param job the FI project job
     * @return Kuscia job creation request
     */
    public Job.CreateJobRequest build(FiProjectJobDO job) {
        try {
            // Extract party information
            String jobId = job.getJobId();
            String initiatorNodeId = job.getInitiatorNodeIdFromParties();
            String partnerNodeId = job.getPartnerNodeIdFromParties();
            String initiatorTableId = job.getInitiatorTableIdFromParties();
            String partnerTableId = job.getPartnerTableIdFromParties();
            List<String> initiatorKeyColumns = job.getInitiatorKeyColumnsFromParties();
            List<String> partnerKeyColumns = job.getPartnerKeyColumnsFromParties();
            
            // Validate required information
            validatePartyInformation(initiatorNodeId, partnerNodeId, initiatorTableId, partnerTableId);
            
            // Set default key columns if not provided
            if (initiatorKeyColumns == null || initiatorKeyColumns.isEmpty()) {
                initiatorKeyColumns = Arrays.asList(DEFAULT_KEY_COLUMN);
            }
            if (partnerKeyColumns == null || partnerKeyColumns.isEmpty()) {
                partnerKeyColumns = Arrays.asList(DEFAULT_KEY_COLUMN);
            }
            
            // Validate datasource support
            validateDatasourceSupport(initiatorNodeId, initiatorTableId, partnerNodeId, partnerTableId);
            
            // Build job request
            Job.CreateJobRequest.Builder requestBuilder = Job.CreateJobRequest.newBuilder()
                .setJobId(jobId)
                .setInitiator(initiatorNodeId)
                .setMaxParallelism(DatatableConstants.FI_MAX_PARALLELISM);
            
            // Build PSI task
            Job.Task psiTask = buildPsiTask(
                jobId, initiatorNodeId, partnerNodeId,
                initiatorTableId, partnerTableId,
                initiatorKeyColumns, partnerKeyColumns
            );
            
            requestBuilder.addTasks(psiTask);
            
            return requestBuilder.build();
            
        } catch (SecretpadException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to build PSI job config: {}", e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR,
                "Failed to build PSI job config: " + e.getMessage());
        }
    }
    
    /**
     * Build PSI task configuration
     *
     * @param jobId job ID
     * @param initiatorNodeId initiator node ID
     * @param partnerNodeId partner node ID
     * @param initiatorTableId initiator table ID
     * @param partnerTableId partner table ID
     * @param initiatorKeyColumns initiator key columns
     * @param partnerKeyColumns partner key columns
     * @return PSI task
     */
    private Job.Task buildPsiTask(
            String jobId,
            String initiatorNodeId,
            String partnerNodeId,
            String initiatorTableId,
            String partnerTableId,
            List<String> initiatorKeyColumns,
            List<String> partnerKeyColumns) {
        
        String taskId = DatatableConstants.FI_PSI_TASK_PREFIX + jobId;
        
        Job.Task.Builder taskBuilder = Job.Task.newBuilder()
            .setTaskId(taskId)
            .setAlias(taskId)
            .setAppImage(DatatableConstants.SECRET_FLOW_IMAGE);
        
        // Add parties
        taskBuilder.addParties(Job.Party.newBuilder().setDomainId(initiatorNodeId).build());
        taskBuilder.addParties(Job.Party.newBuilder().setDomainId(partnerNodeId).build());
        
        // Build task input config
        String taskInputConfig = buildTaskInputConfig(
            jobId, initiatorNodeId, partnerNodeId,
            initiatorTableId, partnerTableId,
            initiatorKeyColumns, partnerKeyColumns
        );
        
        taskBuilder.setTaskInputConfig(taskInputConfig);
        
        return taskBuilder.build();
    }
    
    /**
     * Build task input configuration as JSON string
     * This builds the secretflow component configuration
     *
     * @param jobId job ID
     * @param initiatorNodeId initiator node ID
     * @param partnerNodeId partner node ID
     * @param initiatorTableId initiator table ID
     * @param partnerTableId partner table ID
     * @param initiatorKeyColumns initiator key columns
     * @param partnerKeyColumns partner key columns
     * @return task input config JSON string
     */
    private String buildTaskInputConfig(
            String jobId,
            String initiatorNodeId,
            String partnerNodeId,
            String initiatorTableId,
            String partnerTableId,
            List<String> initiatorKeyColumns,
            List<String> partnerKeyColumns) {
        
        // For now, delegate to the existing template-based approach
        // This can be refactored to use pure Protocol Buffers or JSON builders
        // when we have the complete PSI component specification
        
        // Build output URIs
        String outputUri1 = DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + 
            initiatorNodeId + "-" + jobId + "-output";
        String outputUri2 = DatatableConstants.FI_PSI_OUTPUT_URI_PREFIX + 
            partnerNodeId + "-" + jobId + "-report";
        
        // Build component configuration (simplified version)
        // In a full implementation, this would build the complete SecretFlow component JSON
        String config = String.format("""
            {
              "sf_datasource_config": {
                "psi": {
                  "keys": ["%s"],
                  "input_table": "%s",
                  "output_table": "%s"
                }
              }
            }
            """,
            String.join(",", initiatorKeyColumns),
            initiatorTableId,
            outputUri1
        );
        
        log.debug("Built PSI task input config for job: {}", jobId);
        
        return config;
    }
    
    /**
     * Validate party information
     *
     * @param initiatorNodeId initiator node ID
     * @param partnerNodeId partner node ID
     * @param initiatorTableId initiator table ID
     * @param partnerTableId partner table ID
     */
    private void validatePartyInformation(
            String initiatorNodeId,
            String partnerNodeId,
            String initiatorTableId,
            String partnerTableId) {
        
        if (initiatorNodeId == null || partnerNodeId == null ||
            initiatorTableId == null || partnerTableId == null) {
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR,
                "Missing required party information in job configuration");
        }
    }
    
    /**
     * Validate datasource support
     *
     * @param initiatorNodeId initiator node ID
     * @param initiatorTableId initiator table ID
     * @param partnerNodeId partner node ID
     * @param partnerTableId partner table ID
     */
    private void validateDatasourceSupport(
            String initiatorNodeId,
            String initiatorTableId,
            String partnerNodeId,
            String partnerTableId) {
        
        try {
            commonDatasourceHandler.validateDatasourceSupport(initiatorNodeId, initiatorTableId);
            commonDatasourceHandler.validateDatasourceSupport(partnerNodeId, partnerTableId);
        } catch (Exception e) {
            throw SecretpadException.of(JobErrorCode.JOB_CONVERTER_ERROR,
                "PSI job datasource validation failed: " + e.getMessage());
        }
    }
}



