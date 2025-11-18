package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.persistence.event.JobStatusChangeEvent;
import org.secretflow.secretpad.persistence.model.CommonJobStatusEnum;
import org.secretflow.secretpad.persistence.converter.SqliteLocalDateTimeConverter;
import org.springframework.context.ApplicationEvent;

import java.io.Serializable;
import java.io.Serial;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.type.TypeReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * PSI项目任务实体类
 *
 * @author yangfangfan
 * @date 2025/03/12
 */
@Entity
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Table(name = "psi_project_job")
@ToString
public class PsiProjectJobDO extends BaseAggregationRoot<PsiProjectJobDO> {
    
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    
    @EmbeddedId
    private UPK upk;
    
    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;
    
    @Column(name = "description")
    private String description;
    
    @Column(name = "status", nullable = false)
    private String status;
    
    @Column(name = "err_msg")
    private String errMsg;
    
    @Column(name = "start_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;
    
    @Column(name = "finished_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime finishedTime;
    
    @Column(name = "parties", nullable = false, columnDefinition = "TEXT")
    private String parties;
    
    @Column(name = "code_name", nullable = false)
    private String codeName;
    
    @Column(name = "node_def")
    private String nodeDef;
    
    @Column(name = "sf_datasource_config")
    private String sfDatasourceConfig;
    
    @Column(name = "attr_paths")
    private String attrPaths;
    
    @Column(name = "attrs")
    private String attrs;
    
    @Column(name = "sf_input_ids")
    private String sfInputIds;
    
    @Column(name = "sf_output_ids")
    private String sfOutputIds;

    @Column(name = "sf_output_uris")
    private String sfOutputUris;
    
    @Column(name = "receiver_parties")
    private String receiverParties;

    @Column(name = "rerun_flag")
    private Integer rerunFlag;
    
    @Column(name = "domain", nullable = false)
    private String domain;

    @Column(name = "version", nullable = false)
    private String version;

    public boolean isFinished() {
        return CommonJobStatusEnum.SUCCEED.name().equals(this.status) || 
               CommonJobStatusEnum.STOPPED.name().equals(this.status) ||
               CommonJobStatusEnum.CANCELED.name().equals(this.status) ||
               CommonJobStatusEnum.FAILED.name().equals(this.status);
    }
    
    /**
     * Parse parties JSON to extract node IDs and table IDs
     * 
     * @return Map of nodeId to tableId
     */
    @JsonIgnore
    private Map<String, String> parsePartiesJson() {
        try {
            return OBJECT_MAPPER.readValue(parties, new TypeReference<Map<String, String>>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }
    
    /**
     * 获取发起方节点ID
     */
    @JsonIgnore
    public String getInitiatorNodeId() {
        Map<String, String> partiesMap = parsePartiesJson();
        return partiesMap.keySet().stream().findFirst().orElse(null);
    }
    
    /**
     * 获取参与方节点ID
     */
    @JsonIgnore
    public String getPartnerNodeId() {
        Map<String, String> partiesMap = parsePartiesJson();
        List<String> nodeIds = new ArrayList<>(partiesMap.keySet());
        return nodeIds.size() > 1 ? nodeIds.get(1) : null;
    }

    @Override
    public String getNodeId() {
        return getInitiatorNodeId();
    }
    
    /**
     * 获取任务相关的所有节点ID列表
     */
    @JsonIgnore
    public List<String> getNodeIds() {
        Map<String, String> partiesMap = parsePartiesJson();
        return new ArrayList<>(partiesMap.keySet());
    }
    
    /**
     * 获取发起方数据表ID
     */
    @JsonIgnore
    public String getInitiatorDatatableId() {
        Map<String, String> partiesMap = parsePartiesJson();
        String initiatorNodeId = getInitiatorNodeId();
        return initiatorNodeId != null ? partiesMap.get(initiatorNodeId) : null;
    }
    
    /**
     * 获取参与方数据表ID
     */
    @JsonIgnore
    public String getPartnerDatatableId() {
        Map<String, String> partiesMap = parsePartiesJson();
        String partnerNodeId = getPartnerNodeId();
        return partnerNodeId != null ? partiesMap.get(partnerNodeId) : null;
    }
    
    /**
     * Parse receiver party IDs from receiverParties JSON array string
     * Supports JSON array format like ["node1", "node2"] and comma-separated format
     * 
     * @return list of receiver party node IDs
     */
    @JsonIgnore
    public List<String> getReceiverPartyIds() {
        List<String> receiverPartyIds = new ArrayList<>();
        
        if (receiverParties == null || receiverParties.trim().isEmpty()) {
            return receiverPartyIds;
        }
        
        try {
            // Try to parse as JSON array first
            receiverPartyIds = OBJECT_MAPPER.readValue(receiverParties, new TypeReference<List<String>>() {});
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
    @JsonIgnore
    public String getFirstReceiverPartyId() {
        List<String> receiverPartyIds = getReceiverPartyIds();
        return receiverPartyIds.isEmpty() ? null : receiverPartyIds.get(0);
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
     * PSI任务状态变更事件
     */
    public static class StatusChangeEvent extends ApplicationEvent implements JobStatusChangeEvent {
        private final String fromStatus;
        private final String toStatus;
        private final String errMsg;
        
        public StatusChangeEvent(PsiProjectJobDO source, String fromStatus, String toStatus, String errMsg) {
            super(source);
            this.fromStatus = fromStatus;
            this.toStatus = toStatus;
            this.errMsg = errMsg;
        }
        
        @Override
        public PsiProjectJobDO getSource() {
            return (PsiProjectJobDO) super.getSource();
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
            return "PSI";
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