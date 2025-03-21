package org.secretflow.secretpad.service.model.psi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * PSI任务列表响应对象
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PsiJobListVO {
    private List<PsiJobItemVO> psiJobs;
    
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
        private String name;
        private String description;
        
        // 状态和时间信息
        private String status;
        private String startTime;
        private String finishedTime;
        
        // 投票ID
        private String voteId;
        
        // 参与方信息
        private List<InstVO> insts;
        private List<NodeVO> nodes;
        
        // 接收方授权列表
        private List<String> receiverParties;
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
} 