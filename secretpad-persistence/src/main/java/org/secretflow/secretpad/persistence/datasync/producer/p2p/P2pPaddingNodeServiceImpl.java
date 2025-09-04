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

package org.secretflow.secretpad.persistence.datasync.producer.p2p;

import org.secretflow.secretpad.common.constant.CacheConstants;
import org.secretflow.secretpad.persistence.datasync.listener.EntityChangeListener;
import org.secretflow.secretpad.persistence.datasync.producer.PaddingNodeService;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.model.NodeInstDTO;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.ProjectApprovalConfigRepository;
import org.secretflow.secretpad.persistence.repository.ProjectInstRepository;

import org.secretflow.secretpad.persistence.repository.VoteRequestRepository;

import org.secretflow.secretpad.persistence.util.JobTypeResolver;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.util.Assert;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * @author yutu
 * @date 2023/12/14
 */
@Slf4j
@RequiredArgsConstructor
public class P2pPaddingNodeServiceImpl implements PaddingNodeService {

    private final ProjectInstRepository projectInstRepository;

    private final ProjectApprovalConfigRepository projectApprovalConfigRepository;

    private final VoteRequestRepository voteRequestRepository;

    private final CacheManager cacheManager;

    private final NodeRepository nodeRepository;

    private final JobTypeResolver jobTypeResolver;

    private Map<String, String> inst_Node = new ConcurrentHashMap<>();

    @Override
    public void paddingNodes(EntityChangeListener.DbChangeEvent<BaseAggregationRoot> event) {
        List<String> nodeIds = new ArrayList<>();

        // 处理特殊情况
        if (event.getSource() instanceof VoteRequestDO || event.getSource() instanceof VoteInviteDO
            || event.getSource() instanceof CommonProjectApprovalConfigDO) {
            nodeIds = event.getNodeIds();
        }

        if (event.getSource() instanceof PsiProjectJobDO) {
            PsiProjectJobDO source = (PsiProjectJobDO) event.getSource();
            List<String> psiNodeIds = source.getNodeIds();
            
            if (!CollectionUtils.isEmpty(psiNodeIds)) {
                // 转换为节点实例ID
                List<String> psiInstIds = nodeRepository.findInstIdsByNodeIds(psiNodeIds);
                if (!CollectionUtils.isEmpty(psiInstIds)) {
                    nodeIds.addAll(psiInstIds);
                    log.debug("添加PSI任务节点实例IDs: {}", psiInstIds);
                }
            }
        }

        if (event.getSource() instanceof CommonProjectJobTaskLogDO) {
            CommonProjectJobTaskLogDO source = (CommonProjectJobTaskLogDO) event.getSource();
            List<String> logNodeIds = jobTypeResolver.getJobNodeIds(source.getJobId());
            if (!CollectionUtils.isEmpty(logNodeIds)) {
                nodeIds.addAll(nodeRepository.findInstIdsByNodeIds(logNodeIds));
            }
        }

        if (event.getSource() instanceof FiProjectJobDO) {
            FiProjectJobDO source = (FiProjectJobDO) event.getSource();
            List<String> fiNodeIds = source.getNodeIdsFromParties();
            
            if (!CollectionUtils.isEmpty(fiNodeIds)) {
                // 转换为节点实例ID
                List<String> fiInstIds = nodeRepository.findInstIdsByNodeIds(fiNodeIds);
                if (!CollectionUtils.isEmpty(fiInstIds)) {
                    nodeIds.addAll(fiInstIds);
                    log.debug("添加联合预测任务节点实例IDs: {}", fiInstIds);
                }
            }
        }

        // 处理有 projectId 的情况
        String projectId = event.getProjectId();
        if (StringUtils.isNotEmpty(projectId) && !(event.getSource() instanceof CommonProjectApprovalConfigDO)) {
            List<ProjectInstDO> pis = projectInstRepository.findByUpkProjectId(projectId);
            if (!CollectionUtils.isEmpty(pis)) {
                for (ProjectInstDO p : pis) {
                    nodeIds.add(p.getUpk().getInstId());
                }
            }

            Optional<ProjectApprovalConfigDO> projectApprovalConfigDOOptional = 
                projectApprovalConfigRepository.findByProjectIdAndType(projectId, "PROJECT_CREATE");
            if (projectApprovalConfigDOOptional.isPresent()) {
                nodeIds.addAll(projectApprovalConfigDOOptional.get().getNodeIds());
            } else {
                Cache cache = Objects.requireNonNull(cacheManager.getCache(CacheConstants.PROJECT_VOTE_PARTIES_CACHE));
                if (Objects.nonNull(cache.get(projectId))) {
                    ArrayList<String> parties = (ArrayList) cache.get(projectId).get();
                    if (!CollectionUtils.isEmpty(parties)) {
                        log.info("cache hit,projectId ={}, parties ={}", projectId, parties);
                        nodeIds.addAll(parties);
                    }
                }
            }
        }
        
        // 去重并设置回 event
        List<String> collect = nodeIds.stream().distinct().collect(Collectors.toList());
        event.setNodeIds(collect);
        
        // 更新节点映射 - 添加异常处理，避免在事务中查询时出现问题
        try {
            List<NodeInstDTO> nodeDOList = nodeRepository.findInstMasterNodeId();
            for (NodeInstDTO nodeInstDto : nodeDOList) {
                inst_Node.put(nodeInstDto.getInstId(), nodeInstDto.getMasterNodeId());
            }
            log.debug("Updated node mapping successfully, total mappings: {}", inst_Node.size());
        } catch (Exception e) {
            log.warn("Failed to update node mapping, using existing mappings. Error: {}", e.getMessage());
            // 如果查询失败，继续使用现有的映射，不影响主流程
        }
        
        log.debug("After paddingNodes, final nodeIds: {}", collect);
    }

    @Override
    public void compensate(EntityChangeListener.DbChangeEvent<BaseAggregationRoot> event) {
        BaseAggregationRoot source = event.getSource();
        if (source instanceof VoteInviteDO) {
            VoteInviteDO voteInviteDO = (VoteInviteDO) event.getSource();
            Optional<VoteRequestDO> voteRequestDOOptional = voteRequestRepository.findById(voteInviteDO.getUpk().getVoteID());
            if (voteRequestDOOptional.isPresent()) {
                VoteRequestDO voteRequestDO = voteRequestDOOptional.get();
                Set<VoteRequestDO.PartyVoteInfo> partyVoteInfos = voteRequestDO.getPartyVoteInfos();
                for (VoteRequestDO.PartyVoteInfo partyVoteInfo : partyVoteInfos) {
                    if (voteInviteDO.getUpk().getVotePartitionID().equals(partyVoteInfo.getPartyId())) {
                        log.debug("inst -> {} compensate action {}", partyVoteInfo.getPartyId(), voteInviteDO.getAction());
                        partyVoteInfo.setAction(voteInviteDO.getAction());
                        partyVoteInfo.setReason(voteInviteDO.getReason());
                        voteRequestDO.setGmtModified(LocalDateTime.now());
                        voteRequestRepository.save(voteRequestDO);
                        break;
                    }
                }
            }
        }
    }

    @Override
    public void supInstInfo(AccountsDO accountsDO) {
        Assert.notNull(accountsDO, "accountsDO is null");
        Assert.notNull(accountsDO.getInstId(), "instId IS null");
        P2pDataSyncProducerTemplate.instId = accountsDO.getInstId();
    }

    @Override
    public String turnInstToRouteId(String instId) {
        log.info("inst_Node = {} from {} to {}", inst_Node, instId, inst_Node.get(instId));
        return inst_Node.get(instId);
    }
}