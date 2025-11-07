package org.secretflow.secretpad.service.model.privacy.info;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Common node and institution information
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommonNodeInstInfo {
    @Builder.Default
    private List<Map<String, Object>> nodeVOs = new ArrayList<>();
    
    @Builder.Default
    private List<Map<String, Object>> instVOs = new ArrayList<>();
    
    private String initiatorNodeId;
    private String initiatorName;
}

