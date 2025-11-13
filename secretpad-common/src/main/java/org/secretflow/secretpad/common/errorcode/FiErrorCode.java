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

package org.secretflow.secretpad.common.errorcode;

/**
 * 联合预测（FI）错误码枚举
 * 涵盖完整的PSI->Serving流程中的所有可能错误场景
 *
 * @author yangfangfan
 * @date 2025/01/03
 */
public enum FiErrorCode implements ErrorCode {
    
    // ========== 任务创建和配置相关错误 ==========
    /**
     * 任务创建失败
     */
    FI_JOB_CREATE_FAILED(202030001),
    
    /**
     * 任务配置不存在
     */
    FI_JOB_CONFIG_NOT_FOUND(202030002),
    
    /**
     * 任务不存在
     */
    FI_JOB_NOT_FOUND(202030003),
    
    /**
     * 任务状态错误
     */
    FI_JOB_STATUS_ERROR(202030004),
    
    /**
     * 任务参数错误
     */
    FI_JOB_PARAM_ERROR(202030005),
    
    /**
     * 参数错误（通用）
     */
    FI_PARAM_ERROR(202030007),
    
    /**
     * 任务名称重复
     */
    FI_JOB_NAME_DUPLICATE(202030006),
    
    // ========== PSI阶段相关错误 ==========
    /**
     * PSI任务转换失败
     */
    FI_PSI_CONVERT_FAILED(202030101),
    
    /**
     * PSI任务提交失败
     */
    FI_PSI_SUBMIT_FAILED(202030102),
    
    /**
     * PSI任务执行失败
     */
    FI_PSI_EXECUTION_FAILED(202030103),
    
    /**
     * PSI任务超时
     */
    FI_PSI_TIMEOUT(202030104),
    
    /**
     * PSI输出数据不存在
     */
    FI_PSI_OUTPUT_NOT_FOUND(202030105),
    
    /**
     * PSI输出数据格式错误
     */
    FI_PSI_OUTPUT_FORMAT_ERROR(202030106),
    
    // ========== 数据表相关错误 ==========
    /**
     * 数据表不存在
     */
    FI_DATATABLE_NOT_FOUND(202030201),
    
    /**
     * 数据表未授权
     */
    FI_DATATABLE_NOT_AUTHORIZED(202030202),
    
    /**
     * 数据表配置错误
     */
    FI_DATATABLE_CONFIG_ERROR(202030203),
    
    /**
     * 数据表列配置错误
     */
    FI_DATATABLE_COLUMN_ERROR(202030204),
    
    /**
     * 数据表特征文件不存在
     */
    FI_DATATABLE_FEATURE_FILE_NOT_FOUND(202030205),
    
    // ========== 模型相关错误 ==========
    /**
     * 模型不存在
     */
    FI_MODEL_NOT_FOUND(202030301),
    
    /**
     * 模型状态错误
     */
    FI_MODEL_STATUS_ERROR(202030302),
    
    /**
     * 模型已废弃
     */
    FI_MODEL_DISCARDED(202030303),
    
    /**
     * 模型格式错误
     */
    FI_MODEL_FORMAT_ERROR(202030304),
    
    // ========== 服务创建相关错误 ==========
    /**
     * 服务创建失败
     */
    FI_SERVING_CREATE_FAILED(202030401),
    
    /**
     * 服务配置错误
     */
    FI_SERVING_CONFIG_ERROR(202030402),
    
    /**
     * 服务不存在
     */
    FI_SERVING_NOT_FOUND(202030403),
    
    /**
     * 服务状态查询失败
     */
    FI_SERVING_STATUS_QUERY_FAILED(202030404),
    
    /**
     * 服务启动超时
     */
    FI_SERVING_STARTUP_TIMEOUT(202030405),
    
    /**
     * 服务启动失败
     */
    FI_SERVING_STARTUP_FAILED(202030406),
    
    /**
     * 服务未就绪
     */
    FI_SERVING_NOT_READY(202030407),
    
    /**
     * 服务端点不可用
     */
    FI_SERVING_ENDPOINT_UNAVAILABLE(202030408),
    
    /**
     * 服务删除失败
     */
    FI_SERVING_DELETE_FAILED(202030409),
    
    /**
     * 服务不可用（serving未准备好或不存在）
     */
    FI_SERVING_NOT_AVAILABLE(202030410),
    
    /**
     * 服务端点未找到
     */
    FI_SERVING_ENDPOINT_NOT_FOUND(202030411),
    
    // ========== 预测执行相关错误 ==========
    /**
     * 预测请求构建失败
     */
    FI_PREDICTION_REQUEST_BUILD_FAILED(202030501),
    
    /**
     * 预测执行失败
     */
    FI_PREDICTION_EXECUTION_FAILED(202030502),
    
    /**
     * 预测响应解析失败
     */
    FI_PREDICTION_RESPONSE_PARSE_FAILED(202030503),
    
    /**
     * 预测结果为空
     */
    FI_PREDICTION_RESULT_EMPTY(202030504),
    
    /**
     * 预测批次处理失败
     */
    FI_PREDICTION_BATCH_FAILED(202030505),
    
    /**
     * 预测并发处理失败
     */
    FI_PREDICTION_CONCURRENT_FAILED(202030506),
    
    /**
     * 预测结果文件写入失败
     */
    FI_PREDICTION_OUTPUT_WRITE_FAILED(202030507),
    
    /**
     * 预测输入文件读取失败
     */
    FI_PREDICTION_INPUT_READ_FAILED(202030508),
    
    // ========== 网络和连接相关错误 ==========
    /**
     * 网络连接失败
     */
    FI_NETWORK_CONNECTION_FAILED(202030601),
    
    /**
     * 网络请求超时
     */
    FI_NETWORK_REQUEST_TIMEOUT(202030602),
    
    /**
     * 服务不可用(503错误)
     */
    FI_SERVICE_UNAVAILABLE(202030603),
    
    /**
     * 网络请求被拒绝
     */
    FI_NETWORK_REQUEST_REJECTED(202030604),
    
    /**
     * 网络请求频率过高
     */
    FI_NETWORK_REQUEST_RATE_LIMITED(202030605),
    
    // ========== 参与方相关错误 ==========
    /**
     * 参与方配置错误
     */
    FI_PARTY_CONFIG_ERROR(202030701),
    
    /**
     * 参与方数量错误
     */
    FI_PARTY_COUNT_ERROR(202030702),
    
    /**
     * 参与方节点不存在
     */
    FI_PARTY_NODE_NOT_FOUND(202030703),
    
    /**
     * 参与方权限不足
     */
    FI_PARTY_PERMISSION_DENIED(202030704),
    
    /**
     * 发起方节点配置错误
     */
    FI_INITIATOR_NODE_CONFIG_ERROR(202030705),
    
    // ========== 数据处理相关错误 ==========
    /**
     * 数据格式错误
     */
    FI_DATA_FORMAT_ERROR(202030801),
    
    /**
     * 数据为空
     */
    FI_DATA_EMPTY(202030802),
    
    /**
     * 数据大小超限
     */
    FI_DATA_SIZE_EXCEEDED(202030803),
    
    /**
     * 数据列不匹配
     */
    FI_DATA_COLUMN_MISMATCH(202030804),
    
    /**
     * 数据编码错误
     */
    FI_DATA_ENCODING_ERROR(202030805),
    
    // ========== 系统和资源相关错误 ==========
    /**
     * 系统资源不足
     */
    FI_SYSTEM_RESOURCE_INSUFFICIENT(202030901),
    
    /**
     * 文件系统错误
     */
    FI_FILE_SYSTEM_ERROR(202030902),
    
    /**
     * 任务队列满
     */
    FI_TASK_QUEUE_FULL(202030903),
    
    /**
     * 任务被取消
     */
    FI_TASK_CANCELLED(202030904),
    
    /**
     * 任务被中断
     */
    FI_TASK_INTERRUPTED(202030905),
    
    // ========== 通用错误 ==========
    /**
     * 未知错误
     */
    FI_UNKNOWN_ERROR(202030999),
    
    /**
     * 内部错误
     */
    FI_INTERNAL_ERROR(202030998),
    
    /**
     * 配置错误
     */
    FI_CONFIG_ERROR(202030997),
    
    /**
     * 不支持的操作
     */
    FI_UNSUPPORTED_OPERATION(202030996),
    
    /**
     * FI任务创建失败
     */
    FI_JOB_CREATE_ERROR(202011910),
    
    /**
     * FI任务状态不支持当前操作
     */
    FI_JOB_STATUS_NOT_SUPPORT(202011911),
    
    /**
     * FI不支持的部署平台类型
     */
    FI_UNSUPPORTED_PLATFORM(202011912);
    
    private final int code;

    FiErrorCode(int code) {
        this.code = code;
    }

    @Override
    public String getMessageKey() {
        return "fi." + this.name();
    }

    @Override
    public Integer getCode() {
        return code;
    }
} 