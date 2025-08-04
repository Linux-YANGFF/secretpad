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

package org.secretflow.secretpad.service.auth;

import org.secretflow.secretpad.common.enums.ApiOperationTypeEnum;

/**
 * Interface of api resource auth check
 *
 * @author beiwei
 * @date 2023/9/11
 */
public interface ApiResourceAuth {

    /**
     * check api resource auth
     *
     * @param resourceCode resource code
     * @return boolean
     */
    boolean check(String resourceCode);
    
    /**
     * 检查API资源的操作类型权限
     *
     * @param resourceCode 资源代码
     * @param operationType 操作类型
     * @return 是否有权限
     */
    boolean checkOperationType(String resourceCode, ApiOperationTypeEnum operationType);
}
