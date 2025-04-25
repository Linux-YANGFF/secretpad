/*
 * Copyright 2024 Ant Group Co., Ltd.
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
 * 联合预测服务错误码
 *
 * @author yangfangfan
 * @date 2025/04/1
 */
public enum ServingErrorCode implements ErrorCode {
    /**
     * 参数错误
     */
    PARAM_ERROR(202021901),
    
    /**
     * 创建服务错误
     */
    CREATE_SERVING_ERROR(202021902),
    
    /**
     * 服务不存在
     */
    SERVING_NOT_FOUND(202021903),
    
    /**
     * 查询服务状态错误
     */
    QUERY_SERVING_ERROR(202021904),
    
    /**
     * 服务未就绪
     */
    SERVING_NOT_AVAILABLE(202021905),
    
    /**
     * 服务端点未找到
     */
    SERVING_ENDPOINT_NOT_FOUND(202021906),
    
    /**
     * 预测执行错误
     */
    PREDICTION_ERROR(202021907),
    
    /**
     * 删除服务错误
     */
    DELETE_SERVING_ERROR(202021908),
    
    /**
     * 模型不存在
     */
    MODEL_NOT_FOUND(202021909),
    
    /**
     * 不支持的操作
     */
    UNSUPPORTED_OPERATION(202021910),
    
    /**
     * 服务启动超时
     */
    SERVING_TIMEOUT(202021911),
    
    /**
     * 解析错误
     */
    PARSE_ERROR(202021912),
    
    /**
     * 服务通用错误
     */
    SERVING_ERROR(202021913),

    /**
     * 联合预测需要两个参与方
     */
    SERVING_NEED_TWO_PARTY(202021914),

    /**
     * 模型不存在
     */
    PROJECT_MODEL_NOT_FOUND(202021915),

    /**
     * 废弃模型，无法使用
     */
    PROJECT_MODEL_DISCARDED(202021916),

    ;
    
    private final int code;

    ServingErrorCode(final int code) {
        this.code = code;
    }

    @Override
    public String getMessageKey() {
        return "serving." + this.name();
    }

    @Override
    public Integer getCode() {
        return code;
    }
}

