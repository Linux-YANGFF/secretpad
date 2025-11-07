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

package org.secretflow.secretpad.service.fi.state;

import org.secretflow.secretpad.common.errorcode.FiErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.persistence.model.FiJobStatusEnum;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/**
 * FI job state machine
 * Manages state transitions and validates state changes for FI jobs
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
public class FiJobStateMachine {
    
    /**
     * Defines all allowed state transitions
     * Key: from state, Value: set of allowed target states
     */
    private static final Map<FiJobStatusEnum, Set<FiJobStatusEnum>> ALLOWED_TRANSITIONS = 
        ImmutableMap.<FiJobStatusEnum, Set<FiJobStatusEnum>>builder()
            // Initial states
            .put(FiJobStatusEnum.PENDING_APPROVAL, ImmutableSet.of(
                FiJobStatusEnum.APPROVED,
                FiJobStatusEnum.REJECTED,
                FiJobStatusEnum.CANCELED
            ))
            .put(FiJobStatusEnum.APPROVED, ImmutableSet.of(
                FiJobStatusEnum.RUNNING,
                FiJobStatusEnum.CANCELED
            ))
            
            // Running states
            .put(FiJobStatusEnum.RUNNING, ImmutableSet.of(
                FiJobStatusEnum.PSI_COMPLETED,
                FiJobStatusEnum.FAILED,
                FiJobStatusEnum.STOPPED
            ))
            .put(FiJobStatusEnum.PSI_COMPLETED, ImmutableSet.of(
                FiJobStatusEnum.SERVING_CREATING,
                FiJobStatusEnum.FAILED,
                FiJobStatusEnum.STOPPED
            ))
            .put(FiJobStatusEnum.SERVING_CREATING, ImmutableSet.of(
                FiJobStatusEnum.SERVING_READY,
                FiJobStatusEnum.FAILED,
                FiJobStatusEnum.STOPPED
            ))
            .put(FiJobStatusEnum.SERVING_READY, ImmutableSet.of(
                FiJobStatusEnum.PREDICTING,
                FiJobStatusEnum.FAILED,
                FiJobStatusEnum.STOPPED
            ))
            .put(FiJobStatusEnum.PREDICTING, ImmutableSet.of(
                FiJobStatusEnum.SUCCEED,
                FiJobStatusEnum.FAILED,
                FiJobStatusEnum.STOPPED
            ))
            
            // Terminal states have no transitions
            .put(FiJobStatusEnum.SUCCEED, ImmutableSet.of())
            .put(FiJobStatusEnum.FAILED, ImmutableSet.of())
            .put(FiJobStatusEnum.STOPPED, ImmutableSet.of())
            .put(FiJobStatusEnum.CANCELED, ImmutableSet.of())
            .put(FiJobStatusEnum.REJECTED, ImmutableSet.of())
            .build();
    
    /**
     * Check if a state transition is allowed
     *
     * @param from source state
     * @param to   target state
     * @return true if transition is allowed, false otherwise
     */
    public boolean canTransition(String from, String to) {
        if (from == null || to == null) {
            return false;
        }
        
        // Same state is always allowed (idempotency)
        if (from.equals(to)) {
            return true;
        }
        
        FiJobStatusEnum fromStatus = FiJobStatusEnum.fromCode(from);
        FiJobStatusEnum toStatus = FiJobStatusEnum.fromCode(to);
        
        if (fromStatus == null || toStatus == null) {
            log.warn("Invalid status for transition check: from={}, to={}", from, to);
            return false;
        }
        
        return canTransition(fromStatus, toStatus);
    }
    
    /**
     * Check if a state transition is allowed
     *
     * @param from source state
     * @param to   target state
     * @return true if transition is allowed, false otherwise
     */
    public boolean canTransition(FiJobStatusEnum from, FiJobStatusEnum to) {
        if (from == null || to == null) {
            return false;
        }
        
        // Same state is always allowed (idempotency)
        if (from == to) {
            return true;
        }
        
        Set<FiJobStatusEnum> allowedTargets = ALLOWED_TRANSITIONS.get(from);
        if (allowedTargets == null) {
            log.warn("No transition rules defined for state: {}", from);
            return false;
        }
        
        return allowedTargets.contains(to);
    }
    
    /**
     * Validate a state transition and throw exception if invalid
     *
     * @param from source state
     * @param to   target state
     * @throws SecretpadException if transition is not allowed
     */
    public void validateTransition(String from, String to) {
        if (!canTransition(from, to)) {
            String message = String.format("Invalid state transition: %s -> %s", from, to);
            log.error(message);
            throw SecretpadException.of(FiErrorCode.FI_JOB_STATUS_NOT_SUPPORT, message);
        }
    }
    
    /**
     * Validate a state transition and throw exception if invalid
     *
     * @param from source state
     * @param to   target state
     * @throws SecretpadException if transition is not allowed
     */
    public void validateTransition(FiJobStatusEnum from, FiJobStatusEnum to) {
        if (!canTransition(from, to)) {
            String message = String.format("Invalid state transition: %s -> %s", 
                from.getCode(), to.getCode());
            log.error(message);
            throw SecretpadException.of(FiErrorCode.FI_JOB_STATUS_NOT_SUPPORT, message);
        }
    }
    
    /**
     * Get all possible next states from current state
     *
     * @param currentState current state
     * @return set of allowed next states
     */
    public Set<FiJobStatusEnum> getNextStates(String currentState) {
        if (currentState == null) {
            return ImmutableSet.of();
        }
        
        FiJobStatusEnum status = FiJobStatusEnum.fromCode(currentState);
        if (status == null) {
            log.warn("Invalid state: {}", currentState);
            return ImmutableSet.of();
        }
        
        return getNextStates(status);
    }
    
    /**
     * Get all possible next states from current state
     *
     * @param currentState current state
     * @return set of allowed next states
     */
    public Set<FiJobStatusEnum> getNextStates(FiJobStatusEnum currentState) {
        if (currentState == null) {
            return ImmutableSet.of();
        }
        
        Set<FiJobStatusEnum> nextStates = ALLOWED_TRANSITIONS.get(currentState);
        return nextStates != null ? nextStates : ImmutableSet.of();
    }
    
    /**
     * Check if a state is terminal (cannot transition further)
     *
     * @param state state to check
     * @return true if state is terminal
     */
    public boolean isTerminalState(String state) {
        if (state == null) {
            return false;
        }
        
        FiJobStatusEnum status = FiJobStatusEnum.fromCode(state);
        return status != null && status.isTerminal();
    }
    
    /**
     * Check if a state is terminal (cannot transition further)
     *
     * @param state state to check
     * @return true if state is terminal
     */
    public boolean isTerminalState(FiJobStatusEnum state) {
        return state != null && state.isTerminal();
    }
    
    /**
     * Get the execution stage corresponding to a job status
     *
     * @param status job status
     * @return corresponding execution stage, or null if no stage mapping exists
     */
    public ExecutionStage getExecutionStage(String status) {
        if (status == null) {
            return null;
        }
        
        FiJobStatusEnum statusEnum = FiJobStatusEnum.fromCode(status);
        return getExecutionStage(statusEnum);
    }
    
    /**
     * Get the execution stage corresponding to a job status
     *
     * @param status job status
     * @return corresponding execution stage, or null if no stage mapping exists
     */
    public ExecutionStage getExecutionStage(FiJobStatusEnum status) {
        if (status == null) {
            return null;
        }
        
        return switch (status) {
            case RUNNING -> ExecutionStage.PSI;
            case PSI_COMPLETED, SERVING_CREATING -> ExecutionStage.SERVING_CREATION;
            case SERVING_READY, PREDICTING -> ExecutionStage.PREDICTION;
            default -> null;
        };
    }
    
    /**
     * Execution stages for FI jobs
     */
    public enum ExecutionStage {
        PSI("PSI", "PSI stage"),
        SERVING_CREATION("SERVING_CREATION", "Serving creation stage"),
        PREDICTION("PREDICTION", "Prediction execution stage");
        
        private final String code;
        private final String description;
        
        ExecutionStage(String code, String description) {
            this.code = code;
            this.description = description;
        }
        
        public String getCode() {
            return code;
        }
        
        public String getDescription() {
            return description;
        }
    }
}



