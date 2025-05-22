package org.secretflow.secretpad.service;

import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.secretpad.service.model.common.GetJobDetailLogRequest;
import org.secretflow.secretpad.service.model.common.JobDetailLogVO;
import org.secretflow.secretpad.service.model.common.PartyLogVO;
import org.secretflow.v1alpha1.kusciaapi.Job;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

@Service
public class JobLogService {
    private static final Logger LOGGER = LoggerFactory.getLogger(JobLogService.class);
    
    @Autowired
    private KusciaGrpcClientAdapter kusciaGrpcClientAdapter;

    public JobDetailLogVO getJobDetailLog(GetJobDetailLogRequest request) {
        LOGGER.info("获取任务详细日志: jobId={}", request.getJobId());
        
        try {
            // 构建Kuscia查询请求
            Job.QueryJobRequest queryRequest = Job.QueryJobRequest.newBuilder()
                .setJobId(request.getJobId())
                .build();
            
            // 调用Kuscia API获取任务详情
            Job.QueryJobResponse response = kusciaGrpcClientAdapter.queryJob(queryRequest);
            
            // 检查响应状态
            if (response.getStatus().getCode() != 0) {
                LOGGER.error("查询任务详情失败: jobId={}, code={}, message={}", 
                    request.getJobId(), response.getStatus().getCode(), response.getStatus().getMessage());
                throw SecretpadException.of(JobErrorCode.JOB_QUERY_ERROR, 
                    "查询任务详情失败: " + response.getStatus().getMessage());
            }
            
            // 解析任务详情
            Job.QueryJobResponseData jobData = response.getData();
            String jobId = jobData.getJobId();
            String jobState = jobData.getStatus().getState();
            String jobErrMsg = jobData.getStatus().getErrMsg();
            
            // 初始化任务详细日志VO
            JobDetailLogVO logVO = JobDetailLogVO.builder()
                .jobId(jobId)
                .state(jobState)
                .errMsg(jobErrMsg)
                .build();
            
            // 解析任务状态
            if (jobData.getStatus().getTasksCount() > 0) {
                Job.TaskStatus taskStatus = jobData.getStatus().getTasks(0);
                logVO.setTaskId(taskStatus.getTaskId());
                logVO.setTaskState(taskStatus.getState());
                logVO.setTaskErrMsg(taskStatus.getErrMsg());
                
                // 解析各方日志
                List<PartyLogVO> partyLogs = new ArrayList<>();
                for (Job.PartyStatus partyStatus : taskStatus.getPartiesList()) {
                    PartyLogVO partyLog = PartyLogVO.builder()
                        .domainId(partyStatus.getDomainId())
                        .state(partyStatus.getState())
                        .errMsg(partyStatus.getErrMsg())
                        .build();
                    partyLogs.add(partyLog);
                }
                logVO.setPartyLogs(partyLogs);
            }
            
            return logVO;
            
        } catch (Exception e) {
            if (e instanceof SecretpadException) {
                throw e;
            }
            LOGGER.error("获取任务详细日志异常: jobId={}", request.getJobId(), e);
            throw SecretpadException.of(JobErrorCode.JOB_QUERY_ERROR, "获取任务详细日志异常: " + e.getMessage());
        }
    }
}
