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

package org.secretflow.secretpad.service.fi.kuscia;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.secretpad.manager.integration.job.JobManager;

import org.secretflow.v1alpha1.kusciaapi.Job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Kuscia job manager
 * Handles Kuscia job operations (create, query, restart, stop, delete)
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KusciaJobManager {
    
    private final KusciaGrpcClientAdapter kusciaGrpcClientAdapter;
    private final JobManager jobManager;
    
    /**
     * Check if job exists in Kuscia
     *
     * @param jobId job ID
     * @return true if job exists, false otherwise
     */
    public boolean exists(String jobId) {
        try {
            Job.QueryJobRequest request = Job.QueryJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
            Job.QueryJobResponse response = kusciaGrpcClientAdapter.queryJob(request);
            return response.getStatus().getCode() == 0;
        } catch (Exception e) {
            log.debug("Failed to query job in Kuscia: jobId={}, error={}", jobId, e.getMessage());
            return false;
        }
    }
    
    /**
     * Create job in Kuscia
     *
     * @param request job creation request
     * @return job creation response
     */
    public Job.CreateJobResponse create(Job.CreateJobRequest request) {
        try {
            return kusciaGrpcClientAdapter.createJob(request);
        } catch (Exception e) {
            log.error("Failed to create Kuscia job: jobId={}, error={}", 
                request.getJobId(), e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_CREATE_ERROR,
                "Failed to create Kuscia job: " + e.getMessage());
        }
    }
    
    /**
     * Query job status from Kuscia
     *
     * @param jobId job ID
     * @return job query response
     */
    public Job.QueryJobResponse query(String jobId) {
        try {
            Job.QueryJobRequest request = Job.QueryJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
            return kusciaGrpcClientAdapter.queryJob(request);
        } catch (Exception e) {
            log.error("Failed to query Kuscia job: jobId={}, error={}", jobId, e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS,
                "Failed to query Kuscia job: " + e.getMessage());
        }
    }
    
    /**
     * Restart job in Kuscia
     *
     * @param jobId job ID
     * @return true if restart successful, false if job already succeeded
     */
    public boolean restart(String jobId) {
        try {
            Job.RestartJobRequest request = Job.RestartJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
            Job.RestartJobResponse response = kusciaGrpcClientAdapter.restartJob(request);
            
            if (response.getStatus().getCode() == 0) {
                log.info("Kuscia job restarted successfully: jobId={}", jobId);
                return true;
            } else if (response.getStatus().getCode() == 11211) {
                // Job already succeeded, no need to restart
                log.info("Kuscia job already succeeded, no need to restart: jobId={}", jobId);
                return false;
            } else {
                log.error("Failed to restart Kuscia job: jobId={}, code={}, message={}",
                    jobId, response.getStatus().getCode(), response.getStatus().getMessage());
                throw SecretpadException.of(JobErrorCode.JOB_RESTART_ERROR,
                    "Failed to restart job: " + response.getStatus().getMessage());
            }
        } catch (SecretpadException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to restart Kuscia job: jobId={}, error={}", jobId, e.getMessage(), e);
            throw SecretpadException.of(JobErrorCode.JOB_RESTART_ERROR,
                "Failed to restart job: " + e.getMessage());
        }
    }
    
    /**
     * Stop job in Kuscia
     *
     * @param jobId job ID
     */
    public void stop(String jobId) {
        try {
            Job.StopJobRequest request = Job.StopJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
            kusciaGrpcClientAdapter.stopJob(request);
            log.info("Kuscia job stop request sent: jobId={}", jobId);
        } catch (Exception e) {
            log.warn("Failed to stop Kuscia job: jobId={}, error={}", jobId, e.getMessage());
            // Don't throw exception, stopping is best effort
        }
    }
    
    /**
     * Query job status from Kuscia (simple version for recovery manager)
     *
     * @param jobId job ID
     * @return job status string (e.g., "Succeeded", "Running", "Failed"), or null if not found
     */
    public String queryJobStatus(String jobId) {
        try {
            Job.QueryJobResponse response = query(jobId);
            if (response != null && response.getData() != null) {
                return response.getData().getStatus().getState();
            }
            return null;
        } catch (Exception e) {
            log.warn("Failed to query Kuscia job status: jobId={}, error={}", jobId, e.getMessage());
            return null;
        }
    }
    
    /**
     * Delete job from Kuscia
     *
     * @param jobId job ID
     */
    public void delete(String jobId) {
        try {
            // First check if job exists
            if (!exists(jobId)) {
                log.info("Kuscia job not found, skip deletion: jobId={}", jobId);
                return;
            }
            
            Job.DeleteJobRequest request = Job.DeleteJobRequest.newBuilder()
                .setJobId(jobId)
                .build();
            Job.DeleteJobResponse response = kusciaGrpcClientAdapter.deleteJob(request);
            
            if (response.getStatus().getCode() == 0) {
                log.info("Kuscia job deleted successfully: jobId={}", jobId);
            } else {
                log.warn("Kuscia job deletion returned non-zero code: jobId={}, code={}, message={}",
                    jobId, response.getStatus().getCode(), response.getStatus().getMessage());
            }
        } catch (Exception e) {
            log.warn("Failed to delete Kuscia job: jobId={}, error={}", jobId, e.getMessage());
            // Don't throw exception, deletion is best effort
        }
    }
}



