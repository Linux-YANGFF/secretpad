package org.secretflow.secretpad.service.model.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 通用任务列表消息
 * 用于查询任务消息列表时返回必要信息
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommonJobListMessage extends AbstractVoteTypeMessage {
    /**
     * 项目ID
     */
    private String projectId;

    /**
     * 项目名称
     */
    private String projectName;

    /**
     * 项目类型
     */
    private String projectType;

    /**
     * 任务ID
     */
    private String jobId;

    /**
     * 任务类型
     */
    private String jobType;
} 