package org.secretflow.secretpad.service.util;

import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.errorcode.GraphErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.manager.integration.node.AbstractNodeManager;
import org.secretflow.secretpad.manager.integration.noderoute.AbstractNodeRouteManager;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.repository.NodeRepository;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 节点和路由验证工具类
 * 用于验证节点和节点间路由的可用性
 *
 * @author yangfangfan
 * @date 2025/04/21
 */
@Component
public class NodeRouteValidationUtils {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(NodeRouteValidationUtils.class);
    
    @Autowired
    private NodeRepository nodeRepository;
    
    @Autowired
    private AbstractNodeManager nodeManager;
    
    @Autowired
    private AbstractNodeRouteManager nodeRouteManager;
    
    @Value("${secretpad.platform-type:EDGE}")
    private String platformType;
    
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    /**
     * 验证节点和路由健康状态
     * 
     * @param initiatorNodeId 发起方节点ID
     * @param partnerNodeId 参与方节点ID
     * @throws SecretpadException 如果节点不存在或路由不可用
     */
    public void verifyNodeAndRouteHealthy(final String initiatorNodeId, final String partnerNodeId) {
        // 创建参与方集合
        final Set<String> parties = new HashSet<>();
        parties.add(initiatorNodeId);
        parties.add(partnerNodeId);
        
        // 如果是自治模式
        if (PlatformTypeEnum.AUTONOMY.name().equals(platformType)) {
            verifyNodesInAutonomyMode(parties);
            return;
        }
        
        // 中心化模式下的检查
        verifyNodesInCentralizedMode(initiatorNodeId, partnerNodeId, parties);
    }
    
    /**
     * 验证自治模式下的节点和路由
     */
    private void verifyNodesInAutonomyMode(final Set<String> parties) {
        // 单边任务不需要检查
        if (parties.size() == 1) {
            return;
        }
        
        // 获取当前机构的节点ID列表
        final Set<String> instNodeIds = nodeRepository.findByInstId(UserContext.getUser().getOwnerId())
                .stream()
                .map(NodeDO::getNodeId)
                .collect(Collectors.toSet());

        // 保留同时存在于parties和instNodeIds中的节点
        instNodeIds.retainAll(parties);
        
        // 获取自治节点路由信息
        final Map<String, List<AutonomyNodeRouteUtil.AutonomySourceNodeRouteInfo>> autonomySelfDstNodeRouteInfoMap = 
                AutonomyNodeRouteUtil.getAutonomySelfDstNodeRouteInfoMap();
        
        // 过滤出当前机构的节点路由信息
        final Map<String, List<AutonomyNodeRouteUtil.AutonomySourceNodeRouteInfo>> filterAutonomySelfDstNodeRouteInfoMap = 
                autonomySelfDstNodeRouteInfoMap.entrySet().stream()
                .filter(entry -> instNodeIds.contains(entry.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        
        // 检查每个参与方的路由
        for (final String party : parties) {
            if (!filterAutonomySelfDstNodeRouteInfoMap.containsKey(party)) {
                boolean routeFound = false;
                
                // 检查是否存在从该节点到其他节点的路由
                for (final Map.Entry<String, List<AutonomyNodeRouteUtil.AutonomySourceNodeRouteInfo>> entry : 
                        filterAutonomySelfDstNodeRouteInfoMap.entrySet()) {
                    
                    final Optional<AutonomyNodeRouteUtil.AutonomySourceNodeRouteInfo> nodeRouteInfoOptional = 
                            entry.getValue().stream()
                            .filter(e -> StringUtils.equals(e.getSourceNodeId(), party))
                            .findAny();
                    
                    if (nodeRouteInfoOptional.isPresent()) {
                        routeFound = true;
                        
                        // 检查路由是否可用
                        if (!nodeRouteInfoOptional.get().isSourceToDstIsAvailable()) {
                            throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_ROUTE_NOT_EXISTS, 
                                    party + "->" + entry.getKey());
                        }
                        break;
                    }
                }
                
                if (!routeFound) {
                    throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_ROUTE_NOT_EXISTS, 
                            party + "-> " + parties);
                }
            }
        }
    }
    
    /**
     * 验证中心化模式下的节点和路由
     */
    private void verifyNodesInCentralizedMode(final String initiatorNodeId, final String partnerNodeId, 
                                            final Set<String> parties) {
        // 检查每个节点是否可用
        parties.forEach(node -> {
            if (!nodeManager.checkNodeReady(node)) {
                final NodeDO nodeDO = nodeRepository.findByNodeId(node);
                final String nodeName = nodeDO != null ? nodeDO.getName() : node;
                throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_NOT_EXISTS, nodeName);
            }
        });
        
        // 如果是同一个节点，无需检查路由
        if (initiatorNodeId.equals(partnerNodeId)) {
            return;
        }
        
        // 检查发起方到参与方的路由
        if (!nodeRouteManager.checkNodeRouteReady(initiatorNodeId, partnerNodeId, localNodeId)) {
            throwNodeRouteNotExistsException(initiatorNodeId, partnerNodeId);
        }
        
        // 检查参与方到发起方的路由
        if (!nodeRouteManager.checkNodeRouteReady(partnerNodeId, initiatorNodeId, localNodeId)) {
            throwNodeRouteNotExistsException(partnerNodeId, initiatorNodeId);
        }
    }
    
    /**
     * 抛出节点路由不存在异常
     */
    private void throwNodeRouteNotExistsException(String sourceNodeId, String targetNodeId) {
        final NodeDO sourceNodeDO = nodeRepository.findByNodeId(sourceNodeId);
        final NodeDO targetNodeDO = nodeRepository.findByNodeId(targetNodeId);
        
        final String sourceName = sourceNodeDO != null ? sourceNodeDO.getName() : sourceNodeId;
        final String targetName = targetNodeDO != null ? targetNodeDO.getName() : targetNodeId;
        
        throw SecretpadException.of(GraphErrorCode.GRAPH_NODE_ROUTE_NOT_EXISTS, 
                sourceName + "->" + targetName);
    }
}
