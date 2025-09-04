package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.dto.SecretPadResponse;
import org.secretflow.secretpad.service.PrivacyComputingService;
import org.secretflow.secretpad.service.model.privacy.*;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1alpha1/privacy-computing")
@Tag(name = "隐私计算项目接口")
public class PrivacyComputingController {
    
    @Autowired
    private PrivacyComputingService privacyComputingService;
    
    @PostMapping("/tasks")
    @Operation(summary = "查询隐私计算任务列表")
    @ApiResource(code = ApiResourceCodeConstants.PRIVACY_COMPUTING_TASK_LIST)
    public SecretPadResponse<PrivacyComputingTaskListVO> listTasks(
            @Valid @RequestBody PrivacyComputingTaskListRequest request) {
        return SecretPadResponse.success(privacyComputingService.listTasks(request));
    }
    
    @PostMapping("/task/detail")
    @Operation(summary = "查询隐私计算任务详情")
    @ApiResource(code = ApiResourceCodeConstants.PRIVACY_COMPUTING_TASK_DETAIL)
    public SecretPadResponse<PrivacyComputingTaskDetailVO> getTaskDetail(
            @Valid @RequestBody PrivacyComputingTaskDetailRequest request) {
        return SecretPadResponse.success(privacyComputingService.getTaskDetail(request));
    }
}