package org.secretflow.secretpad.service.model.datatable;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class GrantedDatatableListVO {
    /**
     * 被授权的数据表列表
     */
    private List<GrantedDatatableDetailVO> grantedDatatables;
    
    /**
     * 总数
     */
    private Integer totalNum;
} 