package org.secretflow.secretpad.service.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 节点特定过滤工具类
 */
@Component
@RequiredArgsConstructor
public class NodeSpecificFilterUtils {
    private static final Logger LOGGER = LoggerFactory.getLogger(NodeSpecificFilterUtils.class);
    
    private final ObjectMapper objectMapper;
    
    /**
     * 判断实体是否被指定节点删除
     * @param deletedByNodesJson 删除节点JSON数组
     * @param nodeId 节点ID
     * @return 是否被指定节点删除
     */
    public boolean isDeletedByNode(String deletedByNodesJson, String nodeId) {
        try {
            if (StringUtils.isBlank(deletedByNodesJson) || "[]".equals(deletedByNodesJson)) {
                return false;
            }
            
            List<String> deletedNodes = objectMapper.readValue(deletedByNodesJson,
                objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
                
            return deletedNodes.contains(nodeId);
        } catch (JsonProcessingException e) {
            LOGGER.error("解析删除节点列表失败: {}", deletedByNodesJson, e);
            return false;
        }
    }
    
    /**
     * 添加节点到删除列表
     * @param deletedByNodesJson 现有删除节点JSON数组
     * @param nodeId 要添加的节点ID
     * @return 更新后的删除节点JSON数组
     */
    public String addNodeToDeletedList(String deletedByNodesJson, String nodeId) {
        try {
            List<String> deletedNodes;
            
            if (StringUtils.isBlank(deletedByNodesJson) || "[]".equals(deletedByNodesJson)) {
                deletedNodes = new ArrayList<>();
            } else {
                deletedNodes = objectMapper.readValue(deletedByNodesJson, 
                    objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
            }
            
            if (!deletedNodes.contains(nodeId)) {
                deletedNodes.add(nodeId);
            }
            
            return objectMapper.writeValueAsString(deletedNodes);
        } catch (JsonProcessingException e) {
            LOGGER.error("更新删除节点列表失败", e);
            throw new RuntimeException("更新删除节点列表失败", e);
        }
    }
    
    /**
     * 构建SQL过滤条件，排除被指定节点删除的记录
     * @param nodeId 节点ID
     * @return SQL条件表达式
     */
    public String buildNotDeletedByNodeCondition(String nodeId) {
        return "(deleted_by_nodes = '[]' OR JSON_SEARCH(deleted_by_nodes, 'one', '" + nodeId + "') IS NULL)";
    }
} 