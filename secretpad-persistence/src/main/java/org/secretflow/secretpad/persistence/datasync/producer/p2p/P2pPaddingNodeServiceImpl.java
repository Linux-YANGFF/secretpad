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
import org.secretflow.secretpad.persistence.model.DbChangeAction;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.ProjectApprovalConfigRepository;
import org.secretflow.secretpad.persistence.repository.ProjectInstRepository;
import org.secretflow.secretpad.persistence.repository.PsiDatatableRepository;
import org.secretflow.secretpad.persistence.repository.PsiFeatureDatatableRepository;
import org.secretflow.secretpad.persistence.repository.PsiJobConfigRepository;
import org.secretflow.secretpad.persistence.repository.FiDatatableRepository;
import org.secretflow.secretpad.persistence.repository.FiFeatureDatatableRepository;
import org.secretflow.secretpad.persistence.repository.VoteRequestRepository;
import org.secretflow.secretpad.persistence.repository.FiJobConfigRepository;
import org.secretflow.secretpad.persistence.datasync.constants.LogProjectTypeConstants;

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

    private final PsiDatatableRepository psiDatatableRepository;

    private final PsiFeatureDatatableRepository psiFeatureDatatableRepository;

    private final FiDatatableRepository fiDatatableRepository;

    private final FiFeatureDatatableRepository fiFeatureDatatableRepository;

    private final PsiJobConfigRepository psiJobConfigRepository;

    private final CacheManager cacheManager;

    private final NodeRepository nodeRepository;

    private final FiJobConfigRepository fiJobConfigRepository;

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
            List<String> psiNodeIds = psiJobConfigRepository.findByJobId(source.getUpk().getJobId())
                .map(PsiJobConfigDO::getNodeIds)
                .orElse(Collections.emptyList());
            
            if (!CollectionUtils.isEmpty(psiNodeIds)) {
                // 转换为节点实例ID
                List<String> psiInstIds = nodeRepository.findInstIdsByNodeIds(psiNodeIds);
                if (!CollectionUtils.isEmpty(psiInstIds)) {
                    nodeIds.addAll(psiInstIds);
                    log.debug("添加PSI任务节点实例IDs: {}", psiInstIds);
                }
            }
        }

        if (event.getSource() instanceof PsiJobConfigDO) {
            PsiJobConfigDO source = (PsiJobConfigDO) event.getSource();
            nodeIds = nodeRepository.findInstIdsByNodeIds(source.getNodeIds());
        }

        if (event.getSource() instanceof CommonProjectJobTaskLogDO) {
            CommonProjectJobTaskLogDO source = (CommonProjectJobTaskLogDO) event.getSource();
            List<String> logNodeIds = null;
            switch (event.getProjectId()) {
                case LogProjectTypeConstants.PSI_PROJECT_ID:
                    logNodeIds = psiJobConfigRepository.findByJobId(source.getJobId())
                        .map(PsiJobConfigDO::getNodeIds)
                        .orElse(Collections.emptyList());
                    break;
                case LogProjectTypeConstants.FI_PROJECT_ID:
                    logNodeIds = fiJobConfigRepository.findByJobId(source.getJobId())
                        .map(FiJobConfigDO::getNodeIds)
                        .orElse(Collections.emptyList());
                    break;
                default:
                    log.warn("不支持的日志项目类型: {}", event.getProjectId());
                    break;
            }
            if (!CollectionUtils.isEmpty(logNodeIds)) {
                nodeIds.addAll(nodeRepository.findInstIdsByNodeIds(logNodeIds));
            }
        }
        
        // 处理删除操作的特殊情况，避免查询已删除的数据
        if (DbChangeAction.REMOVE.getVal().equals(event.getAction())) {
            String dType = event.getDType();
            // 只对数据表相关的删除操作特殊处理
            if ((CommonDatatableConfigDO.class.getTypeName().equals(dType) || 
                CommonFeatureDatatableConfigDO.class.getTypeName().equals(dType)) && 
                event.getNodeIds() != null && !event.getNodeIds().isEmpty()) {
                
                // 对于删除操作，直接使用已经设置的 nodeIds 进行实例 ID 转换
                nodeIds = nodeRepository.findInstIdsByNodeIds(event.getNodeIds());
            }
        }

        if (!DbChangeAction.REMOVE.getVal().equals(event.getAction()) && 
            event.getSource() instanceof CommonDatatableConfigDO) {
            CommonDatatableConfigDO config = (CommonDatatableConfigDO) event.getSource();
            List<PsiDatatableDO> psiDatatables = psiDatatableRepository
                .findAllByDatatableIdAndNodeId(config.getUpk().getDatatableId(), config.getNodeId());
            List<FiDatatableDO> fiDatatables = fiDatatableRepository
                .findAllByDatatableIdAndNodeId(config.getUpk().getDatatableId(), config.getNodeId());
            if (!CollectionUtils.isEmpty(psiDatatables) || !CollectionUtils.isEmpty(fiDatatables)) {
                // 收集所有需要同步的节点ID（包括授权节点）
                Set<String> allNodeIds = new HashSet<>();
                allNodeIds.addAll(config.getNodeIds());
                
                // 添加所有授权节点
                psiDatatables.stream()
                    .map(PsiDatatableDO::getGrantNodeId)
                    .forEach(allNodeIds::add);
                fiDatatables.stream()
                    .map(FiDatatableDO::getGrantNodeId)
                    .forEach(allNodeIds::add);

                // 将节点名称转换为实例ID
                nodeIds = nodeRepository.findInstIdsByNodeIds(new ArrayList<>(allNodeIds));
            }
        }

        if (event.getSource() instanceof CommonFeatureDatatableConfigDO) {
            CommonFeatureDatatableConfigDO config = (CommonFeatureDatatableConfigDO) event.getSource();
            List<PsiFeatureDatatableDO> psiFeatureDatatables = psiFeatureDatatableRepository
                .findByFeatureTableIdAndNodeId(config.getUpk().getFeatureTableId(), config.getNodeId());
            List<FiFeatureDatatableDO> fiFeatureDatatables = fiFeatureDatatableRepository
                .findByFeatureTableIdAndNodeId(config.getUpk().getFeatureTableId(), config.getNodeId());
            if (!CollectionUtils.isEmpty(psiFeatureDatatables) || !CollectionUtils.isEmpty(fiFeatureDatatables)) {
                // 收集所有需要同步的节点ID（包括授权节点）
                Set<String> allNodeIds = new HashSet<>();
                allNodeIds.addAll(config.getNodeIds());
                // 添加所有授权节点
                psiFeatureDatatables.stream()
                    .map(PsiFeatureDatatableDO::getGrantNodeId)
                    .forEach(allNodeIds::add);
                fiFeatureDatatables.stream()
                    .map(FiFeatureDatatableDO::getGrantNodeId)
                    .forEach(allNodeIds::add);
                // 将节点名称转换为实例ID
                nodeIds = nodeRepository.findInstIdsByNodeIds(new ArrayList<>(allNodeIds));
            }
        }

        if (event.getSource() instanceof FiProjectJobDO) {
            FiProjectJobDO source = (FiProjectJobDO) event.getSource();
            List<String> fiNodeIds = fiJobConfigRepository.findByJobId(source.getUpk().getJobId())
                .map(FiJobConfigDO::getNodeIds)
                .orElse(Collections.emptyList());
            
            if (!CollectionUtils.isEmpty(fiNodeIds)) {
                // 转换为节点实例ID
                List<String> fiInstIds = nodeRepository.findInstIdsByNodeIds(fiNodeIds);
                if (!CollectionUtils.isEmpty(fiInstIds)) {
                    nodeIds.addAll(fiInstIds);
                    log.debug("添加联合预测任务节点实例IDs: {}", fiInstIds);
                }
            }
        }

        if (event.getSource() instanceof FiJobConfigDO) {
            FiJobConfigDO source = (FiJobConfigDO) event.getSource();
            nodeIds = nodeRepository.findInstIdsByNodeIds(source.getNodeIds());
        }

        if (event.getSource() instanceof PsiDatatableDO || event.getSource() instanceof PsiFeatureDatatableDO
            || event.getSource() instanceof FiDatatableDO || event.getSource() instanceof FiFeatureDatatableDO) {
            nodeIds = nodeRepository.findInstIdsByNodeIds(event.getNodeIds());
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