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

package org.secretflow.secretpad.service.fi.executor;

import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.fi.context.FiJobContext;
import org.secretflow.secretpad.service.fi.converter.PsiJobConfigBuilder;
import org.secretflow.secretpad.service.fi.kuscia.KusciaJobManager;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;

import org.secretflow.v1alpha1.kusciaapi.Job;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * PSI stage executor
 * Handles PSI (Private Set Intersection) execution
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
public class PsiStageExecutor extends AbstractStageExecutor {
    
    private final PsiJobConfigBuilder psiJobConfigBuilder;
    private final KusciaJobManager kusciaJobManager;
    
    public PsiStageExecutor(
            FiProjectJobRepository fiProjectJobRepository,
            FiJobStateMachine stateMachine,
            PsiJobConfigBuilder psiJobConfigBuilder,
            KusciaJobManager kusciaJobManager) {
        super(fiProjectJobRepository, stateMachine);
        this.psiJobConfigBuilder = psiJobConfigBuilder;
        this.kusciaJobManager = kusciaJobManager;
    }
    
    @Override
    protected StageResult doExecute(FiJobContext context) throws Exception {
        String jobId = context.getJobId();
        FiProjectJobDO job = context.getJob();
        
        log.info("Executing PSI stage for job: {}", jobId);
        
        // Check if job already exists in Kuscia
        if (kusciaJobManager.exists(jobId)) {
            log.info("PSI job already exists in Kuscia, attempting to restart: jobId={}", jobId);
            
            boolean restartSuccessful = kusciaJobManager.restart(jobId);
            
            if (!restartSuccessful) {
                // Job already succeeded, skip PSI stage
                log.info("PSI job already succeeded, skipping PSI stage: jobId={}", jobId);
                return StageResult.alreadyCompleted();
            }
        } else {
            // Create new PSI job
            log.info("Creating new PSI job in Kuscia: jobId={}", jobId);
            
            Job.CreateJobRequest createRequest = psiJobConfigBuilder.build(job);
            kusciaJobManager.create(createRequest);
            
            log.info("PSI job created successfully in Kuscia: jobId={}", jobId);
        }
        
        // PSI execution is asynchronous, status will be updated by Kuscia job sync processor
        return StageResult.success();
    }
    
    @Override
    protected String getStageName() {
        return "PSI";
    }
    
    @Override
    protected FiJobStateMachine.ExecutionStage getExecutionStage() {
        return FiJobStateMachine.ExecutionStage.PSI;
    }
    
    @Override
    protected String getNextStatus(FiJobContext context, StageResult result) {
        if (result.isAlreadyCompleted()) {
            return "PSI_COMPLETED";
        }
        // Status will be updated by Kuscia job sync processor when PSI completes
        return null;
    }
}

