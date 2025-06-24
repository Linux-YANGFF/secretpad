package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.model.psi.*;
import org.secretflow.secretpad.service.model.data.DownloadInfo;
import org.secretflow.secretpad.service.model.psi.DownloadPsiResultRequest;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.service.model.common.JobDetailLogVO;
import org.secretflow.secretpad.service.model.common.GetJobDetailLogRequest;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ResponseBody;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;


import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation; 
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.io.InputStream;

@RestController
@RequestMapping("/api/v1alpha1/psi/job")
@Tag(name = "PSI任务管理", description = "隐私集合求交(Private Set Intersection)任务的全生命周期管理，包括任务创建、启动、状态监控、结果下载等功能")
public class PsiJobController {
    private final static Logger LOGGER = LoggerFactory.getLogger(PsiJobController.class);

    @Autowired
    private PsiJobService psiJobService;
    
    /**
     * 创建PSI任务
     */
    @Operation(summary = "创建PSI任务", description = "创建新的隐私集合求交任务，配置参与方数据源、求交字段、输出设置等参数")
    @PostMapping("/create")
    @DataResource(field = "initiatorNodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_CREATE)
    public SecretPadResponse<CreatePsiJobVO> createPsiJob(@Valid @RequestBody CreatePsiJobRequest request) {
        return SecretPadResponse.success(psiJobService.createPsiJob(request));
    }

    /**
     * 开始PSI任务
     */
    @Operation(summary = "启动PSI任务", description = "启动已创建的PSI任务开始执行求交计算，所有参与方确认后任务将开始运行")
    @PostMapping("/start")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_START)
    public SecretPadResponse<StartCommonJobVO> startPsiJob(@Valid @RequestBody StartPsiJobRequest request) {
        return SecretPadResponse.success(psiJobService.startPsiJob(request));
    }

    /**
     * 获取PSI任务列表
     */
    @Operation(summary = "获取PSI任务列表", description = "分页查询PSI任务列表，支持按状态、时间范围、参与方等条件筛选任务")
    @PostMapping("/list")
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_LIST)
    public SecretPadResponse<PsiJobListVO> listPsiJobs(@Valid @RequestBody PsiJobListRequest request) {
        return SecretPadResponse.success(psiJobService.listPsiJobs(request));
    }

    /**
     * 获取PSI授权数据表列表
     */
    @Operation(summary = "获取PSI授权数据表列表", description = "查询当前节点可用于PSI计算的已授权数据表列表，包括数据表的基本信息和字段详情")
    @PostMapping("/datatables")
    @ApiResource(code = ApiResourceCodeConstants.PSI_DATATABLE_LIST)
    public SecretPadResponse<List<PsiListDatatableVO>> listPsiDatatables(@Valid @RequestBody PsiJobDatatablesRequest request) {
        return SecretPadResponse.success(psiJobService.listPsiDatatables(request));
    }

    /**
     * 批量查询PSI任务状态
     *
     * @param request 包含jobIds的请求
     * @return PSI任务状态信息
     */
    @Operation(summary = "批量查询PSI任务状态", description = "批量查询多个PSI任务的当前状态、执行进度和各参与方的状态信息")
    @PostMapping("/status")
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_STATUS)
    public SecretPadResponse<PsiJobStatusVO> getPsiJobStatus(@Valid @RequestBody PsiJobStatusRequest request) {
        return SecretPadResponse.success(psiJobService.getPsiJobStatus(request));
    }

    /**
     * 取消PSI任务
     *
     * @param request 包含jobId和nodeId的请求
     * @return 操作结果
     */
    @Operation(summary = "取消PSI任务", description = "取消正在执行或等待中的PSI任务，取消后任务无法继续执行")
    @PostMapping("/cancel")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_CANCEL)
    public SecretPadResponse<Void> cancelPsiJob(@Valid @RequestBody CancelPsiJobRequest request) {
        psiJobService.cancelPsiJob(request);
        return SecretPadResponse.success();
    }

    /**
     * 停止PSI任务
     *
     * @param request 包含jobId和nodeId的请求
     * @return 操作结果
     */
    @Operation(summary = "停止PSI任务", description = "停止正在执行的PSI任务，停止后可通过重启接口恢复执行")
    @PostMapping("/stop")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_STOP)
    public SecretPadResponse<Void> stopPsiJob(@Valid @RequestBody StopPsiJobRequest request) {
        psiJobService.stopPsiJob(request);
        return SecretPadResponse.success();
    }

    /**
     * 继续PSI任务
     *
     * @param request 包含jobId和nodeId的请求
     * @return 操作结果
     */
    @Operation(summary = "重启PSI任务", description = "重启之前被停止的PSI任务，任务将从停止点继续执行")
    @PostMapping("/restart")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_RESTART)
    public SecretPadResponse<Void> restartPsiJob(@Valid @RequestBody RestartPsiJobRequest request) {
        psiJobService.restartPsiJob(request);
        return SecretPadResponse.success();
    }

    /**
     * 删除PSI任务
     *
     * @param request 包含jobId和nodeId的请求
     * @return 操作结果
     */
    @Operation(summary = "删除PSI任务", description = "永久删除指定的PSI任务及其相关数据，此操作不可恢复，请谨慎使用")
    @PostMapping("/delete")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_DELETE)
    public SecretPadResponse<Void> deletePsiJob(@Valid @RequestBody DeletePsiJobRequest request) {
        psiJobService.deletePsiJob(request);
        return SecretPadResponse.success();
    }

    /**
     * 获取PSI任务日志
     *
     * @param request 包含jobId的请求
     * @return 操作结果
     */
    @Operation(summary = "获取PSI任务日志", description = "获取PSI任务的执行日志信息，包括各阶段的运行日志和错误信息")
    @PostMapping("/logs")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_LOGS)
    public SecretPadResponse<List<PsiJobLogVO>> getPsiJobLogs(@Valid @RequestBody GetPsiJobLogsRequest request) {
        return SecretPadResponse.success(psiJobService.getPsiJobLogs(request));
    }

    /**
     * 下载PSI结果文件
     *
     * @param response HTTP响应
     * @param request 下载PSI结果请求
     */
    @ResponseBody
    @Operation(summary = "下载PSI结果文件", description = "下载PSI任务的求交结果文件，包含双方数据的交集记录")
    @PostMapping(value = "/downloadResult")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_DOWNLOAD_RESULT)
    public void downloadResult(HttpServletResponse response, @Valid @RequestBody DownloadPsiResultRequest request) {
        DownloadInfo downloadInfo = psiJobService.downloadPsiResult(request);
        
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + downloadInfo.getFileName());
        response.setContentLength(downloadInfo.getFileLength());
        
        try {
            ServletOutputStream outputStream = response.getOutputStream();
            InputStream inputStream = downloadInfo.getInputStream();
            
            if (downloadInfo.getFileLength() == 0) {
                response.setContentLength("No data".getBytes().length);
                outputStream.write("No data".getBytes());
            } else {
                byte[] buf = new byte[1024];
                int len;
                while ((len = inputStream.read(buf)) > 0) {
                    outputStream.write(buf, 0, len);
                }
            }
            
            inputStream.close();
            outputStream.close();
        } catch (Exception e) {
            LOGGER.error("下载PSI结果文件失败: {}", e.getMessage());
            throw SecretpadException.of(SystemErrorCode.UNKNOWN_ERROR, e);
        }
    }

    @Operation(summary = "获取PSI任务详细日志", description = "获取PSI任务的详细日志信息，支持分页查询和日志级别筛选")
    @PostMapping("/detail-logs")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PSI_JOB_DETAIL_LOGS)
    public SecretPadResponse<JobDetailLogVO> getJobDetailLog(@Valid @RequestBody GetJobDetailLogRequest request) {
        return SecretPadResponse.success(psiJobService.getJobDetailLog(request));
    }

} 