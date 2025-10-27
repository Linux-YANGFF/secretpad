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

package org.secretflow.secretpad.web.controller;


import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.service.DatatableService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.datatable.*;
import org.secretflow.secretpad.common.annotation.AdminLog;
import org.secretflow.secretpad.common.constant.AdminLogCodeConstants;

import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Datatable controller
 *
 * @author xiaonan
 * @date 2023/05/25
 */
@RestController
@RequestMapping(value = "/api/v1alpha1/datatable")
@Tag(name = "数据表管理", description = "数据表的创建、查询、删除和授权管理，支持CSV等格式的数据导入和字段配置")
public class DatatableController {

    @Autowired
    private DatatableService datatableService;


    /**
     * Create datatable api
     *
     * @param request create datatable request
     * @return
     */
    @PostMapping(value = "/create")
    @Operation(summary = "创建数据表", description = "基于上传的数据文件创建新的数据表，支持字段类型推断和数据表元信息配置")
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATATABLE_CREATE)
    @AdminLog(value = AdminLogCodeConstants.DATATABLE_CREATE, messageParams = {"datatableName"})
    public SecretPadResponse<CreateDatatableVO> createDataTable(@RequestBody @Valid CreateDatatableRequest request) {
        return SecretPadResponse.success(datatableService.createDataTable(request));
    }

    /**
     * List datatable api
     *
     * @param request list datatable request
     * @return successful SecretPadResponse with datatable list view object
     */
    @ResponseBody
    @PostMapping(value = "/list", consumes = "application/json")
    @Operation(summary = "查询数据表列表", description = "分页查询指定节点拥有的数据表列表，支持按名称、类型等条件筛选")
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATATABLE_LIST)
    public SecretPadResponse<AllDatatableListVO> listDatatables(@RequestBody @Valid ListDatatableRequest request) {
        return SecretPadResponse.success(datatableService.listDatatablesByOwnerId(request));
    }

    /**
     * Query datatable api
     *
     * @param request get datatable request
     * @return successful SecretPadResponse with datatable view object
     */
    @ResponseBody
    @PostMapping(value = "/get", consumes = "application/json")
    @Operation(summary = "获取数据表详情", description = "查询指定数据表的详细信息，包括字段结构、数据类型、样本数量等")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATATABLE_GET)
    public SecretPadResponse<DatatableNodeVO> getDatatable(@RequestBody @Valid GetDatatableRequest request) {
        return SecretPadResponse.success(datatableService.getDatatable(request));
    }

    /**
     * Delete datable api
     *
     * @param request delete datatable request
     * @return successful SecretPadResponse with null data
     */
    @PostMapping(value = "/delete", consumes = "application/json")
    @Operation(summary = "删除数据表", description = "删除指定的数据表及其相关数据，此操作不可恢复，请谨慎使用")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATATABLE_DELETE)
    @AdminLog(value = AdminLogCodeConstants.DATATABLE_DELETE, messageParams = {"datatableName"})
    public SecretPadResponse<Void> deleteDatatable(@RequestBody @Valid DeleteDatatableRequest request) {
        datatableService.deleteDatatable(request);
        return SecretPadResponse.success();
    }

    /**
     * Push datable to tee node api
     *
     * @param request push datable to tee node request
     * @return successful SecretPadResponse with null data
     */
    @PostMapping(value = "/pushToTee", consumes = "application/json")
    @Operation(summary = "推送数据表到TEE节点", description = "将数据表推送到可信执行环境(TEE)节点，用于可信计算")
    @AdminLog(value = AdminLogCodeConstants.DATATABLE_PUSH_TO_TEE, messageParams = {"datatableName"})
    public SecretPadResponse<Void> pushDatatableToTeeNode(@RequestBody @Valid PushDatatableToTeeRequest request) {
        datatableService.pushDatatableToTeeNode(request);
        return SecretPadResponse.success();
    }

    /**
     * 查询被授权的数据表列表
     *
     * @param request 查询请求
     * @return 被授权的数据表列表
     */
    @ResponseBody
    @PostMapping(value = "/granted/list", consumes = "application/json")
    @Operation(summary = "查询被授权的数据表列表", description = "查询当前节点被其他节点授权的PSI数据表列表，显示可用于隐私计算的外部数据资源")
    @ApiResponse(responseCode = "200", description = "成功",
        content = @Content(mediaType = "application/json", 
        schema = @Schema(implementation = AllDatatableListVO.class)))
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATATABLE_GRANTED_LIST)
    public SecretPadResponse<AllDatatableListVO> listGrantedDatatables(
            @RequestBody @Valid @Parameter(description = "查询参数") ListGrantedDatatableRequest request) {
        return SecretPadResponse.success(datatableService.listGrantedDatatables(request));
    }

}
