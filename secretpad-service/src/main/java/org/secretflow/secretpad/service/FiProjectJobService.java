package org.secretflow.secretpad.service;

import org.secretflow.secretpad.service.model.data.DownloadInfo;
import org.secretflow.secretpad.service.model.fi.*;
import org.secretflow.secretpad.service.model.common.JobDetailLogVO;
import org.secretflow.secretpad.service.model.common.GetJobDetailLogRequest;

import java.util.List;

/**
 * 联合预测任务服务接口
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
public interface FiProjectJobService {

    /**
     * 创建联合预测任务(带列配置)
     *
     * @param projectId 项目ID
     * @param name 任务名称
     * @param desc 任务描述
     * @param initiatorTableId 发起方数据表ID
     * @param initiatorModel 发起方模型
     * @param partnerNodeId 合作方节点ID
     * @param partnerTableId 合作方数据表ID
     * @param initiatorKeyColumns 发起方键列
     * @param partnerKeyColumns 参与方键列
     * @param templateId 模板ID（可选）
     * @return 创建的任务信息
     */
    CreateFiProjectJobVO createJob(CreateFiProjectJobRequest request);
    
    /**
     * 获取联合预测授权数据表列表
     *
     * @param request 含有节点ID的请求
     * @return 联合预测数据表列表
     */
    List<FiListDatatableVO> listFiProjectDatatables(FiProjectJobDatatablesRequest request);
    
    /**
     * 获取联合预测任务列表
     *
     * @param request 任务列表请求
     * @return 联合预测任务列表视图对象
     */
    FiJobListVO listFiJobs(FiJobListRequest request);

    /**
     * 获取联合预测任务状态
     *
     * @param request 任务状态请求
     * @return 联合预测任务状态视图对象
     */
    FiJobStatusVO getFiJobStatus(FiJobStatusRequest request);

    /**
     * 删除联合预测任务
     *
     * @param request 包含jobId和nodeId的请求
     */
    void deleteFiJob(DeleteFiJobRequest request);

    /**
     * 取消联合预测任务
     *
     * @param request 包含jobId和nodeId的请求
     */
    void cancelFiJob(CancelFiJobRequest request);

    /**
     * 获取联合预测任务日志
     *
     * @param request 获取日志请求
     * @return 日志列表
     */
    List<FiJobLogVO> getFiJobLogs(GetFiJobLogsRequest request);
    
    /**
     * 下载联合预测结果
     *
     * @param request 下载结果请求
     * @return 下载信息
     */
    DownloadInfo downloadFiResult(DownloadFiResultRequest request);

    /**
     * 获取任务详细日志
     *
     * @param request 获取任务详细日志请求
     * @return 任务详细日志
     */
    JobDetailLogVO getJobDetailLog(GetJobDetailLogRequest request);
} 