package org.secretflow.secretpad.service.model.privacy.info;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.Set;

/**
 * PSI vote information
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PsiVoteInfo {
    private Set<Map<String, Object>> partyVoteInfos;
    private String voteId;
}

