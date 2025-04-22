package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.fi.*;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
    
    /**
     * 获取联合预测授权数据表列表
     */
    @Operation(summary = "获取联合预测授权数据表列表")
    @PostMapping("/datatables")
    @ApiResource(code = ApiResourceCodeConstants.FI_DATATABLE_LIST)
    public SecretPadResponse<List<FiListDatatableVO>> listFiProjectDatatables(@Valid @RequestBody FiProjectJobDatatablesRequest request) {
        return SecretPadResponse.success(fiProjectJobService.listFiProjectDatatables(request));
    }
    
    /**
     * 获取联合预测任务列表
     */
    @Operation(summary = "获取联合预测任务列表")
    @PostMapping("/list")
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_LIST)
    public SecretPadResponse<FiJobListVO> listFiJobs(@Valid @RequestBody FiJobListRequest request) {
        return SecretPadResponse.success(fiProjectJobService.listFiJobs(request));
    }

    /**
     * 获取联合预测任务状态
     */
    @Operation(summary = "获取联合预测任务列表")
    @PostMapping("/status")
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_STATUS)
    public SecretPadResponse<FiJobStatusVO> getFiJobStatus(@Valid @RequestBody FiJobStatusRequest request) {
        return SecretPadResponse.success(fiProjectJobService.getFiJobStatus(request));
    }

    /**
     * 删除联合预测任务
     *
     * @param request 包含jobId和nodeId的请求
     * @return 操作结果
     */
    @Operation(summary = "删除联合预测任务")
    @PostMapping("/delete")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_DELETE)
    public SecretPadResponse<Void> deleteFiJob(@Valid @RequestBody DeleteFiJobRequest request) {
        fiProjectJobService.deleteFiJob(request);
        return SecretPadResponse.success();
    }
}
