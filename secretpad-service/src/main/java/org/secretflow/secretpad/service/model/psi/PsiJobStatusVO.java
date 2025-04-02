package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * PSI任务状态批量查询响应
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PsiJobStatusVO {
    
    /**
     * 任务状态列表
     */
    private List<TaskStatus> taskStatusList;
    
    /**
     * 任务状态详情
     */
    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class TaskStatus {
        /**
         * 任务ID
         */
        private String taskId;
        
        /**
         * 作业ID
         */
        private String jobId;
        
        /**
         * 任务状态
         */
        private String status;
        
        /**
         * 进度
         */
        private String progress;
        
        /**
         * 当前任务是否已完成
         */
        private boolean finished;

        /**
         * 下载的domainId
         */
        private String domainDataID;
    }
} 