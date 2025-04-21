package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.fi.CreateFiProjectJobRequest;
import org.secretflow.secretpad.service.model.fi.CreateFiProjectJobVO;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

/**
 * 联合预测任务控制器
 *
 * @author yangfangfan
 * @date 2025/04/15
 */
@RestController
@RequestMapping("/api/v1alpha1/fi/job")
@Tag(name = "联合预测任务管理")
public class FiProjectJobController {

    @Autowired
    private FiProjectJobService fiProjectJobService;

    /**
     * 创建联合预测任务
     */
    @Operation(summary = "创建联合预测任务")
    @PostMapping("/create")
    @DataResource(field = "initiatorNodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_CREATE)
    public SecretPadResponse<CreateFiProjectJobVO> createFiProjectJob(@Valid @RequestBody CreateFiProjectJobRequest request) {
        return SecretPadResponse.success(fiProjectJobService.createJob(request));
    }
}
