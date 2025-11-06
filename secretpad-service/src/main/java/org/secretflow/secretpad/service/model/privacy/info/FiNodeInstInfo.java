package org.secretflow.secretpad.service.model.privacy.info;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * FI node and institution information
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FiNodeInstInfo {
    private List<Map<String, Object>> nodeVOs;
    private List<Map<String, Object>> instVOs;
    private String initiatorNodeId;
    private String partnerNodeId;
    private String initiatorName;
}

