package org.secretflow.secretpad.service.model.fi;

import lombok.*;

/**
 * 联合预测数据表请求
 *
 * @author yangfangfan
 * @date 2025/04/20
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FiProjectJobDatatablesRequest {

    /**
     * 节点ID
     */
    private String nodeId;
} 