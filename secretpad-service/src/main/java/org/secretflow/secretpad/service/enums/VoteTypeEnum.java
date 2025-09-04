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

package org.secretflow.secretpad.service.enums;

/**
 * VoteTypeEnum.
 *
 * @author cml
 * @date 2023/09/20
 */
public enum VoteTypeEnum {
    // 下载
    TEE_DOWNLOAD,
    // 节点路由
    NODE_ROUTE,
    // 项目创建
    PROJECT_CREATE,
    // 项目归档
    PROJECT_ARCHIVE,
    // 项目节点添加
    PROJECT_NODE_ADD,
    // 通用任务创建
    COMMON_JOB_CREATE,
}
