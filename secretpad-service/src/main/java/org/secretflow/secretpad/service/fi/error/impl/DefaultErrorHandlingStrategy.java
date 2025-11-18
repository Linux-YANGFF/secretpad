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

package org.secretflow.secretpad.service.fi.error.impl;

import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.service.fi.context.FiJobContext;
import org.secretflow.secretpad.service.fi.error.ErrorHandlingStrategy;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeoutException;

/**
 * Default error handling strategy implementation
 * Provides standard error handling and retry logic
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
public class DefaultErrorHandlingStrategy implements ErrorHandlingStrategy {
    
    private static final int DEFAULT_MAX_RETRIES = 3;
    private static final long BASE_RETRY_DELAY_MS = 1000L;
    
    @Override
    public void handleError(FiJobContext context, Exception error) {
        String jobId = context.getJobId();
        
        log.error("Handling error for job: {}, error: {}", jobId, error.getMessage(), error);
        
        // Determine error category
        ErrorCategory category = classifyError(error);
        
        // Log error details based on category
        switch (category) {
            case RETRIABLE -> 
                log.warn("Retriable error occurred for job: {}, will retry if attempts remain", jobId);
            case FATAL -> 
                log.error("Fatal error occurred for job: {}, job will be marked as failed", jobId);
            case BUSINESS -> 
                log.error("Business logic error for job: {}, error: {}", jobId, error.getMessage());
            case UNKNOWN -> 
                log.error("Unknown error occurred for job: {}", jobId, error);
        }
    }
    
    @Override
    public boolean isRetriable(Exception error) {
        ErrorCategory category = classifyError(error);
        return category == ErrorCategory.RETRIABLE;
    }
    
    @Override
    public int getMaxRetries() {
        return DEFAULT_MAX_RETRIES;
    }
    
    @Override
    public long getRetryDelayMs(int attemptNumber) {
        // Exponential backoff with jitter
        long baseDelay = BASE_RETRY_DELAY_MS * (long) Math.pow(2, attemptNumber - 1);
        long jitter = (long) (Math.random() * 500); // Add 0-500ms jitter
        return Math.min(baseDelay + jitter, 30000); // Cap at 30 seconds
    }
    
    /**
     * Classify error into categories
     *
     * @param error the error to classify
     * @return error category
     */
    private ErrorCategory classifyError(Exception error) {
        if (error == null) {
            return ErrorCategory.UNKNOWN;
        }
        
        // Network/IO errors are retriable
        if (error instanceof IOException || 
            error instanceof SocketTimeoutException ||
            error instanceof TimeoutException) {
            return ErrorCategory.RETRIABLE;
        }
        
        // Business logic errors are not retriable
        if (error instanceof SecretpadException) {
            // Most SecretpadExceptions are business logic errors
            // Could be refined based on error code
            return ErrorCategory.BUSINESS;
        }
        
        // Thread interruption is fatal
        if (error instanceof InterruptedException || Thread.currentThread().isInterrupted()) {
            return ErrorCategory.FATAL;
        }
        
        // Default to unknown
        return ErrorCategory.UNKNOWN;
    }
    
    /**
     * Error categories
     */
    private enum ErrorCategory {
        RETRIABLE,  // Temporary errors that can be retried
        FATAL,      // Fatal errors that cannot be recovered
        BUSINESS,   // Business logic errors
        UNKNOWN     // Unknown errors
    }
}



