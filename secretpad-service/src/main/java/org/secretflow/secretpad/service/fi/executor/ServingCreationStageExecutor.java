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

import org.secretflow.secretpad.common.errorcode.FiErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.entity.FiProjectJobDO;
import org.secretflow.secretpad.persistence.repository.FiProjectJobRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.fi.context.FiJobContext;
import org.secretflow.secretpad.service.fi.serving.ServingLifecycleService;
import org.secretflow.secretpad.service.fi.serving.ServingStatusService;
import org.secretflow.secretpad.service.fi.state.FiJobStateMachine;
import org.secretflow.secretpad.service.fi.strategy.DeploymentStrategy;
import org.secretflow.secretpad.service.fi.sync.SyncMechanism;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Serving creation stage executor
 * Handles creating and waiting for serving to be ready
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
public class ServingCreationStageExecutor extends AbstractStageExecutor {

    private final ServingLifecycleService servingLifecycleService;
    private final ServingStatusService servingStatusService;
    private final EnvService envService;
    private final ObjectMapper objectMapper;

    public ServingCreationStageExecutor(
            FiProjectJobRepository fiProjectJobRepository,
            FiJobStateMachine stateMachine,
            ServingLifecycleService servingLifecycleService,
            ServingStatusService servingStatusService,
            EnvService envService) {
        super(fiProjectJobRepository, stateMachine);
        this.servingLifecycleService = servingLifecycleService;
        this.servingStatusService = servingStatusService;
        this.envService = envService;
        this.objectMapper = new ObjectMapper();
    }
    
    @Override
    protected StageResult doExecute(FiJobContext context) throws Exception {
        String jobId = context.getJobId();
        FiProjectJobDO job = context.getJob();
        
        log.info("Executing serving creation stage for job: {}", jobId);
        
        String servingId = jobId; // Serving ID is same as job ID
        String initiatorNodeId = job.getInitiatorNodeIdFromParties();
        
        // 检查点1: 在开始创建前检查停止信号
        context.checkStopSignal();
        
        // Step 1: Check if serving already exists and is ready
        if (isServingExistsAndReady(servingId)) {
            log.info("Serving already exists and ready, skipping creation: servingId={}", servingId);
            
            // In P2P mode, if we're the initiator, continue to prediction stage
            if (envService.isAutonomy() && initiatorNodeId.equals(envService.getPlatformNodeId())) {
                return StageResult.alreadyCompleted();
            }
            
            return StageResult.alreadyCompleted();
        }
        
        // 检查点2: 在解析配置前检查停止信号
        context.checkStopSignal();
        
        // Step 2: Parse party configurations
        List<?> partyConfigs = parsePartyConfigs(job.getPartyConfigs());
        
        // 检查点3: 在创建serving前检查停止信号
        context.checkStopSignal();
        
        // Step 3: Create serving
        log.info("Creating serving: servingId={}, projectId={}, modelId={}", 
                servingId, job.getSourceProjectId(), job.getModelId());
        
        servingLifecycleService.createServing(
                servingId,
                job.getSourceProjectId(),
                job.getModelId(),
                partyConfigs);
        
        // Step 4: Wait for serving to be ready using appropriate sync mechanism with stop signal support
        log.info("Waiting for serving to be ready: servingId={}", servingId);
        
        SyncMechanism syncMechanism = context.getDeploymentStrategy()
                .getSyncMechanism(FiJobStateMachine.ExecutionStage.SERVING_CREATION);
        
        // 使用协作式停止支持的等待方法
        boolean ready = syncMechanism.waitForReady(
                servingId, 
                Duration.ofMinutes(30),
                context::isStopRequested  // 传递停止信号检查函数
        );
        
        if (!ready) {
            // 区分是停止导致的还是超时/失败
            // 检查 context 标志或数据库状态（防止旧 context 问题）
            if (context.isStopRequested() || isJobStopped(jobId)) {
                log.info("Serving creation stopped by user request: servingId={}", servingId);
                return StageResult.skipped("Job stopped by user request");
            }
            
            throw SecretpadException.of(FiErrorCode.FI_SERVING_STARTUP_FAILED,
                    "Serving startup failed or timeout: " + servingId);
        }
        
        // 检查点4: 在完成阶段前最后检查一次停止信号
        context.checkStopSignal();
        
        log.info("Serving creation stage completed successfully: servingId={}", servingId);
        
        return StageResult.success();
    }
    
    @Override
    protected String getStageName() {
        return "SERVING_CREATION";
    }
    
    @Override
    protected FiJobStateMachine.ExecutionStage getExecutionStage() {
        return FiJobStateMachine.ExecutionStage.SERVING_CREATION;
    }
    
    @Override
    protected String getNextStatus(FiJobContext context, StageResult result) {
        // Simplified: Direct transition from FI_PSI_COMPLETED to FI_SERVING_READY
        if (result.isSuccess() || result.isAlreadyCompleted()) {
            return "FI_SERVING_READY";
        }
        return null; // Keep current status on failure
    }
    
    @Override
    protected void postProcess(FiJobContext context, StageResult result) {
        // 1. 调用父类方法，更新状态为 FI_SERVING_READY
        super.postProcess(context, result);
        
        // 2. 如果执行失败或被跳过，不需要后续处理
        if (!result.isSuccess() || result.isSkipped()) {
            log.debug("Serving creation not successful or skipped, no post-processing: jobId={}, success={}, skipped={}", 
                    context.getJobId(), result.isSuccess(), result.isSkipped());
            return;
        }
        
    }
    
    /**
     * Check if serving exists and is ready
     *
     * @param servingId serving ID
     * @return true if exists and ready, false otherwise
     */
    private boolean isServingExistsAndReady(String servingId) {
        try {
            ServingStatusVO status = servingLifecycleService.queryServingStatus(servingId);
            return status != null && status.isAvailable();
        } catch (Exception e) {
            log.debug("Failed to query serving status: servingId={}, error={}", 
                    servingId, e.getMessage());
            return false;
        }
    }
    
    /**
     * Parse party configurations from JSON string
     *
     * @param partyConfigsJson party configurations JSON
     * @return parsed party configurations list
     */
    private List<?> parsePartyConfigs(String partyConfigsJson) {
        try {
            if (partyConfigsJson == null || partyConfigsJson.trim().isEmpty()) {
                throw new IllegalArgumentException("Party config JSON cannot be null or empty");
            }
            
            return objectMapper.readValue(partyConfigsJson, new TypeReference<List<?>>() {});
        } catch (Exception e) {
            log.error("Failed to parse party configs: {}", e.getMessage(), e);
            throw SecretpadException.of(FiErrorCode.FI_PARTY_CONFIG_ERROR,
                    "Failed to parse party config: " + e.getMessage());
        }
    }
}

