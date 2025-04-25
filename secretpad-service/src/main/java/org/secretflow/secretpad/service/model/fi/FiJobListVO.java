package org.secretflow.secretpad.service.model.fi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;
import java.util.Map;

/**
 * 联合预测任务列表响应对象
 * 
 * @author yangfangfan
 * @date 2025/04/25
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FiJobListVO {
    private List<FiJobItemVO> fiJobs;
    private long total; // 总数字段，用于前端分页
    
    /**
     * 联合预测任务项
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FiJobItemVO {
        // 基本信息
        private String jobId;
        private String jobName;
        private String description;
        
        // 状态和时间信息
        private String status;
        private String createTime;
        private String startTime;
        private String finishedTime;
        
        // 错误信息
        private String error;
        
        // 参与方信息
        private List<InstVO> insts;
        private List<NodeVO> nodes;
        
        // 接收方授权列表
        private List<String> receiverParties;
        
        // 投票信息
        private Set<PartyVoteInfoVO> partyVoteInfos;
        
        // 发起方相关信息
        private String initiator;                    // 发起方ID
        private String partner;                      // 参与方ID
        private String initiatorDatatableName;       // 发起方数据表名称
        private String partnerDatatableName;         // 参与方数据表名称
        
        // FiJobConfigDO中的信息
        private String sourceProjectId;              // 模型来源项目ID
        private String sourceProjectName;            // 模型来源项目名称
        private String modelId;                      // 模型ID
        private String initiatorTableId;             // 发起方预测数据集ID
        private String partnerTableId;               // 参与方预测数据集ID
        private String resultColumns;                // 预测结果列名配置
        private String initiatorKeyColumns;          // 发起方键列配置
        private String partnerKeyColumns;            // 参与方键列配置
        private String partyConfig;                  // 参与方配置
        
        // 模型信息
        private String modelName;                    // 模型名称
        private Integer modelStats;                  // 模型状态
        
        // 服务信息
        private String servingId;                    // 服务ID
        private String servingInputConfig;           // 服务输入配置
        private String projectId;                    // 项目ID
        private String domainDataId;                 // 下载数据源ID
        private List<Map<String, String>> partyEndpoints; // 服务端点信息
    }
    
    /**
     * 机构信息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InstVO {
        private String instId;
        private String instName;
    }
    
    /**
     * 节点信息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NodeVO {
        private String nodeId;
        private String nodeName;
        private String nodeType;
        private List<Object> datatables;
    }
    
    /**
     * 参与方投票信息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PartyVoteInfoVO {
        private String partyId;
        private String partyName;
        private String action;
        private String reason;
    }
} 