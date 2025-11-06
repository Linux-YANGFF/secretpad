package org.secretflow.secretpad.service.model.privacy.info;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * PSI node and institution information
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PsiNodeInstInfo {
    private List<Map<String, Object>> nodeVOs;
    private List<Map<String, Object>> instVOs;
    private String initiator;
    private String initiatorName;
    private List<String> receiverParties;
}

