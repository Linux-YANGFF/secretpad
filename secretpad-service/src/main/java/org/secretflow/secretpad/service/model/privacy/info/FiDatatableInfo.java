package org.secretflow.secretpad.service.model.privacy.info;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * FI datatable information
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FiDatatableInfo {
    private Map<String, String> datatableNameMap;
    private String initiatorTableId;
    private String partnerTableId;
    private String initiatorKeyColumns;
    private String partnerKeyColumns;
    private List<Map<String, Object>> parties;
    private String initiatorDtName;
    private String partnerDtName;
}

