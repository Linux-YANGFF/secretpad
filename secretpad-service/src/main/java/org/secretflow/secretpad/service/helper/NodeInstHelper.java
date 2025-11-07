package org.secretflow.secretpad.service.helper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.secretflow.secretpad.persistence.entity.InstDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.repository.CommonProjectApprovalConfigRepository;
import org.secretflow.secretpad.persistence.repository.InstRepository;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.entity.CommonProjectApprovalConfigDO;
import org.secretflow.secretpad.service.constant.PrivacyComputingConstants;
import org.secretflow.secretpad.service.model.privacy.info.CommonNodeInstInfo;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Node and institution helper for querying and converting node information
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NodeInstHelper {
    
    private final NodeRepository nodeRepository;
    private final InstRepository instRepository;
    private final CommonProjectApprovalConfigRepository commonProjectApprovalConfigRepository;
    
    /**
     * Query node map by node IDs
     *
     * @param nodeIds collection of node IDs
     * @return map of node ID to NodeDO
     */
    public Map<String, NodeDO> queryNodeMap(Collection<String> nodeIds) {
        if (nodeIds == null || nodeIds.isEmpty()) {
            return new HashMap<>();
        }
        
        List<NodeDO> nodes = nodeRepository.findByNodeIdIn(nodeIds);
        return nodes.stream()
            .collect(Collectors.toMap(NodeDO::getNodeId, node -> node, (old, newVal) -> newVal));
    }
    
    /**
     * Query institution map by institution IDs
     *
     * @param instIds collection of institution IDs
     * @return map of institution ID to InstDO
     */
    public Map<String, InstDO> queryInstMap(Collection<String> instIds) {
        if (instIds == null || instIds.isEmpty()) {
            return new HashMap<>();
        }
        
        List<InstDO> insts = instRepository.findByInstIdIn(new ArrayList<>(instIds));
        return insts.stream()
            .collect(Collectors.toMap(InstDO::getInstId, inst -> inst, (old, newVal) -> newVal));
    }
    
    /**
     * Convert node IDs to node names
     *
     * @param nodeIds list of node IDs
     * @param nodeMap node map (can be null, will query if needed)
     * @return list of node names
     */
    public List<String> convertNodeIdsToNames(List<String> nodeIds, Map<String, NodeDO> nodeMap) {
        if (nodeIds == null || nodeIds.isEmpty()) {
            return new ArrayList<>();
        }
        
        // Query node map if not provided
        if (nodeMap == null || nodeMap.isEmpty()) {
            nodeMap = queryNodeMap(nodeIds);
        }
        
        final Map<String, NodeDO> finalNodeMap = nodeMap;
        return nodeIds.stream()
            .map(nodeId -> {
                NodeDO node = finalNodeMap.get(nodeId);
                return node != null ? node.getName() : nodeId;
            })
            .collect(Collectors.toList());
    }
    
    /**
     * Resolve initiator name from job ID
     * Returns "Center Node" for kuscia-system, otherwise returns edge node name
     *
     * @param jobId job identifier
     * @param nodeMap node map (can be null, will query if needed)
     * @return initiator name or empty string if not found
     */
    public String resolveInitiatorName(String jobId, Map<String, NodeDO> nodeMap) {
        if (StringUtils.isBlank(jobId)) {
            return PrivacyComputingConstants.EMPTY_STRING;
        }
        
        try {
            // Query approval config to get initiator node ID
            List<CommonProjectApprovalConfigDO> approvalConfigs = 
                commonProjectApprovalConfigRepository.findByJobId(jobId);
            
            if (approvalConfigs.isEmpty()) {
                return PrivacyComputingConstants.EMPTY_STRING;
            }
            
            String initiatorNodeId = approvalConfigs.get(0).getInitiator();
            if (StringUtils.isBlank(initiatorNodeId)) {
                return PrivacyComputingConstants.EMPTY_STRING;
            }
            
            // Check if it's center node
            if (PrivacyComputingConstants.CENTER_NODE_ID.equals(initiatorNodeId)) {
                return PrivacyComputingConstants.CENTER_NODE_NAME;
            }
            
            // Try to get from provided node map first
            if (nodeMap != null && nodeMap.containsKey(initiatorNodeId)) {
                NodeDO node = nodeMap.get(initiatorNodeId);
                if (node != null) {
                    return node.getName();
                }
            }
            
            // Query separately if not found in map
            NodeDO node = nodeRepository.findByNodeId(initiatorNodeId);
            if (node != null) {
                return node.getName();
            } else {
                log.warn("未找到发起方节点信息: jobId={}, nodeId={}", jobId, initiatorNodeId);
                return initiatorNodeId; // Fallback to node ID
            }
        } catch (Exception e) {
            log.error("解析发起方名称失败: jobId={}, error={}", jobId, e.getMessage(), e);
            return PrivacyComputingConstants.EMPTY_STRING;
        }
    }
    
    /**
     * Build common node and institution information from node IDs
     *
     * @param nodeIds list of node IDs
     * @param initiatorNodeId the initiator node ID
     * @return common node and institution information
     */
    public CommonNodeInstInfo buildCommonNodeInstInfo(List<String> nodeIds, String initiatorNodeId) {
        CommonNodeInstInfo.CommonNodeInstInfoBuilder builder = CommonNodeInstInfo.builder();
        
        if (nodeIds == null || nodeIds.isEmpty()) {
            return builder.build();
        }
        
        try {
            // Query node information
            Map<String, NodeDO> nodeMap = queryNodeMap(nodeIds);
            
            // Collect institution IDs from nodes
            Set<String> instIds = nodeMap.values().stream()
                .map(NodeDO::getInstId)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());
            
            // Query institution information
            Map<String, InstDO> instMap = queryInstMap(instIds);
            
            // Build node VOs
            List<Map<String, Object>> nodeVOs = nodeIds.stream()
                .map(nodeId -> {
                    NodeDO node = nodeMap.get(nodeId);
                    if (node != null) {
                        Map<String, Object> nodeVO = new HashMap<>();
                        nodeVO.put(PrivacyComputingConstants.NODE_ID_FIELD, node.getNodeId());
                        nodeVO.put(PrivacyComputingConstants.NODE_NAME_FIELD, node.getName());
                        nodeVO.put(PrivacyComputingConstants.INST_ID_FIELD, node.getInstId());
                        return nodeVO;
                    }
                    return null;
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
            
            // Build institution VOs
            List<Map<String, Object>> instVOs = instMap.values().stream()
                .map(inst -> {
                    Map<String, Object> instVO = new HashMap<>();
                    instVO.put(PrivacyComputingConstants.INST_ID_FIELD, inst.getInstId());
                    instVO.put(PrivacyComputingConstants.INST_NAME_FIELD, inst.getName());
                    return instVO;
                })
                .collect(Collectors.toList());
            
            // Set initiator information
            String initiatorName = PrivacyComputingConstants.EMPTY_STRING;
            if (StringUtils.isNotBlank(initiatorNodeId)) {
                NodeDO initiatorNode = nodeMap.get(initiatorNodeId);
                if (initiatorNode != null) {
                    // For PSI, use institution name as initiator name
                    String instId = initiatorNode.getInstId();
                    InstDO initiatorInst = instMap.get(instId);
                    if (initiatorInst != null) {
                        initiatorName = initiatorInst.getName();
                    } else {
                        initiatorName = initiatorNode.getName();
                    }
                }
            }
            
            return builder
                .nodeVOs(nodeVOs)
                .instVOs(instVOs)
                .initiatorNodeId(initiatorNodeId)
                .initiatorName(initiatorName)
                .build();
                
        } catch (Exception e) {
            log.error("Failed to build common node inst info from nodeIds: {}, error: {}", 
                nodeIds, e.getMessage(), e);
            return builder.build();
        }
    }
}

