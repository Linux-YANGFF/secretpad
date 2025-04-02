package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;

/**
 * PSI任务列表响应对象
 * 
 * @author yangfangfan
 * @date 2025/03/26
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PsiJobListVO {
    private List<PsiJobItemVO> psiJobs;
    private long total; // 添加总数字段，用于前端分页
    
    /**
     * PSI任务项
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PsiJobItemVO {
        // 基本信息
        private String jobId;
        private String jobName;
        private String description;
        
        // 状态和时间信息
        private String status;
        private String createTime;
        private String startTime;
        private String finishedTime;
        
        // 投票ID
        private String voteId;

        private String nodeDef;
        
        // 参与方信息
        private List<InstVO> insts;
        private List<NodeVO> nodes;
        
        // 接收方授权列表
        private List<String> receiverParties;
        
        // 新增字段
        private Set<PartyVoteInfoVO> partyVoteInfos;  // 投票信息
        private String initiator;                    // 发起方ID
        private String initiatorName;                // 发起方名称
        private String error;                        // 错误信息
        private String domainDataId;                 // 域数据ID
        private String initiatorDatatableName;        // 发起方数据表名称
        private String partnerDatatableName;          // 参与方数据表名称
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
    
    // 添加PartyVoteInfoVO类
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