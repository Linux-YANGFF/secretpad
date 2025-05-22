/*
 * Copyright 2023 Ant Group Co., Ltd.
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

package org.secretflow.secretpad.common.errorcode;

/**
 * Job errorCode
 *
 * @author yansi
 * @date 2023/5/30
 */
public enum JobErrorCode implements ErrorCode {
    /**
     * The project job does not exist
     */
    PROJECT_JOB_NOT_EXISTS(202011901),
    /**
     * Failed to create the project job
     */
    PROJECT_JOB_CREATE_ERROR(202011902),
    /**
     * The project job task does not exist
     */
    PROJECT_JOB_TASK_NOT_EXISTS(202011903),
    /**
     * Failed to delete the project job
     */
    PROJECT_JOB_DELETE_ERROR(202011904),
    /**
     * Failed to get the project job cloud log
     */
    PROJECT_JOB_CLOUD_LOG_ERROR(202011905),

    /**
     * permission denied to get the project job cloud log
     */
    PROJECT_JOB_NODE_PERMISSION_ERROR(202011906),

    /**
     * The project job name does not exist
     */
    PROJECT_JOB_NAME_NOT_EXISTS(202011907),

    /**
     * The job type is not supported
     */
    JOB_TYPE_NOT_SUPPORTED(202011908),

    /**
     * The job service is not found
     */
    JOB_SERVICE_NOT_FOUND(202011909),

    /**
     * The job id is empty
     */
    JOB_ID_IS_EMPTY(202011910),

    /**
     * The project id is empty
     */
    PROJECT_ID_IS_EMPTY(202011911),

    /**
     * The job status is not correct
     */ 
    JOB_STATUS_ERROR(202011912),

    /**
     * The job config is not found
     */
    JOB_CONFIG_NOT_FOUND(202011913),

    /**
     * The job task is not found
     */
    JOB_TASK_NOT_FOUND(202011914),

    /**
     * The job start error
     */
    JOB_START_ERROR(202011915),

    /**
     * The job converter error
     */
    JOB_CONVERTER_ERROR(202011916),

    /**
     * The job node is not authorized
     */
    JOB_NODE_NOT_AUTHORIZED(202011917),

    /**
     * The job is already completed
     */
    JOB_ALREADY_COMPLETED(202011918),

    /**
     * The job error code prefix
     */
    JOB_ERROR_CODE_PREFIX(202011919),

    /**
     * The job is already canceled
     */
    JOB_CANCEL_ERROR(202011920),

    /**
     * The job status is invalid
     */
    INVALID_JOB_STATUS(202011921),

    /**
     * The job stop error
     */
    JOB_STOP_ERROR(202011922),

    /**
     * The job resume error
     */
    JOB_RESUME_ERROR(202011923),

    /**
     * The job operation error
     */
    JOB_OPERATION_ERROR(202011924),

    /**
     * The job delete error
     */
    JOB_DELETE_ERROR(202011925),

    /**
     * The job restart error
     */
    JOB_RESTART_ERROR(202011926),

    /**
     * The project model not exists
     */
    PROJECT_MODEL_NOT_EXISTS(202011927),
    
    /**
     * The job parameter is invalid
     */
    INVALID_PARAM(202011928),

    /**
     * The project job name is duplicate
     */
    PROJECT_JOB_NAME_DUPLICATE(202011929),

    /**
     * The job service error
     */
    JOB_SERVICE_ERROR(202011930),

    /**
     * The job query error
     */
    JOB_QUERY_ERROR(202011931),
    
    ;
    private final int code;

    JobErrorCode(final int code) {
        this.code = code;
    }

    @Override
    public String getMessageKey() {
        return "project_job." + this.name();
    }

    @Override
    public Integer getCode() {
        return code;
    }
}
