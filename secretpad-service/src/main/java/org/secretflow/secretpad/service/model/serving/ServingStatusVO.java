package org.secretflow.secretpad.service.model.serving;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 服务状态视图对象
 * 
 * @author yangfangfan
 * @date 2025/04/18
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServingStatusVO {
    
    /**
     * 服务ID
     */
    private String servingId;
    
    /**
     * 服务状态
     */
    private String state;
    
    /**
     * 是否可用
     */
    private boolean available;
    
    /**
     * 创建时间
     */
    private String createTime;
    
    /**
     * 参与方状态列表
     */
    private List<PartyStatus> partyStatuses;
    
    /**
     * 参与方状态
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PartyStatus {
        /**
         * 参与方节点ID
         */
        private String nodeId;
        
        /**
         * 参与方状态
         */
        private String state;
        
        /**
         * 参与方名称
         */
        private String nodeName;
        
        /**
         * 端点列表
         */
        private Map<String, String> endpoints;
    }
} 