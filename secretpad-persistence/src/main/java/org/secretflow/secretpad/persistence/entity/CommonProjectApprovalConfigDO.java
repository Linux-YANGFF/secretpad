package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.persistence.converter.StringListJsonConverter;
import org.secretflow.secretpad.persistence.converter.BaseObjectListJsonConverter;
import org.secretflow.secretpad.persistence.model.ParticipantNodeInstVO;

import jakarta.persistence.*;
import org.apache.commons.lang3.StringUtils;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;   
import lombok.ToString;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 通用任务审批配置实体
 */

 @Entity
 @Builder
 @AllArgsConstructor
 @NoArgsConstructor
 @Setter
 @Getter
 @Table(name = "common_project_approval_config")
 @ToString
public class CommonProjectApprovalConfigDO extends BaseAggregationRoot<CommonProjectApprovalConfigDO>{

    @Id
    @Column(name = "vote_id", nullable = false, length = 64)
    private String voteId;
    
    /**
     * 发起方节点ID
     */
    @Column(name = "initiator", nullable = false)
    private String initiator;
    
    /**
     * 投票类型
     */
    @Column(name = "type", nullable = false)
    private String type;
    
    /**
     * 参与方节点ID列表
     */
    @Column(name = "parties")
    @Convert(converter = StringListJsonConverter.class)
    private List<String> parties;
    
    /**
     * 项目ID (对应任务类型，如PSI, PIR等)
     */
    @Column(name = "project_id")
    private String projectId;
    
    /**
     * 任务ID
     */
    @Column(name = "job_id")
    private String jobId;
    
    /**
     * 邀请的节点ID
     */
    @Column(name = "invite_node_id", length = 64)
    private String inviteNodeId;

    /**
     * 参与者节点信息
     */
    @Column(name = "participant_node_info")
    @Convert(converter = ParticipantNodeInstConverter.class)
    private List<ParticipantNodeInstVO> participantNodeInfo;

    /**
     * 是否已删除
     */
    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;


    @Converter
    public static class ParticipantNodeInstConverter extends BaseObjectListJsonConverter<ParticipantNodeInstVO> {
        public ParticipantNodeInstConverter() {
            super(ParticipantNodeInstVO.class);
        }
    }

    @Override
    @JsonIgnore
    public List<String> getNodeIds() {
        List<String> nodeIds = new ArrayList<>();
        if (parties != null) {
            nodeIds.addAll(parties);
        }
        if (StringUtils.isNotBlank(inviteNodeId)) {
            nodeIds.add(inviteNodeId);
        }
        
        return nodeIds;
    }
} 