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

package org.secretflow.secretpad.service.schedule;

import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.util.DeploymentModeUtils;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.entity.ProjectModelServingDO;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.persistence.repository.ProjectModelServiceRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.FiServingService;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Serving resource cleanup scheduled task
 * Periodically scans and cleans up serving resources for finished FI jobs
 *
 * @author yangfangfan
 * @date 2025/11/05
 */
@Slf4j
@Component
public class ServingResourceCleanupTask {

    @Autowired
    private ProjectModelServiceRepository projectModelServiceRepository;

    @Autowired
    private FiProjectJobRepository fiProjectJobRepository;

    @Autowired
    private FiServingService fiServingService;

    @Autowired
    private EnvService envService;

    @Value("${secretpad.platform-type}")
    private String platformType;

    /**
     * Cleanup serving resources for finished jobs
     * Runs every 5 minutes
     */
    @Scheduled(fixedRate = 300000, initialDelay = 120000) // 5 minutes interval, 2 minutes initial delay
    public void cleanupOrphanedServingResources() {
        try {
            // Only center nodes or P2P nodes should perform cleanup
            PlatformTypeEnum platformTypeEnum = PlatformTypeEnum.valueOf(platformType);
            if (!shouldPerformCleanup(platformTypeEnum)) {
                log.debug("Skipping serving cleanup: not authorized for platform type {}", platformType);
                return;
            }

            log.debug("Starting serving resource cleanup task");

            // Get all serving records
            List<ProjectModelServingDO> allServings = projectModelServiceRepository.findAll();
            if (allServings.isEmpty()) {
                log.debug("No serving resources found, cleanup task completed");
                return;
            }

            log.info("Found {} serving resources, checking for cleanup candidates", allServings.size());

            int cleanedCount = 0;
            int errorCount = 0;

            for (ProjectModelServingDO serving : allServings) {
                try {
                    if (shouldCleanupServing(serving)) {
                        cleanupServing(serving);
                        cleanedCount++;
                    }
                } catch (Exception e) {
                    errorCount++;
                    log.error("Failed to cleanup serving: servingId={}, error={}", 
                            serving.getServingId(), e.getMessage(), e);
                }
            }

            if (cleanedCount > 0 || errorCount > 0) {
                log.info("Serving cleanup task completed: cleaned={}, errors={}", cleanedCount, errorCount);
            } else {
                log.debug("Serving cleanup task completed: no resources to cleanup");
            }

        } catch (Exception e) {
            log.error("Error in serving resource cleanup task", e);
        }
    }

    /**
     * Check if current node should perform serving cleanup
     *
     * @param platformTypeEnum platform type
     * @return true if should perform cleanup
     */
    private boolean shouldPerformCleanup(PlatformTypeEnum platformTypeEnum) {
        // Center nodes should always perform cleanup
        if (DeploymentModeUtils.isCenter(platformTypeEnum)) {
            return true;
        }

        // P2P nodes should perform cleanup for their own servings
        if (DeploymentModeUtils.isP2P(platformTypeEnum)) {
            return true;
        }

        // Edge nodes should not perform cleanup
        return false;
    }

    /**
     * Check if a serving should be cleaned up
     *
     * @param serving serving record
     * @return true if should cleanup
     */
    private boolean shouldCleanupServing(ProjectModelServingDO serving) {
        String servingId = serving.getServingId();

        // In P2P mode, only cleanup servings initiated by current node
        PlatformTypeEnum platformTypeEnum = PlatformTypeEnum.valueOf(platformType);
        if (DeploymentModeUtils.isP2P(platformTypeEnum)) {
            String initiator = serving.getInitiator();
            if (initiator != null && !envService.isCurrentNodeEnvironment(initiator)) {
                log.debug("Skipping cleanup for non-initiator serving: servingId={}, initiator={}", 
                        servingId, initiator);
                return false;
            }
        }

        // Find corresponding FI job
        Optional<FiProjectJobDO> jobOpt = fiProjectJobRepository.findByJobId(servingId);

        if (jobOpt.isEmpty()) {
            // Job not found, but serving exists - cleanup orphaned serving
            log.warn("Orphaned serving found (no corresponding job): servingId={}", servingId);
            return true;
        }

        FiProjectJobDO job = jobOpt.get();
        String jobStatus = job.getStatus();

        // Cleanup serving if job is in terminal state
        if (isTerminalStatus(jobStatus)) {
            log.info("Serving cleanup candidate found: servingId={}, jobStatus={}", servingId, jobStatus);
            return true;
        }

        return false;
    }

    /**
     * Check if job status is terminal
     *
     * @param status job status
     * @return true if terminal
     */
    private boolean isTerminalStatus(String status) {
        return CommonJobStatusEnum.SUCCEED.name().equals(status) ||
               CommonJobStatusEnum.FAILED.name().equals(status) ||
               CommonJobStatusEnum.STOPPED.name().equals(status) ||
               CommonJobStatusEnum.CANCELED.name().equals(status) ||
               CommonJobStatusEnum.REJECTED.name().equals(status);
    }

    /**
     * Cleanup serving resources
     *
     * @param serving serving record
     */
    private void cleanupServing(ProjectModelServingDO serving) {
        String servingId = serving.getServingId();

        try {
            log.info("Cleaning up serving resource: servingId={}, projectId={}", 
                    servingId, serving.getProjectId());

            // Delete serving through service (will handle both Kuscia and DB cleanup)
            fiServingService.deleteServing(servingId);

            log.info("Successfully cleaned up serving resource: servingId={}", servingId);

        } catch (Exception e) {
            log.error("Failed to cleanup serving: servingId={}, error={}", servingId, e.getMessage(), e);
            throw e;
        }
    }
}



