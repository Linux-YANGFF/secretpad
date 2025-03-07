package org.secretflow.secretpad.persistence.entity;

import org.secretflow.secretpad.persistence.converter.BaseObjectListJsonConverter;
import org.secretflow.secretpad.persistence.converter.StringListJsonConverter;
import org.secretflow.secretpad.persistence.model.ParticipantNodeInstVO;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.Where;
import org.springframework.util.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.ArrayList;

/**
 * 通用任务审批配置实体
 */
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "common_project_approval_config")
@SQLDelete(sql = "update common_project_approval_config set is_deleted = 1 where id = ?")
@Where(clause = "is_deleted = 0")
@DynamicInsert
@DynamicUpdate
public class CommonProjectApprovalConfigDO extends BaseAggregationRoot<CommonProjectApprovalConfigDO>{
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    
    /**
     * 投票ID
     */
    @Column(name = "vote_id", nullable = false)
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

    // @Column(name = "participant_node_info")
    // @Convert(converter = ParticipantNodeInstConverter.class)
    // private List<ParticipantNodeInstVO> participantNodeInfo;
    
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
     * invite a new party of project,this is new party nodeId
     */
    @Column(name = "invite_node_id", length = 64)
    private String inviteNodeId;
    // @Converter
    // public static class ParticipantNodeInstConverter extends BaseObjectListJsonConverter<ParticipantNodeInstVO> {
    //     public ParticipantNodeInstConverter() {
    //         super(ParticipantNodeInstVO.class);
    //     }
    // }
    
    /**
     * 是否删除
     */
    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted;
    
    /**
     * 创建时间
     */
    @Column(name = "gmt_create", nullable = false)
    private LocalDateTime gmtCreate;
    
    /**
     * 修改时间
     */
    @Column(name = "gmt_modified", nullable = false)
    private LocalDateTime gmtModified;

    @Override
    public List<String> getNodeIds() {
        List<String> nodeIds = new ArrayList<>();
        if (!CollectionUtils.isEmpty(parties)) {
            nodeIds.addAll(parties);
        }
        if (StringUtils.isNotBlank(inviteNodeId)) {
            nodeIds.add(inviteNodeId);
        }
        return nodeIds;
    }
} 