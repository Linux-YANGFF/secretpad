package org.secretflow.secretpad.service.model.datatable;

import lombok.*;

import java.util.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PsiDatatableVO {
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