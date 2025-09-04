package org.secretflow.secretpad.persistence.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 参与方信息模型类
 * 用于parties字段的JSON序列化和反序列化
 *
 * @author yangfangfan
 * @date 2025/01/20
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PartyInfo {
    
    /**
     * 参与方角色：initiator 或 partner
     */
    private String role;
    
    /**
     * 节点ID
     */
    private String nodeId;
    
    /**
     * 表ID
     */
    private String tableId;
    
    /**
     * 关键列列表
     */
    private List<String> keyColumns;
}