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

package org.secretflow.secretpad.common.constant.role;

/**
 * Role Code Constants
 *
 * @author yuexie
 * @date 2023-11-17
 */
public class Constants {

    public static final String EDGE_NODE = "EDGE_NODE";
    public static final String EDGE_USER = "EDGE_USER";
    public static final String P2P_NODE = "P2P_NODE";
    
    // 新增角色常量
    public static final String ADMIN = "ADMIN";  // 超级管理员
    public static final String INSTITUTION_ADMIN = "INSTITUTION_ADMIN";  // 机构管理员
    public static final String DATA_ADMIN = "DATA_ADMIN";
    public static final String MODELING_ENGINEER = "MODELING_ENGINEER";
    public static final String READ_ONLY_ADMIN = "READ_ONLY_ADMIN";
}
