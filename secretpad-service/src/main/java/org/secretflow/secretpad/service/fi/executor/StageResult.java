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

import lombok.Builder;
import lombok.Data;

/**
 * Stage execution result
 * Encapsulates the outcome of executing a stage
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Data
@Builder
public class StageResult {
    
    /**
     * Whether the stage executed successfully
     */
    private boolean success;
    
    /**
     * Whether the stage was skipped
     */
    @Builder.Default
    private boolean skipped = false;
    
    /**
     * Whether the stage was already completed (idempotent)
     */
    @Builder.Default
    private boolean alreadyCompleted = false;
    
    /**
     * Whether execution should continue to next stage
     */
    @Builder.Default
    private boolean shouldContinue = true;
    
    /**
     * Error message if failed
     */
    private String errorMessage;
    
    /**
     * Exception if failed
     */
    private Exception exception;
    
    /**
     * Next stage to execute (if different from default sequence)
     */
    private String nextStage;
    
    /**
     * Create a successful result
     */
    public static StageResult success() {
        return StageResult.builder()
            .success(true)
            .shouldContinue(true)
            .build();
    }
    
    /**
     * Create a skipped result
     */
    public static StageResult skipped(String reason) {
        return StageResult.builder()
            .success(true)
            .skipped(true)
            .shouldContinue(false)
            .errorMessage(reason)
            .build();
    }
    
    /**
     * Create an already completed result
     */
    public static StageResult alreadyCompleted() {
        return StageResult.builder()
            .success(true)
            .alreadyCompleted(true)
            .shouldContinue(true)
            .build();
    }
    
    /**
     * Create a failed result
     */
    public static StageResult failed(String message) {
        return StageResult.builder()
            .success(false)
            .shouldContinue(false)
            .errorMessage(message)
            .build();
    }
    
    /**
     * Create a failed result with exception
     */
    public static StageResult failed(String message, Exception exception) {
        return StageResult.builder()
            .success(false)
            .shouldContinue(false)
            .errorMessage(message)
            .exception(exception)
            .build();
    }
    
    /**
     * Create a result for asynchronous stage execution
     * The stage has been initiated successfully but requires external completion (e.g. Kuscia job)
     * Execution chain should NOT continue to next stage
     * 
     * @return stage result with shouldContinue=false
     */
    public static StageResult asyncExecutionStarted() {
        return StageResult.builder()
            .success(true)
            .shouldContinue(false)  // CRITICAL: Wait for async completion
            .build();
    }
}



