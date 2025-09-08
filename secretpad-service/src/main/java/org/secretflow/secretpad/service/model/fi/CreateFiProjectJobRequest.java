package org.secretflow.secretpad.service.model.fi;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.Valid;
import java.util.List;
import org.secretflow.secretpad.service.model.serving.ResourceVO;

/**
 * 创建联合预测任务请求
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateFiProjectJobRequest {
    
    /**
     * 项目ID
     */
    @NotBlank(message = "项目ID不能为空")
    @Schema(description = "项目ID")
    private String projectId;

    /**
     * 任务创建者ID
     */
    @NotBlank(message = "任务创建者ID不能为空")
    @Schema(description = "任务创建者ID")
    private String ownerId;
    
    /**
     * 任务名称
     */
    @NotBlank(message = "任务名称不能为空")
    @Schema(description = "任务名称")
    private String name;
    
    /**
     * 任务描述
     */
    @Schema(description = "任务描述")
    private String description;
    
    /**
     * 参与方配置信息
     */
    @NotNull(message = "参与方配置不能为空")
    @Schema(description = "参与方配置信息，包含节点ID、表ID、角色和键列")
    private List<Party> parties;
    
    /**
     * 发起方模型
     */
    @NotBlank(message = "发起方模型不能为空")
    @Schema(description = "发起方模型")
    private String initiatorModel;
    
    /**
     * 模型来源项目ID
     */
    @NotBlank(message = "模型来源项目ID不能为空")
    @Schema(description = "模型来源项目ID")
    private String sourceProjectId;
    
    /**
     * 模型ID
     */
    @NotBlank(message = "模型ID不能为空")
    @Schema(description = "模型ID")
    private String modelId;
    
    // /**
    //  * 发起方键列
    //  */
    // @NotNull(message = "发起方键列不能为空")
    // @Schema(description = "发起方键列")
    // private List<String> initiatorKeyColumns;
    
    // /**
    //  * 参与方键列
    //  */
    // @NotNull(message = "参与方键列不能为空")
    // @Schema(description = "参与方键列")
    // private List<String> partnerKeyColumns;
    
    /**
     * 接收方列表
     */
    @NotNull(message = "接收方列表不能为空")
    @Schema(description = "接收方列表")
    private List<String> receiverParties;
    
    /**
     * 预测结果列名配置
     */
    @NotBlank(message = "预测结果列名配置不能为空")
    @Schema(description = "预测结果列名配置")
    private String resultColumns;
    
    /**
     * 模板ID（可选）
     */
    @Schema(description = "模板ID（可选）")
    private Long templateId;

    /**
     * 参与方配置
     */
    @Schema(description = "参与方配置")
    private List<PartyConfig> partyConfigs;

    /**
     * 参与方信息类
     */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Party {
        /**
         * 参与方角色
         */
        @NotBlank(message = "参与方角色不能为空")
        @Schema(description = "参与方角色，如initiator或partner")
        private String role;

        /**
         * 节点ID
         */
        @NotBlank(message = "节点ID不能为空")
        @Schema(description = "节点ID")
        private String nodeId;

        /**
         * 表ID
         */
        @NotBlank(message = "表ID不能为空")
        @Schema(description = "表ID")
        private String tableId;

        /**
         * 键列列表
         */
        @NotNull(message = "键列不能为空")
        @Schema(description = "键列列表")
        private List<String> keyColumns;
    }

    /**
     * 参与方配置类
     */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PartyConfig {
        /**
         * 特征列表
         */
        private List<Feature> features;

        /**
         * 节点ID
         */
        @NotBlank(message = "节点ID不能为空")
        private String nodeId;

        /**
         * 连接ID字段
         */
        @NotBlank(message = "连接ID字段不能为空")
        private String joinId;

        /**
         * 资源配置
         */
        private @Valid List<ResourceVO> resources;

        /**
         * 特征配置类
         */
        @Getter
        @Setter
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static class Feature {
            /**
             * 离线特征名
             */
            private String offlineName;

            /**
             * 在线特征名
             */
            private String onlineName;
        }
    }
}
