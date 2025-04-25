package org.secretflow.secretpad.service.model.fi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * 联合预测任务列表请求对象
 * 
 * @author yangfangfan
 * @date 2025/04/25
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FiJobListRequest {
    // 分页参数
    private Integer page = 1;
    private Integer pageSize = 10;
    
    // 搜索参数
    private String taskName;
    
    // 任务类型过滤
    private Integer initiator = 0;  // 1表示显示我发起的任务，0表示不过滤
    private Integer partner = 0;    // 1表示显示我受邀的任务，0表示不过滤
    
    // 状态过滤
    private String status;  // SUCCEED,FAILED,PENDING_APPROVAL,REJECTED,RUNNING
} 