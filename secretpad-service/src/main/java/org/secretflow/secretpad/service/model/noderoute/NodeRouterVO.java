/*
 * Copyright 2023 Ant Group Co., Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.secretflow.secretpad.service.model.noderoute;

import org.secretflow.secretpad.common.constant.DomainRouterConstants;
import org.secretflow.secretpad.common.util.DateTimes;
import org.secretflow.secretpad.persistence.entity.NodeRouteDO;
import org.secretflow.secretpad.service.model.node.NodeVO;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

/**
 * @author yutu
 * @date 2023/08/04
 */
@Builder
@Setter
@Getter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class NodeRouterVO {
    /**
     * id
     */
    @Schema(description = "id")
    private String routeId;

    /**
     * srcNodeId
     */
    @Schema(description = "srcNodeId")
    private String srcNodeId;

    /**
     * dstNodeId
     */
    @Schema(description = "dstNodeId")
    private String dstNodeId;

    /**
     * srcNode
     */
    @Schema(description = "srcNode")
    private NodeVO srcNode;

    /**
     * dstNode
     */
    @Schema(description = "dstNode")
    private NodeVO dstNode;

    /**
     * srcNetAddress
     */
    @Schema(description = "srcNetAddress")
    private String srcNetAddress;

    /**
     * dstNetAddress
     */
    @Schema(description = "dstNetAddress")
    private String dstNetAddress;

    /**
     * status Pending,  Succeeded,  Failed,  Unknown
     */
    @Schema(description = "status")
    private String status;

    /**
     * gmtCreate
     */
    @Schema(description = "gmtCreate")
    private String gmtCreate;

    /**
     * gmtModified
     */
    @Schema(description = "gmtModified")
    private String gmtModified;

    /**
     * if running project job exists
     */
    @Schema(description = "isProjectJobRunning")
    private Boolean isProjectJobRunning;

    /**
     * routeType： FullDuplex HalfDuplex
     */
    @Schema(description = "routeType")
    @NotBlank
    private String routeType;

    /**
     * isTransit: whether this route uses transit forwarding
     */
    @Schema(description = "isTransit")
    private Boolean isTransit;

    /**
     * transitNodeId: the node ID used for transit forwarding
     */
    @Schema(description = "transitNodeId")
    private String transitNodeId;

    /**
     * Convert NodeRouteDO to NodeRouterVO
     * 
     * @param nodeRouteDO node route data object
     * @return node router view object
     */
    public static NodeRouterVO fromDo(NodeRouteDO nodeRouteDO) {
        return NodeRouterVO.builder().routeId(nodeRouteDO.getRouteId()).srcNodeId(nodeRouteDO.getSrcNodeId())
                .dstNodeId(nodeRouteDO.getDstNodeId()).srcNetAddress(nodeRouteDO.getSrcNetAddress())
                .dstNetAddress(nodeRouteDO.getDstNetAddress())
                .routeType(DomainRouterConstants.DomainRouterTypeEnum.HalfDuplex.name())
                .gmtCreate(DateTimes.toRfc3339(nodeRouteDO.getGmtCreate()))
                .gmtModified(DateTimes.toRfc3339(nodeRouteDO.getGmtModified()))
                .isTransit(nodeRouteDO.getIsTransit())
                .transitNodeId(nodeRouteDO.getTransitNodeId())
                .status(DomainRouterConstants.DomainRouterStatusEnum.Unknown.name())
                .build();
    }
}