package org.secretflow.secretpad.service.model.common;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PartyLogVO {
    private String domainId;
    private String state;
    private String errMsg;
}