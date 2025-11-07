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

package org.secretflow.secretpad.service.fi.error;

import org.secretflow.secretpad.service.fi.context.FiJobContext;

/**
 * Error handling strategy interface
 * Defines how to handle errors in different deployment modes
 *
 * @author refactoring team
 * @date 2025/01/08
 */
public interface ErrorHandlingStrategy {
    
    /**
     * Handle job execution error
     *
     * @param context job execution context
     * @param error   the error that occurred
     */
    void handleError(FiJobContext context, Exception error);
    
    /**
     * Check if an error is retriable
     *
     * @param error the error to check
     * @return true if the error can be retried, false otherwise
     */
    boolean isRetriable(Exception error);
    
    /**
     * Get the maximum number of retries for retriable errors
     *
     * @return maximum retry count
     */
    int getMaxRetries();
    
    /**
     * Get the retry delay for retriable errors
     *
     * @param attemptNumber the current attempt number (1-based)
     * @return delay in milliseconds before next retry
     */
    long getRetryDelayMs(int attemptNumber);
}



