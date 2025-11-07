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

package org.secretflow.secretpad.persistence.model;

import lombok.Getter;

/**
 * FI job status enumeration
 * Defines all possible states for FI (Federated Inference) jobs
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Getter
public enum FiJobStatusEnum {
    
    // Initial states
    PENDING_APPROVAL("PENDING_APPROVAL", "Pending approval", StateCategory.INTERMEDIATE, false),
    APPROVED("APPROVED", "Approved, ready to run", StateCategory.INTERMEDIATE, false),
    REJECTED("REJECTED", "Rejected by reviewer", StateCategory.TERMINAL, true),
    
    // Running states
    RUNNING("RUNNING", "Job is running", StateCategory.INTERMEDIATE, false),
    PSI_COMPLETED("PSI_COMPLETED", "PSI stage completed", StateCategory.INTERMEDIATE, false),
    SERVING_CREATING("SERVING_CREATING", "Creating serving", StateCategory.INTERMEDIATE, false),
    SERVING_READY("SERVING_READY", "Serving is ready", StateCategory.INTERMEDIATE, false),
    PREDICTING("PREDICTING", "Executing prediction", StateCategory.INTERMEDIATE, false),
    
    // Terminal states
    SUCCEED("SUCCEED", "Job succeeded", StateCategory.TERMINAL, true),
    FAILED("FAILED", "Job failed", StateCategory.TERMINAL, true),
    STOPPED("STOPPED", "Job stopped by user", StateCategory.TERMINAL, true),
    CANCELED("CANCELED", "Job canceled", StateCategory.TERMINAL, true);
    
    private final String code;
    private final String description;
    private final StateCategory category;
    private final boolean terminal;
    
    FiJobStatusEnum(String code, String description, StateCategory category, boolean terminal) {
        this.code = code;
        this.description = description;
        this.category = category;
        this.terminal = terminal;
    }
    
    /**
     * Check if current status is terminal state
     */
    public boolean isTerminal() {
        return terminal;
    }
    
    /**
     * Check if current status is intermediate state
     */
    public boolean isIntermediate() {
        return !terminal;
    }
    
    /**
     * Get status by code
     */
    public static FiJobStatusEnum fromCode(String code) {
        if (code == null) {
            return null;
        }
        
        for (FiJobStatusEnum status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        
        // Fallback for legacy status names
        try {
            return valueOf(code);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
    
    /**
     * State category enumeration
     */
    public enum StateCategory {
        INTERMEDIATE,  // Non-terminal states
        TERMINAL       // Terminal states that cannot transition further
    }
}



