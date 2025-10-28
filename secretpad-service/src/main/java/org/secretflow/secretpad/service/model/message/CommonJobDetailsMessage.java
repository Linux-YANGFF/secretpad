package org.secretflow.secretpad.service.model.message;

import org.secretflow.secretpad.persistence.model.ParticipantNodeInstVO;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

/**
 * 通用任务详情消息
 * 
 * @author yangfangfan
 * @date 2025-03-14
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommonJobDetailsMessage extends MessageDetailVO {
    
    /**
     * 任务ID
     */
    private String jobId;
    
    /**
     * 项目ID (任务类型)
     */
    private String projectId;

    /**
     * 任务名称
     */
    private String jobName;

    /**
     * 任务描述
     */
    private String description;

    /**
     * 任务类型
     */
    private String type;

    /**
     * 任务状态
     */
    private String status;
    
    /**
     * 发起方ID
     */
    private String initiatorId;
    
    /**
     * 发起方名称
     */
    private String initiatorName;

    /**
     * 消息名称
     */
    private String messageName;

    /**
     * 创建时间
     */
    private String gmtCreated;

    /**
     * 参与方投票状态
     */
    private List<? extends PartyVoteStatus> partyVoteStatuses;

    /**
     * 参与方ID列表
     */
    private List<String> parties;

    /**
     * 参与节点实例信息
     */
    private List<ParticipantNodeInstVO> participantNodeInstVOS;

    /**
     * 项目名称
     */
    private String projectName;

    /**
     * 项目类型
     */
    private String projectType;
} 