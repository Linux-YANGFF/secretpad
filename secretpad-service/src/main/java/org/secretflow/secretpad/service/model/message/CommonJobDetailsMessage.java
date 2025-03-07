package org.secretflow.secretpad.service.model.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

/**
 * 通用任务详情消息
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

    private String jobName;

    private String description;
    
    /**
     * 发起方ID
     */
    private String initiatorId;
    
    /**
     * 发起方名称
     */
    private String initiatorName;
    
    /**
     * 参与方投票状态
     */
    private List<? extends PartyVoteStatus> partyVoteStatuses;

    private List<String> parties;
} 