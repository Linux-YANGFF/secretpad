package org.secretflow.secretpad.service.model.psi;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * PSI任务日志视图对象
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PsiJobLogVO {
    
    /**
     * 日志级别
     */
    private String logLevel;
    
    /**
     * 日志时间 - 使用格式化注解确保前端显示友好格式
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date logTime;
    
    /**
     * 日志消息
     */
    private String logMessage;
} 