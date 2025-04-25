package org.secretflow.secretpad.service.serving.context;

import io.swagger.v3.oas.annotations.media.Schema;
import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 服务上下文数据传输对象
 *
 * @author yangfangfan
 * @date 2025/05/15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServingContextDTO {
    
    /**
     * 项目ID
     */
    @Schema(description = "项目ID")
    private String projectId;
    
    /**
     * 模型ID
     */
    @Schema(description = "模型ID")
    private String modelId;
    
    /**
     * 任务ID
     */
    @Schema(description = "任务ID")
    private String jobId;
    
    /**
     * 服务ID
     */
    @Schema(description = "服务ID")
    private String servingId;
    
    /**
     * 参与方配置
     */
    @Schema(description = "参与方配置")
    private List<PredictModelServingRequest.PartyConfig> partyConfigs;
    
    /**
     * 发起方节点ID
     */
    @Schema(description = "发起方节点ID")
    private String initiatorNodeId;
    
    /**
     * 参与方节点ID
     */
    @Schema(description = "参与方节点ID")
    private String partnerNodeId;
    
    /**
     * 服务状态
     */
    @Schema(description = "服务状态")
    private ServingStatusVO servingStatus;
    
    /**
     * 数据列表
     */
    @Schema(description = "数据列表")
    private List<String> dataList;
    
    /**
     * 连接ID
     */
    @Schema(description = "连接ID字段")
    private String joinId;
    
    /**
     * 结果名称
     */
    @Schema(description = "结果名称")
    private String resultName;
    
    /**
     * 预测结果文件路径
     */
    @Schema(description = "预测结果文件路径")
    private String resultFilePath;
    
    /**
     * 是否出错
     */
    @Schema(description = "是否出错")
    private boolean error;
    
    /**
     * 错误信息
     */
    @Schema(description = "错误信息")
    private String errorMessage;
} 