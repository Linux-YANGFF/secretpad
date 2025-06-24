package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.data.DownloadInfo;
import org.secretflow.secretpad.service.model.fi.*;
import  org.secretflow.secretpad.service.model.common.JobDetailLogVO;
import org.secretflow.secretpad.service.model.common.GetJobDetailLogRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.io.InputStream;
import java.util.List;

/**
 * 联合预测任务控制器
 *
 * @author yangfangfan
 * @date 2025/04/15
 */
@RestController
@RequestMapping("/api/v1alpha1/fi/job")
@Tag(name = "联合预测任务管理", description = "联合预测(Federated Inference)任务的全生命周期管理，包括任务创建、执行、监控、结果下载等功能")
public class FiProjectJobController {

    private static final Logger LOGGER = LoggerFactory.getLogger(FiProjectJobController.class);

    @Autowired
    private FiProjectJobService fiProjectJobService;

    /**
     * 创建联合预测任务
     */
    @Operation(summary = "创建联合预测任务", description = "在指定项目中创建新的联合预测任务，需要配置参与方信息、模型参数、预测数据源等")
    @PostMapping("/create")
    @DataResource(field = "initiatorNodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_CREATE)
    public SecretPadResponse<CreateFiProjectJobVO> createFiProjectJob(@Valid @RequestBody CreateFiProjectJobRequest request) {
        return SecretPadResponse.success(fiProjectJobService.createJob(request));
    }
    
    /**
     * 获取联合预测授权数据表列表
     */
    @Operation(summary = "获取联合预测授权数据表列表", description = "查询当前节点可用于联合预测的已授权数据表列表，包括数据表的元信息和字段信息")
    @PostMapping("/datatables")
    @ApiResource(code = ApiResourceCodeConstants.FI_DATATABLE_LIST)
    public SecretPadResponse<List<FiListDatatableVO>> listFiProjectDatatables(@Valid @RequestBody FiProjectJobDatatablesRequest request) {
        return SecretPadResponse.success(fiProjectJobService.listFiProjectDatatables(request));
    }
    
    /**
     * 获取联合预测任务列表
     */
    @Operation(summary = "获取联合预测任务列表", description = "分页查询联合预测任务列表，支持按状态、时间范围等条件筛选，返回任务概要信息")
    @PostMapping("/list")
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_LIST)
    public SecretPadResponse<FiJobListVO> listFiJobs(@Valid @RequestBody FiJobListRequest request) {
        return SecretPadResponse.success(fiProjectJobService.listFiJobs(request));
    }

    /**
     * 获取联合预测任务状态
     */
    @Operation(summary = "获取联合预测任务状态", description = "查询指定联合预测任务的当前执行状态、进度信息和各参与方的状态详情")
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
    @Operation(summary = "删除联合预测任务", description = "永久删除指定的联合预测任务及其相关数据，此操作不可恢复，请谨慎使用")
    @PostMapping("/delete")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_DELETE)
    public SecretPadResponse<Void> deleteFiJob(@Valid @RequestBody DeleteFiJobRequest request) {
        fiProjectJobService.deleteFiJob(request);
        return SecretPadResponse.success();
    }

    /**
     * 取消联合预测任务
     *
     * @param request 包含jobId和nodeId的请求
     * @return 操作结果
     */
    @Operation(summary = "取消联合预测任务", description = "取消正在执行或等待中的联合预测任务，已完成的任务无法取消")
    @PostMapping("/cancel")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_CANCEL)
    public SecretPadResponse<Void> cancelFiJob(@Valid @RequestBody CancelFiJobRequest request) {
        fiProjectJobService.cancelFiJob(request);
        return SecretPadResponse.success();
    }

    /**
     * 获取联合预测任务日志
     *
     * @param request 包含jobId和nodeId的请求
     * @return 操作结果
     */
    @Operation(summary = "获取联合预测任务日志", description = "获取联合预测任务的执行日志信息，包括任务各阶段的运行日志和错误信息")
    @PostMapping("/logs")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_LOGS)
    public SecretPadResponse<List<FiJobLogVO>> getFiJobLogs(@Valid @RequestBody GetFiJobLogsRequest request) {
        return SecretPadResponse.success(fiProjectJobService.getFiJobLogs(request));
    }

    /**
     * 下载联合预测结果文件
     *
     * @param response HTTP响应
     * @param request 下载联合预测结果请求
     */
    @ResponseBody
    @Operation(summary = "下载联合预测结果文件", description = "下载联合预测任务的预测结果文件，支持CSV、JSON等格式的结果数据导出")
    @PostMapping(value = "/downloadResult")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_RESULT_DOWNLOAD)
    public void downloadResult(HttpServletResponse response, @Valid @RequestBody DownloadFiResultRequest request) {
        DownloadInfo downloadInfo = fiProjectJobService.downloadFiResult(request);
        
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
            LOGGER.error("下载联合预测结果文件失败: {}", e.getMessage());
            throw SecretpadException.of(SystemErrorCode.UNKNOWN_ERROR, e);
        }
    }

    @Operation(summary = "获取联合预测任务详细日志", description = "获取联合预测任务的详细日志信息，包括分页查询和日志级别筛选功能")
    @PostMapping("/detail-logs")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_JOB_DETAIL_LOGS)
    public SecretPadResponse<JobDetailLogVO> getJobDetailLog(@Valid @RequestBody GetJobDetailLogRequest request) {
        return SecretPadResponse.success(fiProjectJobService.getJobDetailLog(request));
    }
}
