package org.secretflow.secretpad.service.model.fi;

import lombok.*;

import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FiJobStatusVO {
    /**
     * 任务状态列表
     */
    private List<TaskStatus> taskStatusList;
    
    /**
     * 任务状态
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
         * 任务进度
         */
        private Integer progress;
        
        /**
         * 任务是否完成
         */
        private boolean finished;
        
        /**
         * 领域数据ID
         */
        private String domainDataID;
    }
}
