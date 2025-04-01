package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
/**
 * 启动通用任务视图对象
 * 
 * @author yangfangfan
 * @date 2025/03/18
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class StartCommonJobVO {
    /**
     * 任务ID
     */
    private String jobId;
    
    /**
     * 任务跟踪ID
     */
    private String taskId;
    
    /**
     * 消息（可选）
     */
    private String message;
    
    /**
     * 构造函数 - 不带消息
     */
    public StartCommonJobVO(String jobId, String taskId) {
        this.jobId = jobId;
        this.taskId = taskId;
        this.message = null;
    }
}
