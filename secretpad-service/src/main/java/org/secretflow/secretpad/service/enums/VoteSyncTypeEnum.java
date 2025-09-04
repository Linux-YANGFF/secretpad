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
 * VoteSyncTypeEnum - 投票同步类型枚举
 * 
 * 注意：此枚举仅用于投票流程相关的数据同步
 * PSI/FI任务实体数据应通过JPA数据同步机制处理，已在data.sync配置中
 *
 * @author cml
 * @date 2023/11/02
 */
public enum VoteSyncTypeEnum {
    // 投票核心数据
    VOTE_REQUEST,
    VOTE_INVITE,
    
    // 特殊审批流程
    NODE_ROUTE,
    TEE_NODE_DATATABLE_MANAGEMENT,
    
    // 项目相关投票
    PROJECT_APPROVAL_CONFIG,  // 用于PROJECT_CREATE, PROJECT_ARCHIVE等
    PROJECT,                  // 项目创建投票时的项目实体
    PROJECT_NODE,             // 项目创建投票时的项目节点关系
    PROJECT_INST,             // 项目创建投票时的项目机构关系
    
    // 通用任务审批配置（PSI/FI任务投票）
    COMMON_PROJECT_APPROVAL_CONFIG,
    
    // 项目空间相关投票
    PROJECT_SPACE,            // 项目空间实体
    PROJECT_SPACE_NODE,       // 项目空间节点关系
}
