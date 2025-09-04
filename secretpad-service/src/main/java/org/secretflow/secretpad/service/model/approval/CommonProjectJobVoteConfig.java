package org.secretflow.secretpad.service.model.approval;

import org.secretflow.secretpad.persistence.model.ParticipantNodeInstVO;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 通用任务投票配置
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class CommonProjectJobVoteConfig extends AbstractVoteConfig {
    
    /**
     * 项目ID (对应任务类型，如PSI, PIR等)
     */
    @NotBlank
    private String projectId;
    
    /**
     * 任务ID
     */
    @NotBlank
    private String jobId;

    // /**
    //  * 任务类型
    //  */
    // @NotBlank
    // private String jobType;
    
    /**
     * 参与者列表
     */
    @NotEmpty
    private List<String> participants;

    private List<ParticipantNodeInstVO> participantNodeInstVOS;
} 