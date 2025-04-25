package org.secretflow.secretpad.service.model.fi;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.util.Date;

/**
 * 联合预测任务日志响应
 *
 * @author yangfangfan
 * @date 2025/04/27
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FiJobLogVO {
    
    /**
     * 日志级别
     */
    @Schema(description = "日志级别")
    private String logLevel;
    
    /**
     * 日志时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @Schema(description = "日志时间")
    private Date logTime;
    
    /**
     * 日志消息
     */
    @Schema(description = "日志消息")
    private String logMessage;
}
