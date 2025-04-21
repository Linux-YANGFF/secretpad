package org.secretflow.secretpad.service.model.datatable;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FiDatatableVO {
    /**
     * 项目类型（PSI、MPC等）
     */
    private String projectType;

    /**
     * 授权时间
     */
    private String gmtTime;
    
    /**
     * 授权的节点ID列表
     */
    private List<String> grantNodeIds;
}

