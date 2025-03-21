package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.model.psi.CreatePsiJobRequest;
import org.secretflow.secretpad.service.model.psi.CreatePsiJobVO;
import org.secretflow.secretpad.service.model.graph.StartCommonJobVO;
import org.secretflow.secretpad.service.model.psi.StartPsiJobRequest;
import org.secretflow.secretpad.service.model.psi.PsiJobListVO;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1alpha1/psi/job")
@Tag(name = "PSI任务管理")
public class PsiJobController {

    @Autowired
    private PsiJobService psiJobService;
    
    /**
     * 创建PSI任务
     */
    @Operation(summary = "创建PSI任务")
    @PostMapping("/create")
    @DataResource(field = "initiatorNodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_CREATE)
    public SecretPadResponse<CreatePsiJobVO> createPsiJob(@Valid @RequestBody CreatePsiJobRequest request) {
        return SecretPadResponse.success(psiJobService.createPsiJob(request));
    }

    /**
     * 开始PSI任务
     */
    @Operation(summary = "开始PSI任务")
    @PostMapping("/start")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_START)
    public SecretPadResponse<StartCommonJobVO> startPsiJob(@Valid @RequestBody StartPsiJobRequest request) {
        return SecretPadResponse.success(psiJobService.startPsiJob(request));
    }

    /**
     * 获取PSI任务列表
     */
    @Operation(summary = "获取PSI任务列表")
    @GetMapping("/list")
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_LIST)
    public SecretPadResponse<PsiJobListVO> listPsiJobs() {
        return SecretPadResponse.success(psiJobService.listPsiJobs());
    }

    
    /**
     * 获取PSI任务状态
     */
    // @Operation(summary = "获取PSI任务状态")
    // @GetMapping("/status/{jobId}")
    // @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_STATUS)
    // public SecretPadResponse<?> getPsiJobStatus(@PathVariable String jobId) {
    //     return SecretPadResponse.success(psiJobService.getJobStatus(jobId));
    // }
    
    // /**
    //  * 获取PSI任务日志
    //  */
    // @Operation(summary = "获取PSI任务日志")
    // @GetMapping("/logs/{jobId}")
    // @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_LOGS)
    // public SecretPadResponse<?> getPsiJobLogs(@PathVariable String jobId) {
    //     return SecretPadResponse.success(psiJobService.getJobLogs(jobId));
    // }
    
    // /**
    //  * 获取项目下的PSI任务列表
    //  */
    // @Operation(summary = "获取项目下的PSI任务列表")
    // @GetMapping("/list/{projectId}")
    // @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    // @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_LIST)
    // public SecretPadResponse<?> listPsiJobs(@PathVariable String projectId) {
    //     return SecretPadResponse.success(psiJobService.listJobs(projectId));
    // }
    
    // /**
    //  * 执行任务操作
    //  */
    // @Operation(summary = "执行任务操作")
    // @PostMapping("/operation/{jobId}")
    // @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_OPERATION)
    // public SecretPadResponse<Boolean> executeOperation(
    //         @PathVariable String jobId, 
    //         @RequestParam String operation) {
    //     return SecretPadResponse.success(psiJobService.executeOperation(jobId, operation));
    // }
} 