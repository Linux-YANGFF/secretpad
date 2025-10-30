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

package org.secretflow.secretpad.web.init;

import org.secretflow.secretpad.common.constant.DeployModeConstants;
import org.secretflow.secretpad.common.constant.DomainConstants;
import org.secretflow.secretpad.common.dto.UserContextDTO;
import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.kuscia.v1alpha1.DynamicKusciaChannelProvider;
import org.secretflow.secretpad.kuscia.v1alpha1.constant.KusciaModeEnum;
import org.secretflow.secretpad.kuscia.v1alpha1.constant.KusciaProtocolEnum;
import org.secretflow.secretpad.kuscia.v1alpha1.model.KusciaGrpcConfig;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.NodeRouteDO;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.NodeRouteRepository;
import org.secretflow.secretpad.service.DatatableService;

import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.secretflow.v1alpha1.kusciaapi.DomainOuterClass;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

import static org.secretflow.secretpad.common.constant.SystemConstants.SKIP_P2P;

/**
 * Initialize the TEE resource
 *
 * @author yutu
 * @date 2023/09/20
 */
@Slf4j
@RequiredArgsConstructor
@Service
@Profile(SKIP_P2P)
@Order(Ordered.LOWEST_PRECEDENCE)
public class TeeResourceInit implements CommandLineRunner {
    private final NodeRepository nodeRepository;
    private final NodeRouteRepository nodeRouteRepository;
    private final KusciaGrpcClientAdapter kusciaGrpcClientAdapter;
    private final DatatableService datatableService;

    @Value("${secretpad.deploy-mode}")
    private String deployMode;
    @Value("${secretpad.platform-type}")
    private String platformType;
    @Value("${secretpad.tee:true}")
    private boolean teeEnabled;
    @Value("${secretpad.node-id}")
    private String nodeId;
    @Value("${KUSCIA_API_LITE_TEE_ADDRESS:root-kuscia-lite-tee}")
    private String teeAddress;
    @Value("${KUSCIA_API_PORT:8083}")
    private int teePort;
    @Value("${KUSCIA_PROTOCOL:tls}")
    private String teeProtocol;
    @Resource
    private DynamicKusciaChannelProvider dynamicKusciaChannelProvider;

    @Override
    public void run(String... args) throws Exception {
        // init tee domain
        if (!teeEnabled) {
            return;
        }
        log.info("init tee node {} {}", deployMode, platformType);
        if ((DeployModeConstants.ALL_IN_ONE.equals(deployMode) || DeployModeConstants.TEE.equals(deployMode))
                && PlatformTypeEnum.CENTER.name().equals(platformType)
        ) {
            initTeeNodeInKuscia(initTeeNodeInDb());
            initTeeNodeRouteInDb();
            dynamicKusciaChannelProvider.registerKuscia(
                    KusciaGrpcConfig.builder()
                            .domainId("tee")
                            .mode(KusciaModeEnum.LITE)
                            .host(teeAddress)
                            .port(teePort)
                            .protocol(KusciaProtocolEnum.getByName(teeProtocol))
                            .certFile("config/certs/tee/client.crt")
                            .keyFile("config/certs/tee/client.pem")
                            .token("config/certs/tee/token")
                            .build());
        }
    }

    @Transactional
    public NodeDO initTeeNodeInDb() {
        // 检查TEE节点是否已经存在
        NodeDO existingTeeNode = nodeRepository.findByNodeId("tee");
        if (existingTeeNode != null) {
            log.info("TEE node already exists, nodeId=tee, instId={}", existingTeeNode.getInstId());
            return existingTeeNode;
        }
        
        // 如果不存在，则创建新的TEE节点
        NodeDO tee = NodeDO.builder()
                .nodeId("tee")
                .name("tee")
                .controlNodeId("tee")
                .auth("tee")
                .description("tee")
                .instId("")
                .type(DomainConstants.DomainTypeEnum.embedded.name())
                .netAddress("127.0.0.1:48080")
                .mode(DomainConstants.DomainModeEnum.tee.code)
                .build();
        
        try {
            nodeRepository.save(tee);
            log.info("TEE node created successfully, nodeId=tee");
            return tee;
        } catch (Exception e) {
            log.error("Failed to create TEE node, checking if it was created concurrently", e);
            // 重新查询，可能是并发创建导致的冲突
            NodeDO concurrentlyCreatedNode = nodeRepository.findByNodeId("tee");
            if (concurrentlyCreatedNode != null) {
                log.info("TEE node was created concurrently, using existing node");
                return concurrentlyCreatedNode;
            }
            // 如果仍然不存在，重新抛出异常
            throw e;
        }
    }

    /**
     * Initialize the TEE node in Kuscia
     *
     * @param tee TEE node information
     */
    private void initTeeNodeInKuscia(NodeDO tee) {
        // Call the query domain name operation of Kuscia to query whether a TEE node exists
        UserContext.setBaseUser(UserContextDTO.builder().ownerId(nodeId).build());
        DomainOuterClass.QueryDomainResponse response = kusciaGrpcClientAdapter.queryDomain(DomainOuterClass.QueryDomainRequest.newBuilder().setDomainId(tee.getNodeId()).build());
        // If the TEE node does not exist, create ith the following parameters
        if (ObjectUtils.isNotEmpty(response) && response.getStatus().getCode() != 0) {
            DomainOuterClass.CreateDomainRequest request = DomainOuterClass.CreateDomainRequest.newBuilder().setDomainId(tee.getNodeId())
                    .setAuthCenter(DomainOuterClass.AuthCenter.newBuilder().setAuthenticationType("Token").setTokenGenMethod("UID-RSA-GEN").build())
                    .build();
            try {
                kusciaGrpcClientAdapter.createDomain(request);
            } catch (Exception e) {
                log.warn("tee init error ", e);
            }
        }
    }

    /**
     * Initialize the node routing table
     */
    @Transactional
    public void initTeeNodeRouteInDb() {
        // 定义需要创建的路由
        String[][] routeConfigs = {
            {"3", "alice", "tee", "127.0.0.1:28080", "127.0.0.1:48080"},
            {"4", "tee", "alice", "127.0.0.1:48080", "127.0.0.1:28080"},
            {"5", "bob", "tee", "127.0.0.1:38080", "127.0.0.1:48080"},
            {"6", "tee", "bob", "127.0.0.1:48080", "127.0.0.1:38080"}
        };
        
        for (String[] config : routeConfigs) {
            String routeId = config[0];
            String srcNodeId = config[1];
            String dstNodeId = config[2];
            String srcNetAddress = config[3];
            String dstNetAddress = config[4];
            
            // 检查路由是否已经存在（通过srcNodeId和dstNodeId组合查询）
            Optional<NodeRouteDO> existingRoute = nodeRouteRepository.findBySrcNodeIdAndDstNodeId(srcNodeId, dstNodeId);
            if (existingRoute.isPresent()) {
                log.info("Route already exists: {} -> {}, routeId={}", srcNodeId, dstNodeId, existingRoute.get().getRouteId());
                continue;
            }
            
            // 创建新路由
            NodeRouteDO route = NodeRouteDO.builder()
                    .routeId(routeId)
                    .srcNodeId(srcNodeId)
                    .dstNodeId(dstNodeId)
                    .srcNetAddress(srcNetAddress)
                    .dstNetAddress(dstNetAddress)
                    .isTransit(false)
                    .transitNodeId(null)
                    .build();
            
            try {
                nodeRouteRepository.save(route);
                log.info("Route created successfully: {} -> {}, routeId={}", srcNodeId, dstNodeId, routeId);
            } catch (Exception e) {
                log.error("Failed to create route: {} -> {}, routeId={}", srcNodeId, dstNodeId, routeId, e);
                // 检查是否是并发创建导致的冲突
                Optional<NodeRouteDO> concurrentlyCreatedRoute = nodeRouteRepository.findBySrcNodeIdAndDstNodeId(srcNodeId, dstNodeId);
                if (concurrentlyCreatedRoute.isPresent()) {
                    log.info("Route was created concurrently: {} -> {}", srcNodeId, dstNodeId);
                    continue;
                }
                // 如果仍然不存在，重新抛出异常
                throw e;
            }
        }
    }
}