package org.secretflow.secretpad.service.model.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;

/**
 * 消息任务详情响应
 * 
 * @author yangfangfan
 * @date 2025/06/16
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MessageJobDetailVO {
    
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
    
    // 投票信息 (PSI专有)
    private String voteId;
    private String nodeDef;
    
    // 参与方信息
    private List<InstVO> insts;
    private List<NodeVO> nodes;
    
    // 接收方授权列表
    private List<String> receiverParties;
    
    // 投票详情
    private Set<PartyVoteInfoVO> partyVoteInfos;
    
    // 发起方相关信息
    private String initiator;
    private String initiatorName;
    private String partner;
    private String initiatorDatatableName;
    private String partnerDatatableName;
    
    // 领域数据ID
    private String domainDataId;
    
    // FI专有字段
    private String sourceProjectId;
    private String sourceProjectName;
    private String modelId;
    private String initiatorTableId;
    private String partnerTableId;
    private String resultColumns;
    private String initiatorKeyColumns;
    private String partnerKeyColumns;
    private String partyConfig;
    private String modelName;
    private Integer modelStats;
    private String servingId;
    private String servingInputConfig;
    private String projectId;
    private List<PartyEndpointVO> partyEndpoints;
    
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
     * 投票信息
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
    
    /**
     * 服务端点信息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PartyEndpointVO {
        private String endpoints;
        private String nodeId;
    }
} 