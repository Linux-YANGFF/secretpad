package org.secretflow.secretpad.service.helper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.secretflow.secretpad.manager.integration.datatable.AbstractDatatableManager;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.persistence.entity.InstDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.service.constant.PrivacyComputingConstants;
import org.secretflow.secretpad.service.model.privacy.info.PartiesInfo;
import org.secretflow.secretpad.service.EnvService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

import static org.secretflow.secretpad.service.constant.PrivacyComputingConstants.*;

/**
 * Parties information builder for constructing party configuration
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PartiesInfoBuilder {
    
    private final ObjectMapper objectMapper;
    private final NodeInstHelper nodeInstHelper;
    private final AbstractDatatableManager datatableManager;
    private final EnvService envService;
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    /**
     * Build parties information from JSON string for both PSI and FI tasks
     *
     * @param partiesJson JSON string containing parties configuration
     * @param jobId job identifier for logging
     * @param taskType task type (PSI or FI) for logging
     * @return parties information with node and datatable details
     */
    public PartiesInfo buildPartiesInfo(String partiesJson, String jobId, String taskType) {
        PartiesInfo.PartiesInfoBuilder builder = PartiesInfo.builder();
        
        if (StringUtils.isBlank(partiesJson)) {
            return builder.build();
        }
        
        try {
            Map<String, Object> partiesMap = parsePartiesJson(partiesJson);
            List<DatatableDTO.NodeDatatableId> nodeDatatableIds = extractNodeDatatableIds(partiesMap);
            
            // Build datatable name mapping
            Map<String, String> datatableNameMap = buildDatatableNameMap(nodeDatatableIds);
            
            // Build node and institution mappings
            List<String> nodeIds = new ArrayList<>(partiesMap.keySet());
            Map<String, NodeDO> nodeMap = nodeInstHelper.queryNodeMap(nodeIds);
            Map<String, InstDO> instMap = buildInstMap(nodeMap.values());
            
            // Build parties list
            List<Map<String, Object>> parties = buildPartiesList(partiesMap, datatableNameMap, nodeMap, instMap);
            
            return builder
                .parties(parties)
                .datatableNameMap(datatableNameMap)
                .build();
                
        } catch (JsonProcessingException e) {
            log.error("Failed to parse {} task parties JSON: jobId={}, error={}", 
                taskType, jobId, e.getMessage(), e);
        } catch (Exception e) {
            log.error("Failed to build {} task parties info: jobId={}, error={}", 
                taskType, jobId, e.getMessage(), e);
        }
        
        return builder.build();
    }
    
    /**
     * Parse parties JSON string to map, supporting both PSI and FI formats
     * PSI format: {"nodeId": "datatableId"}
     * FI format: [{"nodeId": "node1", "tableId": "table1", ...}, ...]
     *
     * @param partiesJson JSON string to parse
     * @return parsed parties map
     * @throws JsonProcessingException if JSON parsing fails
     */
    private Map<String, Object> parsePartiesJson(String partiesJson) throws JsonProcessingException {
        JsonNode jsonNode = objectMapper.readTree(partiesJson);
        
        if (jsonNode.isArray()) {
            // FI format: convert array to map
            Map<String, Object> partiesMap = new HashMap<>();
            for (JsonNode partyNode : jsonNode) {
                if (partyNode.has(NODE_ID_FIELD) && partyNode.has("tableId")) {
                    String nodeId = partyNode.get(NODE_ID_FIELD).asText();
                    String tableId = partyNode.get("tableId").asText();
                    partiesMap.put(nodeId, tableId);
                }
            }
            return partiesMap;
        } else if (jsonNode.isObject()) {
            // PSI format: direct map parsing
            return objectMapper.readValue(partiesJson, new TypeReference<Map<String, Object>>() {});
        } else {
            throw new JsonProcessingException("Invalid parties JSON format: expected array or object") {};
        }
    }
    
    /**
     * Extract node datatable IDs from parties map
     *
     * @param partiesMap parties configuration map
     * @return list of node datatable IDs
     */
    private List<DatatableDTO.NodeDatatableId> extractNodeDatatableIds(Map<String, Object> partiesMap) {
        List<DatatableDTO.NodeDatatableId> nodeDatatableIds = new ArrayList<>();
        
        for (Map.Entry<String, Object> entry : partiesMap.entrySet()) {
            String nodeId = "";
            if (envService.isCenter()) {
                nodeId = entry.getKey();
            } else {
                nodeId = localNodeId;
            }
            Object nodeData = entry.getValue();
            
            if (nodeData instanceof String) {
                // Both PSI and FI formats: {"nodeId": "datatableId/tableId"}
                String datatableId = (String) nodeData;
                nodeDatatableIds.add(DatatableDTO.NodeDatatableId.from(nodeId, datatableId));
            } else if (nodeData instanceof Map) {
                // Legacy FI format: {"nodeId": {"datatables": [...]}}
                extractFiDatatableIds(nodeId, (Map<String, Object>) nodeData, nodeDatatableIds);
            }
        }
        
        return nodeDatatableIds;
    }
    
    /**
     * Extract datatable IDs from FI format node data
     */
    private void extractFiDatatableIds(String nodeId, Map<String, Object> nodeDataMap, 
                                      List<DatatableDTO.NodeDatatableId> nodeDatatableIds) {
        if (nodeDataMap.containsKey(DATATABLES_FIELD) && nodeDataMap.get(DATATABLES_FIELD) instanceof List) {
            List<Map<String, Object>> datatables = (List<Map<String, Object>>) nodeDataMap.get(DATATABLES_FIELD);
            for (Map<String, Object> datatable : datatables) {
                if (datatable.containsKey(DATATABLE_ID_FIELD)) {
                    String datatableId = (String) datatable.get(DATATABLE_ID_FIELD);
                    nodeDatatableIds.add(DatatableDTO.NodeDatatableId.from(nodeId, datatableId));
                }
            }
        }
    }
    
    /**
     * Build datatable name mapping
     */
    private Map<String, String> buildDatatableNameMap(List<DatatableDTO.NodeDatatableId> nodeDatatableIds) {
        if (nodeDatatableIds.isEmpty()) {
            return new HashMap<>();
        }
        return datatableManager.getDatatableNameMap(nodeDatatableIds, (currentNodeId, extra) -> currentNodeId);
    }
    
    /**
     * Build institution mapping from nodes
     */
    private Map<String, InstDO> buildInstMap(Collection<NodeDO> nodes) {
        List<String> instIds = nodes.stream()
            .map(NodeDO::getInstId)
            .filter(Objects::nonNull)
            .collect(Collectors.toList());
        
        if (instIds.isEmpty()) {
            return new HashMap<>();
        }
        
        return nodeInstHelper.queryInstMap(instIds);
    }
    
    /**
     * Build parties list from configuration
     */
    private List<Map<String, Object>> buildPartiesList(Map<String, Object> partiesMap, 
                                                       Map<String, String> datatableNameMap,
                                                       Map<String, NodeDO> nodeMap, 
                                                       Map<String, InstDO> instMap) {
        List<Map<String, Object>> parties = new ArrayList<>();
        
        for (Map.Entry<String, Object> entry : partiesMap.entrySet()) {
            String nodeId = entry.getKey();
            Object nodeData = entry.getValue();
            
            if (nodeData instanceof String) {
                // PSI format processing
                processPsiParty(nodeId, (String) nodeData, datatableNameMap, nodeMap, instMap, parties);
            } else if (nodeData instanceof Map) {
                // FI format processing
                processFiParty(nodeId, (Map<String, Object>) nodeData, datatableNameMap, nodeMap, instMap, parties);
            }
        }
        
        return parties;
    }
    
    /**
     * Process PSI format party data
     */
    private void processPsiParty(String nodeId, String datatableId, Map<String, String> datatableNameMap,
                                Map<String, NodeDO> nodeMap, Map<String, InstDO> instMap, 
                                List<Map<String, Object>> parties) {
        String datatableKey = datatableId;
        String datatableName = datatableNameMap.getOrDefault(datatableKey, datatableId);
        NodeDO node = nodeMap.get(nodeId);
        if (node != null) {
            Map<String, Object> party = createPartyInfo(nodeId, node, datatableId, datatableName, instMap);
            parties.add(party);
        }
    }
    
    /**
     * Process FI format party data
     */
    private void processFiParty(String nodeId, Map<String, Object> nodeDataMap, Map<String, String> datatableNameMap,
                               Map<String, NodeDO> nodeMap, Map<String, InstDO> instMap, 
                               List<Map<String, Object>> parties) {
        if (!nodeDataMap.containsKey(DATATABLES_FIELD) || !(nodeDataMap.get(DATATABLES_FIELD) instanceof List)) {
            return;
        }
        
        List<Map<String, Object>> datatables = (List<Map<String, Object>>) nodeDataMap.get(DATATABLES_FIELD);
        NodeDO node = nodeMap.get(nodeId);
        
        if (node == null) {
            return;
        }
        
        for (Map<String, Object> datatable : datatables) {
            if (datatable.containsKey(DATATABLE_ID_FIELD)) {
                String datatableId = (String) datatable.get(DATATABLE_ID_FIELD);
                String datatableKey = datatableId;
                String datatableName = datatableNameMap.getOrDefault(datatableKey, datatableId);
                
                Map<String, Object> party = createPartyInfo(nodeId, node, datatableId, datatableName, instMap);
                
                // Add FI-specific features and keys information
                addFiSpecificFields(datatable, party);
                
                parties.add(party);
            }
        }
    }
    
    /**
     * Create single party information
     */
    private Map<String, Object> createPartyInfo(String nodeId, NodeDO node, String datatableId, 
                                                String datatableName, Map<String, InstDO> instMap) {
        Map<String, Object> party = new HashMap<>();
        party.put(NODE_ID_FIELD, nodeId);
        party.put(NODE_NAME_FIELD, node.getName());
        party.put(DATATABLE_ID_FIELD, datatableId);
        party.put(DATATABLE_NAME_FIELD, datatableName);
        
        // Add institution information
        if (node.getInstId() != null) {
            InstDO inst = instMap.get(node.getInstId());
            if (inst != null) {
                party.put(INST_ID_FIELD, inst.getInstId());
                party.put(INST_NAME_FIELD, inst.getName());
            }
        }
        
        return party;
    }
    
    /**
     * Add FI-specific fields to party information
     */
    private void addFiSpecificFields(Map<String, Object> datatable, Map<String, Object> party) {
        if (datatable.containsKey(FEATURES_FIELD)) {
            party.put(FEATURES_FIELD, datatable.get(FEATURES_FIELD));
        }
        if (datatable.containsKey(KEYS_FIELD)) {
            party.put(KEYS_FIELD, datatable.get(KEYS_FIELD));
        }
    }
}

