package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.converter.SqliteLocalDateTimeConverter;
import org.springframework.context.ApplicationEvent;

import java.io.Serializable;
import java.io.Serial;
import java.util.List;
import java.util.ArrayList;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;

/**
 * 联合预测(FI)项目任务实体类
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Entity
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "fi_project_job")
@ToString
public class FiProjectJobDO extends BaseAggregationRoot<FiProjectJobDO> {

    @EmbeddedId
    private UPK upk;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;
    
    @Column(name = "name", nullable = false)
    private String name;
    
    @Column(name = "description")
    private String description;
    
    @Column(name = "status", nullable = false)
    private String status;
    
    /**
     * 参与方信息JSON，包含nodeId、tableId、keyColumns等信息
     */
    @Column(name = "parties", columnDefinition = "TEXT")
    private String parties;
    
    /**
     * 参与方配置JSON，包含nodeId、features、joinId、resources等信息
     */
    @Column(name = "party_configs", columnDefinition = "TEXT")
    private String partyConfigs;
    
    /**
     * 接收方列表
     */
    @Column(name = "receiver_parties")
    private String receiverParties;
    
    /**
     * 源项目ID
     */
    @Column(name = "source_project_id")
    private String sourceProjectId;

    @Column(name = "rerun_flag")
    private Integer rerunFlag;
    
    /**
     * 模型ID
     */
    @Column(name = "model_id")
    private String modelId;
    
    /**
     * 结果列配置
     */
    @Column(name = "result_columns")
    private String resultColumns;
    
    @Column(name = "err_msg")
    private String errMsg;
    
    @Column(name = "start_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;
    
    @Column(name = "finished_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime finishedTime;
    
    /**
     * 检查 PSI 阶段是否完成
     * 专门给 JobManager 使用，判断 PSI 阶段是否已结束（无论成功或失败）
     * 
     * @return true 如果 PSI 阶段已完成（FI_PSI_COMPLETED 或任何终态）
     */
    public boolean isPsiStageFinished() {
        return CommonJobStatusEnum.FI_PSI_COMPLETED.name().equals(this.status) || isTerminalState();
    }
    
    /**
     * 检查任务是否真正完成
     * 最严格的判断：必须是终态 AND 有 finishedTime
     * 
     * @return true 如果任务确实已完成（终态 + finishedTime 不为空）
     */
    public boolean isFinished() {
        return isTerminalState() && this.finishedTime != null;
    }
    
    /**
     * 检查状态是否为终态
     * 
     * @return true 如果状态为 SUCCEED, FAILED, STOPPED, CANCELED
     */
    public boolean isTerminalState() {
        return CommonJobStatusEnum.SUCCEED.name().equals(this.status) ||
               CommonJobStatusEnum.FAILED.name().equals(this.status) ||
               CommonJobStatusEnum.STOPPED.name().equals(this.status) ||
               CommonJobStatusEnum.CANCELED.name().equals(this.status);
    }

    @Override
    public String getNodeId() {
        return getInitiatorNodeIdFromParties();
    }

    @Override
    public List<String> getNodeIds() {
        return getNodeIdsFromParties();
    }
    
    /**
     * 获取任务ID
     */
    public String getJobId() {
        return upk != null ? upk.getJobId() : null;
    }
    
    /**
     * 获取项目ID
     */
    public String getProjectId() {
        return upk != null ? upk.getProjectId() : null;
    }
    
    /**
     * 获取任务描述
     */
    public String getDesc() {
        return this.description;
    }

    /**
     * Get all node IDs from parties JSON
     * @return list of node IDs
     */
    public List<String> getNodeIdsFromParties() {
        List<String> nodeIds = new ArrayList<>();
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                List<Map<String, Object>> partiesList = mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
                for (Map<String, Object> party : partiesList) {
                    String nodeId = (String) party.get("nodeId");
                    if (nodeId != null) {
                        nodeIds.add(nodeId);
                    }
                }
            } catch (Exception e) {
                // Log error and return empty list
            }
        }
        return nodeIds;
    }

    /**
     * Get initiator node ID from parties JSON based on role field
     * CRITICAL FIX: Must check role field, not just take first element
     * 
     * @return initiator node ID or null if not found
     */
    public String getInitiatorNodeIdFromParties() {
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                List<Map<String, Object>> partiesList = mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
                
                // CRITICAL: Find party with role="initiator"
                for (Map<String, Object> party : partiesList) {
                    String role = (String) party.get("role");
                    if ("initiator".equals(role)) {
                        return (String) party.get("nodeId");
                    }
                }
                
                // Fallback: if no role field, take first party (backward compatibility)
                if (!partiesList.isEmpty()) {
                    return (String) partiesList.get(0).get("nodeId");
                }
            } catch (Exception e) {
                // Log error and return null
            }
        }
        return null;
    }

    /**
     * Get partner node ID from parties JSON based on role field
     * CRITICAL FIX: Must check role field, not just take second element
     * 
     * @return partner node ID or null if not found
     */
    public String getPartnerNodeIdFromParties() {
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                List<Map<String, Object>> partiesList = mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
                
                // CRITICAL: Find party with role="partner"
                for (Map<String, Object> party : partiesList) {
                    String role = (String) party.get("role");
                    if ("partner".equals(role)) {
                        return (String) party.get("nodeId");
                    }
                }
                
                // Fallback: if no role field, take second party (backward compatibility)
                if (partiesList.size() > 1) {
                    return (String) partiesList.get(1).get("nodeId");
                }
            } catch (Exception e) {
                // Log error and return null
            }
        }
        return null;
    }

    /**
     * Get initiator key columns from parties JSON
     * @return initiator key columns or null if not found
     */
    @SuppressWarnings("unchecked")
    public List<String> getInitiatorKeyColumnsFromParties() {
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                List<Map<String, Object>> partiesList = mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
                if (!partiesList.isEmpty()) {
                    Object keyColumns = partiesList.get(0).get("keyColumns");
                    if (keyColumns instanceof List) {
                        return (List<String>) keyColumns;
                    }
                }
            } catch (Exception e) {
                // Log error and return null
            }
        }
        return null;
    }

    /**
     * Get partner key columns from parties JSON
     * @return partner key columns or null if not found
     */
    @SuppressWarnings("unchecked")
    public List<String> getPartnerKeyColumnsFromParties() {
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                List<Map<String, Object>> partiesList = mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
                if (partiesList.size() > 1) {
                    Object keyColumns = partiesList.get(1).get("keyColumns");
                    if (keyColumns instanceof List) {
                        return (List<String>) keyColumns;
                    }
                }
            } catch (Exception e) {
                // Log error and return null
            }
        }
        return null;
    }

    /**
     * Parse receiver party IDs from receiverParties JSON array string
     * Supports JSON array format like ["node1", "node2"] and comma-separated format
     * 
     * @return list of receiver party node IDs
     */
    public List<String> getReceiverPartyIds() {
        List<String> receiverPartyIds = new ArrayList<>();
        
        if (receiverParties == null || receiverParties.trim().isEmpty()) {
            return receiverPartyIds;
        }
        
        try {
            // Try to parse as JSON array first
            ObjectMapper mapper = new ObjectMapper();
            receiverPartyIds = mapper.readValue(receiverParties, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            // If JSON parsing fails, try comma-separated format
            try {
                String[] parts = receiverParties.split(",");
                for (String part : parts) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        receiverPartyIds.add(trimmed);
                    }
                }
            } catch (Exception ex) {
                // Return empty list if both parsing methods fail
            }
        }
        
        return receiverPartyIds;
    }
    
    /**
     * Get first receiver party ID as initiator
     * 
     * @return first receiver party node ID or null if not found
     */
    public String getFirstReceiverPartyId() {
        List<String> receiverPartyIds = getReceiverPartyIds();
        return receiverPartyIds.isEmpty() ? null : receiverPartyIds.get(0);
    }

    /**
     * Get initiator table ID from parties JSON
     * @return initiator table ID or null if not found
     */
    public String getInitiatorTableIdFromParties() {
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                List<Map<String, Object>> partiesList = mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
                if (!partiesList.isEmpty()) {
                    return (String) partiesList.get(0).get("tableId");
                }
            } catch (Exception e) {
                // Log error and return null
            }
        }
        return null;
    }

    /**
     * Get partner table ID from parties JSON
     * @return partner table ID or null if not found
     */
    public String getPartnerTableIdFromParties() {
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                List<Map<String, Object>> partiesList = mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
                if (partiesList.size() > 1) {
                    return (String) partiesList.get(1).get("tableId");
                }
            } catch (Exception e) {
                // Log error and return null
            }
        }
        return null;
    }

    /**
     * Get all table IDs from parties JSON
     * @return list of table IDs
     */
    public List<String> getTableIdsFromParties() {
        List<String> tableIds = new ArrayList<>();
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                List<Map<String, Object>> partiesList = mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
                for (Map<String, Object> party : partiesList) {
                    String tableId = (String) party.get("tableId");
                    if (tableId != null) {
                        tableIds.add(tableId);
                    }
                }
            } catch (Exception e) {
                // Log error and return empty list
            }
        }
        return tableIds;
    }

    /**
     * Parse parties JSON to list of maps
     * @return list of party maps or empty list if parsing fails
     */
    public List<Map<String, Object>> parsePartiesJson() {
        if (parties != null && !parties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                return mapper.readValue(parties, new TypeReference<List<Map<String, Object>>>() {});
            } catch (Exception e) {
                // Log error and return empty list
            }
        }
        return new ArrayList<>();
    }
    
    /**
     * Parse receiverParties JSON to list of strings
     * @return list of receiver party node IDs or empty list if parsing fails
     */
    public List<String> parseReceiverParties() {
        if (receiverParties != null && !receiverParties.trim().isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                return mapper.readValue(receiverParties, new TypeReference<List<String>>() {});
            } catch (Exception e) {
                // Log error and return empty list
            }
        }
        return new ArrayList<>();
    }
    
    /**
     * Check if a node is in receiver parties
     * @param nodeId the node ID to check
     * @return true if the node is in receiver parties, false otherwise
     */
    public boolean isNodeInReceiverParties(String nodeId) {
        if (nodeId == null) {
            return false;
        }
        return parseReceiverParties().contains(nodeId);
    }


    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @EqualsAndHashCode
    @Embeddable
    @ToString
    public static class UPK implements Serializable {
        @Serial
        private static final long serialVersionUID = 291568296509217012L;

        @Column(name = "job_id", nullable = false)
        private String jobId;

        @Column(name = "project_id", nullable = false)
        private String projectId;
        
    }

    /**
     * 联合预测任务状态变更事件
     */
    public static class StatusChangeEvent extends ApplicationEvent implements JobStatusChangeEvent {
        private final String fromStatus;
        private final String toStatus;
        private final String errMsg;
        
        public StatusChangeEvent(FiProjectJobDO source, String fromStatus, String toStatus, String errMsg) {
            super(source);
            this.fromStatus = fromStatus;
            this.toStatus = toStatus;
            this.errMsg = errMsg;
        }
        
        @Override
        public FiProjectJobDO getSource() {
            return (FiProjectJobDO) super.getSource();
        }
        
        @Override
        public String getJobId() {
            return getSource().getUpk().getJobId();
        }
        
        @Override
        public String getProjectId() {
            return getSource().getUpk().getProjectId();
        }
        
        @Override
        public String getJobName() {
            return getSource().getName();
        }
        
        @Override
        public String getJobType() {
            return "FI";
        }
        
        @Override
        public String getFromStatus() {
            return fromStatus;
        }
        
        @Override
        public String getToStatus() {
            return toStatus;
        }
        
        @Override
        public String getErrMsg() {
            return errMsg;
        }
    }
}