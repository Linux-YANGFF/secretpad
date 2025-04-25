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
@Tag(name = "数据表管理", description = "数据表相关接口")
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
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATATABLE_CREATE)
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
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATATABLE_DELETE)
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
    @Operation(summary = "查询被授权的数据表列表", description = "查询当前节点被其他节点授权的PSI数据表列表")
    @ApiResponse(responseCode = "200", description = "成功",
        content = @Content(mediaType = "application/json", 
        schema = @Schema(implementation = GrantedDatatableListVO.class)))
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.DATATABLE_GRANTED_LIST)
    public SecretPadResponse<GrantedDatatableListVO> listGrantedDatatables(
            @RequestBody @Valid @Parameter(description = "查询参数") ListGrantedDatatableRequest request) {
        return SecretPadResponse.success(datatableService.listGrantedDatatables(request));
    }

}
