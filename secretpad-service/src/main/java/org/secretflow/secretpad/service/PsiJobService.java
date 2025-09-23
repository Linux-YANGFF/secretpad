package org.secretflow.secretpad.service;

import org.secretflow.secretpad.service.model.psi.*;
import org.secretflow.secretpad.service.model.data.DownloadInfo;
import org.secretflow.secretpad.service.model.common.JobDetailLogVO;
import org.secretflow.secretpad.service.model.common.GetJobDetailLogRequest;

import java.util.List;
/**
 * PSI任务服务接口
 */
public interface PsiJobService {
    
    /**
     * 创建PSI任务  
     * @param request 创建请求
     * @return 任务ID
     */
    CreatePsiJobVO createPsiJob(CreatePsiJobRequest request);

    /**
     * 开始PSI任务
     * @param request 开始请求
     * @return 是否成功
     */
    StartCommonJobVO startPsiJob(StartPsiJobRequest request);

    /**
     * 获取PSI任务列表
     */
    PsiJobListVO listPsiJobs(PsiJobListRequest request);

    /**
     * 查询PSI任务状态
     * @param request 包含jobIds的请求
     * @return PSI任务状态信息
     */
    PsiJobStatusVO getPsiJobStatus(PsiJobStatusRequest request);

    /**
     * 取消PSI任务
     * @param request 包含jobId和nodeId的请求
     */
    void cancelPsiJob(CancelPsiJobRequest request);

    /**
     * 停止PSI任务
     * @param request 包含jobId和nodeId的请求
     */
    void stopPsiJob(StopPsiJobRequest request);

    /**
     * 继续PSI任务
     * @param request 包含jobId和nodeId的请求
     */
    void restartPsiJob(RestartPsiJobRequest request);

    /**
     * Rerun PSI job with parameter adjustment
     * @param request rerun PSI job request containing original jobId and new parameters
     * @return rerun PSI job response with new job information
     */
    RerunPsiJobVO rerunPsiJob(CreatePsiJobRequest request);

    /**
     * 删除PSI任务（仅在当前节点）
     * @param request 包含jobId和nodeId的请求
     */
    void deletePsiJob(DeletePsiJobRequest request);

    /**
     * 下载PSI结果文件
     *
     * @param request 下载PSI结果请求
     * @return 文件下载信息
     */
    DownloadInfo downloadPsiResult(DownloadPsiResultRequest request);

    /**
     * 获取PSI任务日志
     *
     * @param request 获取PSI任务日志请求
     * @return PSI任务日志列表
     */
    List<PsiJobLogVO> getPsiJobLogs(GetPsiJobLogsRequest request);

    /**
     * 获取任务详细日志
     *
     * @param request 获取任务详细日志请求
     * @return 任务详细日志
     */
    JobDetailLogVO getJobDetailLog(GetJobDetailLogRequest request);
}