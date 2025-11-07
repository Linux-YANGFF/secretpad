package org.secretflow.secretpad.service.helper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Receiver parties parser for parsing and converting receiver parties
 * Supports both JSON array format and comma-separated format
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceiverPartiesParser {
    
    private final ObjectMapper objectMapper;
    private final NodeInstHelper nodeInstHelper;
    
    /**
     * Parse receiver party IDs from string
     * Supports JSON array format (["node1","node2"]) and comma-separated format (node1,node2)
     *
     * @param receiverPartiesStr receiver parties string
     * @param jobId job identifier for logging
     * @return list of node IDs
     */
    public List<String> parseReceiverPartyIds(String receiverPartiesStr, String jobId) {
        List<String> receiverPartyIds = new ArrayList<>();
        
        if (StringUtils.isBlank(receiverPartiesStr)) {
            return receiverPartyIds;
        }
        
        try {
            // Try to parse as JSON array first
            receiverPartyIds = objectMapper.readValue(receiverPartiesStr, new TypeReference<List<String>>() {});
            log.debug("成功解析接收方列表（JSON格式）: jobId={}, count={}", jobId, receiverPartyIds.size());
        } catch (JsonProcessingException e) {
            // JSON parsing failed, try comma-separated format
            log.debug("JSON解析失败，尝试逗号分隔格式: jobId={}, error={}", jobId, e.getMessage());
            try {
                receiverPartyIds = Arrays.asList(receiverPartiesStr.split(","));
                log.debug("成功解析接收方列表（逗号分隔格式）: jobId={}, count={}", jobId, receiverPartyIds.size());
            } catch (Exception ex) {
                log.error("解析接收方列表失败: jobId={}, receiverParties={}, error={}", 
                    jobId, receiverPartiesStr, ex.getMessage(), ex);
                receiverPartyIds = new ArrayList<>();
            }
        } catch (Exception e) {
            log.error("解析接收方列表失败: jobId={}, receiverParties={}, error={}", 
                jobId, receiverPartiesStr, e.getMessage(), e);
            receiverPartyIds = new ArrayList<>();
        }
        
        return receiverPartyIds;
    }
    
    /**
     * Parse and convert receiver parties to node names
     *
     * @param receiverPartiesStr receiver parties string
     * @param jobId job identifier for logging
     * @return list of node names
     */
    public List<String> parseAndConvertToNames(String receiverPartiesStr, String jobId) {
        // Parse node IDs
        List<String> receiverPartyIds = parseReceiverPartyIds(receiverPartiesStr, jobId);
        
        if (receiverPartyIds.isEmpty()) {
            return new ArrayList<>();
        }
        
        try {
            // Query node map
            Map<String, NodeDO> nodeMap = nodeInstHelper.queryNodeMap(receiverPartyIds);
            
            if (nodeMap.isEmpty()) {
                log.warn("未找到接收方节点信息: jobId={}, nodeIds={}", jobId, receiverPartyIds);
                return receiverPartyIds; // Fallback to node IDs
            }
            
            // Convert IDs to names
            return nodeInstHelper.convertNodeIdsToNames(receiverPartyIds, nodeMap);
        } catch (Exception e) {
            log.error("查询接收方节点名称失败: jobId={}, nodeIds={}, error={}", 
                jobId, receiverPartyIds, e.getMessage(), e);
            return receiverPartyIds; // Fallback to node IDs
        }
    }
}

