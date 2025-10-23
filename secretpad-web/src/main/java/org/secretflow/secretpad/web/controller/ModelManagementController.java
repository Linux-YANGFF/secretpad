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

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.service.ModelManagementService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.model.*;
import org.secretflow.secretpad.service.model.serving.ServingDetailVO;
import org.secretflow.secretpad.common.annotation.AdminLog;
import org.secretflow.secretpad.common.constant.AdminLogCodeConstants;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author chenmingliang
 * @date 2024/01/18
 */
@RestController
@RequestMapping("/api/v1alpha1/model")
@Tag(name = "模型管理", description = "机器学习模型的生命周期管理，包括模型查询、详情、在线服务部署等功能")
public class ModelManagementController {

    @Resource
    private ModelManagementService modelManagementService;

    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @PostMapping(value = "/page", consumes = "application/json")
    @Operation(summary = "分页查询模型列表", description = "分页查询项目中的所有训练模型，支持按名称、状态等条件筛选")
    public SecretPadResponse<ModelPackListVO> modelPackPage(@RequestBody @Valid QueryModelPageRequest queryModelPageRequest) {
        ModelPackListVO modelPackListVO = modelManagementService.modelPackPage(queryModelPageRequest);
        return SecretPadResponse.success(modelPackListVO);
    }


    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @PostMapping(value = "/detail", consumes = "application/json")
    @Operation(summary = "获取模型详情", description = "查询指定模型的详细信息，包括模型结构、参数、训练配置等")
    public SecretPadResponse<ModelPackDetailVO> modelPackDetail(@RequestBody @Valid QueryModelDetailRequest queryModelDetailRequest) {
        ModelPackDetailVO modelPackDetailVO = modelManagementService.modelPackDetail(queryModelDetailRequest.getModelId(), queryModelDetailRequest.getProjectId());
        return SecretPadResponse.success(modelPackDetailVO);
    }

    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @PostMapping(value = "/info", consumes = "application/json")
    @Operation(summary = "获取模型基本信息", description = "查询指定模型的基本信息和元数据")
    public SecretPadResponse<ModelPackInfoVO> modelPackInfo(@RequestBody @Valid QueryModelDetailRequest queryModelDetailRequest) {
        ModelPackInfoVO modelPackInfoVO = modelManagementService.modelPackInfo(queryModelDetailRequest.getModelId(), queryModelDetailRequest.getProjectId());
        return SecretPadResponse.success(modelPackInfoVO);
    }


    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @PostMapping(value = "/serving/create", consumes = "application/json")
    @Operation(summary = "创建模型在线服务", description = "将训练好的模型部署为在线推理服务，支持实时预测")
    @AdminLog(value = AdminLogCodeConstants.MODEL_SERVING_CREATE, messageParams = {"projectName", "modelName"})
    public SecretPadResponse<ModelPartiesVO> createServing(@RequestBody @Valid CreateModelServingRequest createModelServingRequest) {
        modelManagementService.createModelServing(createModelServingRequest.getProjectId(), createModelServingRequest.getModelId(), createModelServingRequest.getPartyConfigs());
        return SecretPadResponse.success();
    }

    @PostMapping(value = "/serving/detail", consumes = "application/json")
    @Operation(summary = "查询模型在线服务详情", description = "查询模型在线服务的配置和运行状态信息")
    @ApiResource(code = ApiResourceCodeConstants.MODEL_SERVING_DETAIL)
    public SecretPadResponse<ServingDetailVO> modelServing(@RequestBody @Valid QueryModelServingRequest queryModelServingRequest) {
        ServingDetailVO servingDetailVO = modelManagementService.queryModelServingDetail(queryModelServingRequest.getServingId());
        return SecretPadResponse.success(servingDetailVO);
    }


    @PostMapping(value = "/serving/delete", consumes = "application/json")
    @Operation(summary = "删除模型在线服务", description = "删除已部署的模型在线服务，停止推理功能")
    @AdminLog(value = AdminLogCodeConstants.MODEL_SERVING_DELETE, messageParams = {"projectName", "servingId"})
    @ApiResource(code = ApiResourceCodeConstants.MODEL_SERVING_DELETE)
    public SecretPadResponse<String> deleteModelServing(@RequestBody @Valid DeleteModelServingRequest deleteModelServingRequest) {
        modelManagementService.deleteModelServing(deleteModelServingRequest.getServingId());
        return SecretPadResponse.success(deleteModelServingRequest.getServingId());
    }

    @PostMapping(value = "/discard", consumes = "application/json")
    @Operation(summary = "废弃模型", description = "将模型标记为废弃状态，不再可用于推理服务")
    @AdminLog(value = AdminLogCodeConstants.MODEL_SERVING_DISCARD, messageParams = {"projectName", "modelName"})
    @ApiResource(code = ApiResourceCodeConstants.MODEL_SERVING_DISCARD)
    public SecretPadResponse<String> discardModelPack(@RequestBody @Valid DiscardModelPackRequest discardModelPackRequest) {
        modelManagementService.discardModelPack(discardModelPackRequest.getModelId());
        return SecretPadResponse.success(discardModelPackRequest.getModelId());
    }

    @ApiResource(code = ApiResourceCodeConstants.MODEL_DELETE)
    @PostMapping(value = "/delete", consumes = "application/json")
    @Operation(summary = "删除模型", description = "永久删除指定的模型文件和相关数据，此操作不可恢复")
    @AdminLog(value = AdminLogCodeConstants.MODEL_DELETE, messageParams = {"modelName"})
    public SecretPadResponse<String> deleteModelPack(@RequestBody @Valid DeleteModelPackRequest deleteModelPackRequest) {
        modelManagementService.deleteModelPack(deleteModelPackRequest.getNodeId(), deleteModelPackRequest.getModelId());
        return SecretPadResponse.success(deleteModelPackRequest.getModelId());
    }

}
