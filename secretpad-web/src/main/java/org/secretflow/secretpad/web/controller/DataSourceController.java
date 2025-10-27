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

package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.service.DatasourceService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.datasource.*;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.constant.AdminLogCodeConstants;
import org.secretflow.secretpad.common.annotation.AdminLog;

import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * @author chenmingliang
 * @date 2024/05/23
 */
@RestController
@RequestMapping("/api/v1alpha1/datasource")
@Tag(name = "数据源管理", description = "外部数据源的配置和管理，支持多种数据库类型的连接和数据导入")
@AllArgsConstructor
public class DataSourceController {

    private final DatasourceService datasourceService;

    @PostMapping("/create")
    @Operation(summary = "创建数据源", description = "创建新的外部数据源连接配置，支持MySQL、PostgreSQL等多种数据库类型")
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATA_SOURCE_CREATE)
    @AdminLog(value = AdminLogCodeConstants.DATA_SOURCE_CREATE, messageParams = {"name", "type"})
    public SecretPadResponse<CreateDatasourceVO> create(@RequestBody @Valid CreateDatasourceRequest createDatasourceRequest) {
        return SecretPadResponse.success(datasourceService.createDatasource(createDatasourceRequest));
    }

    @PostMapping("/delete")
    @Operation(summary = "删除数据源", description = "删除指定的数据源配置，同时会删除基于该数据源创建的数据表")
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATA_SOURCE_DELETE)
    @AdminLog(value = AdminLogCodeConstants.DATA_SOURCE_DELETE, messageParams = {"dataTableName"})
    public SecretPadResponse delete(@RequestBody @Valid DeleteDatasourceRequest deleteDatasourceRequest) {
        datasourceService.deleteDatasource(deleteDatasourceRequest);
        return SecretPadResponse.success();
    }

    @PostMapping("/list")
    @Operation(summary = "查询数据源列表", description = "分页查询当前节点配置的所有数据源列表")
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATA_SOURCE_LIST)
    public SecretPadResponse<DatasourceListVO> list(@RequestBody @Valid DatasourceListRequest datasourceListRequest) {
        return SecretPadResponse.success(datasourceService.listDatasource(datasourceListRequest));
    }

    @PostMapping("/detail")
    @Operation(summary = "获取数据源详情", description = "查询指定数据源的配置详情和连接状态信息")
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATA_SOURCE_DETAIL)
    public SecretPadResponse<DatasourceDetailAggregateVO> detail(@RequestBody @Valid DatasourceDetailRequest datasourceListRequest) {
        return SecretPadResponse.success(datasourceService.datasourceDetail(datasourceListRequest));
    }

    /**
     * query the datasource belongs to which nodes
     *
     * @param datasourceNodesRequest
     * @return DatasourceNodesVO
     */
    @PostMapping("/nodes")
    @Operation(summary = "查询数据源所属节点", description = "查询指定数据源被哪些节点使用和管理")
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATA_SOURCE_NODES)
    public SecretPadResponse<DatasourceNodesVO> nodes(@RequestBody @Valid DatasourceNodesRequest datasourceNodesRequest) {
        return SecretPadResponse.success(datasourceService.datasourceNodes(datasourceNodesRequest));
    }

}
