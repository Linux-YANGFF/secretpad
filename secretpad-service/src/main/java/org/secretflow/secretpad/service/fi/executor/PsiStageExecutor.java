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
import org.secretflow.secretpad.service.fi.kuscia.KusciaJobManager;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.job.convert.FiKusciaJobConverter;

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
    
    private final org.secretflow.secretpad.service.job.convert.FiKusciaJobConverter fiKusciaJobConverter;
    private final KusciaJobManager kusciaJobManager;
    
    public PsiStageExecutor(
            FiProjectJobRepository fiProjectJobRepository,
            FiJobStateMachine stateMachine,
            FiKusciaJobConverter fiKusciaJobConverter,
            KusciaJobManager kusciaJobManager) {
        super(fiProjectJobRepository, stateMachine);
        this.fiKusciaJobConverter = fiKusciaJobConverter;
        this.kusciaJobManager = kusciaJobManager;
    }
    
    @Override
    protected StageResult doExecute(FiJobContext context) throws Exception {
        String jobId = context.getJobId();
        FiProjectJobDO job = context.getJob();
        
        log.info("Executing PSI stage for job: {}", jobId);
        
        // 检查点1: 在开始执行前检查停止信号
        context.checkStopSignal();
        
        if (kusciaJobManager.exists(jobId)) {
            log.info("PSI job already exists in Kuscia, attempting to restart: jobId={}", jobId);
            
            // 检查点2: 在重启前检查停止信号
            context.checkStopSignal();
            
            boolean restartSuccessful = kusciaJobManager.restart(jobId);
            
            if (!restartSuccessful) {
                log.info("PSI job already succeeded, skipping PSI stage: jobId={}", jobId);
                return StageResult.alreadyCompleted();
            }
        } else {
            log.info("Creating new PSI job in Kuscia: jobId={}", jobId);
            
            // 检查点3: 在创建Kuscia作业前检查停止信号
            context.checkStopSignal();
            
            Job.CreateJobRequest createRequest = fiKusciaJobConverter.convert(job);
            kusciaJobManager.create(createRequest);
            
            log.info("PSI job created successfully in Kuscia: jobId={}", jobId);
        }
        
        log.info("PSI job initiated, waiting for Kuscia async completion: jobId={}", jobId);
        return StageResult.asyncExecutionStarted();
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
            return "FI_PSI_COMPLETED";
        }
        return null;
    }
}

