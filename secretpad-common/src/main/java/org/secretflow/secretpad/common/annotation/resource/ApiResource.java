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

package org.secretflow.secretpad.common.annotation.resource;

import org.secretflow.secretpad.common.enums.ApiOperationTypeEnum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * @author beiwei
 * @date 2023/9/11
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiResource {

    /**
     * api code
     *
     * @return api resource code {@link org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants}
     */
    String code();
    
    /**
     * 操作类型，用于区分读写权限
     * 如果不指定，将根据HTTP方法和操作名称自动推断
     *
     * @return 操作类型
     */
    ApiOperationTypeEnum operationType() default ApiOperationTypeEnum.read;
    
    /**
     * 是否自动推断操作类型
     * 当为true时，将忽略operationType属性，根据HTTP方法和操作名称自动推断
     *
     * @return 是否自动推断
     */
    boolean autoInferOperationType() default true;
}
