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

package org.secretflow.secretpad.service.listener;

import org.secretflow.secretpad.common.dto.SyncDataDTO;
import org.secretflow.secretpad.persistence.datasync.buffer.DataSyncDataBufferTemplate;
import org.secretflow.secretpad.persistence.datasync.listener.EntityChangeListener;
import org.secretflow.secretpad.persistence.entity.FeatureTableDO;
import org.secretflow.secretpad.persistence.entity.NodeDO;
import org.secretflow.secretpad.persistence.entity.ProjectFeatureTableDO;
import org.secretflow.secretpad.persistence.entity.PsiDatatableDO;
import org.secretflow.secretpad.persistence.entity.ProjectNodesInfo;
import org.secretflow.secretpad.persistence.entity.PsiFeatureDatatableDO;
import org.secretflow.secretpad.persistence.repository.FeatureTableRepository;
import org.secretflow.secretpad.persistence.repository.ProjectNodeRepository;
import org.secretflow.secretpad.service.sync.center.SseSession;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.CollectionUtils;
import java.util.stream.Collectors;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.secretflow.secretpad.persistence.entity.CommonDatatableConfigDO;
import org.secretflow.secretpad.persistence.repository.PsiDatatableRepository;
import org.secretflow.secretpad.persistence.entity.CommonFeatureDatatableConfigDO;
import org.secretflow.secretpad.persistence.repository.PsiFeatureDatatableRepository;

/**
 * Database change event listener
 *
 * @author zhiyin
 * @date 2023/10/19
 */
@Component
@Slf4j
@RequiredArgsConstructor
@SuppressWarnings(value = {"rawtypes"})
public class DbChangeEventListener {
    private final ProjectNodeRepository projectNodeRepository;
    private final FeatureTableRepository featureTableRepository;
    private final DataSyncDataBufferTemplate dataSyncDataBufferTemplate;
    private final PsiDatatableRepository psiDatatableRepository;
    private final PsiFeatureDatatableRepository psiFeatureDatatableRepository;
    private void sync(EntityChangeListener.DbChangeEvent event) {
        if (event.getSource() instanceof ProjectFeatureTableDO) {
            ProjectNodesInfo r = event.getSource();
            Optional<FeatureTableDO> featureTableDOOptional = featureTableRepository.findById(new FeatureTableDO.UPK(((ProjectFeatureTableDO) r).getUpk().getFeatureTableId(), ((ProjectFeatureTableDO) r).getUpk().getNodeId(), ((ProjectFeatureTableDO) r).getUpk().getDatasourceId()));
            if (featureTableDOOptional.isEmpty()) {
                log.warn("featureTableDOOptional is empty");
            }
            ((ProjectFeatureTableDO) r).setFeatureTable(featureTableDOOptional.get());
        }
        if (event.getSource() instanceof PsiFeatureDatatableDO) {
            PsiFeatureDatatableDO psiFeatureTable = (PsiFeatureDatatableDO) event.getSource();
            Optional<FeatureTableDO> featureTableDOOptional = featureTableRepository.findById(
                new FeatureTableDO.UPK(
                    psiFeatureTable.getFeatureTableId(),
                    psiFeatureTable.getNodeId(),
                    psiFeatureTable.getDatasourceId()
                )
            );
            if (featureTableDOOptional.isEmpty()) {
                log.warn("psi featureTableDOOptional is empty");
                return;
            }
            // 设置特征表信息
            psiFeatureTable.setFeatureTable(featureTableDOOptional.get());
            // 设置需要同步的节点ID
            String grantNodeId = psiFeatureTable.getUpk().getGrantNodeId();
            if (StringUtils.isEmpty(grantNodeId)) {  // 使用 CollectionUtils.isEmpty 判断集合是否为空
                log.warn("grantNodeId is empty");
                return;
            }
            event.setNodeIds(Collections.singletonList(grantNodeId));
        }
        if (event.getSource() instanceof PsiDatatableDO) {
            PsiDatatableDO psiDatatable = (PsiDatatableDO) event.getSource();
            // 设置需要同步的节点ID
            String grantNodeId = psiDatatable.getUpk().getGrantNodeId();
            if (StringUtils.isEmpty(grantNodeId)) {  // 使用 CollectionUtils.isEmpty 判断集合是否为空
                log.warn("grantNodeId is empty");
                return;
            }
            event.setNodeIds(Collections.singletonList(grantNodeId));
            log.warn("in DbChangeEventListener PsiDatatableDO NodeIds {}", event.getNodeIds());
        }
        if (event.getSource() instanceof CommonDatatableConfigDO) {
            CommonDatatableConfigDO config = (CommonDatatableConfigDO) event.getSource();
            String datatableId = config.getUpk().getDatatableId();
            
            // 查询对应的 PsiDatatableDO 获取 grantNodeId
            List<PsiDatatableDO> psiDatatable = psiDatatableRepository
                .findAllByDatatableIdAndNodeId(datatableId, config.getNodeId());
                
            if (!CollectionUtils.isEmpty(psiDatatable)) {
                List<String> grantNodeIds = psiDatatable.stream()
                    .map(PsiDatatableDO::getGrantNodeId)
                    .collect(Collectors.toList());
                event.setNodeIds(grantNodeIds);
            }
            return;
        }
        if (event.getSource() instanceof CommonFeatureDatatableConfigDO) {
            CommonFeatureDatatableConfigDO config = (CommonFeatureDatatableConfigDO) event.getSource();
            String featureTableId = config.getUpk().getFeatureTableId();
            
            // 查询对应的 PsiFeatureDatatableDO 获取 grantNodeId
            List<PsiFeatureDatatableDO> psiFeatureDatatable = psiFeatureDatatableRepository
                .findByFeatureTableIdAndNodeId(featureTableId, config.getNodeId());
                
            if (!CollectionUtils.isEmpty(psiFeatureDatatable)) {
                List<String> grantNodeIds = psiFeatureDatatable.stream()
                    .map(PsiFeatureDatatableDO::getGrantNodeId)
                    .collect(Collectors.toList());
                event.setNodeIds(grantNodeIds);
            }
            return;
        }
        
        if (event.getSource() instanceof NodeDO) {
            log.info("*** get data sync , filter {} will be send", SseSession.sessionMap.keySet());
            SseSession.sendAll(SyncDataDTO.builder()
                    .tableName(event.getDType())
                    .action(event.getAction())
                    .data(event.getSource()).build());
            return;
        }
        List<String> nodeIds = event.getNodeIds();
        log.info("*** before {} will be send to {}", event, nodeIds);
        if (CollectionUtils.isEmpty(nodeIds)) {
            nodeIds = new ArrayList<>();
            String projectId = event.getProjectId();
            if (StringUtils.isNotEmpty(projectId)) {
                List<String> byProjectId = projectNodeRepository.findProjectNodesByProjectId(projectId);
                if (!CollectionUtils.isEmpty(byProjectId)) {
                    nodeIds.addAll(byProjectId);
                }
            }
        }
        log.info("*** get data sync , filter {} will be send", nodeIds);
        nodeIds.forEach(n -> {
            List<SyncDataDTO> syncDataDTOList = SseSession.sessionTableMap.get(n);
            if (!CollectionUtils.isEmpty(syncDataDTOList)) {
                syncDataDTOList.forEach(s -> {
                    if (s.getTableName().equals(event.getDType())) {
                        try {
                            SseSession.send(n, SyncDataDTO.builder()
                                    .tableName(event.getDType())
                                    .action(event.getAction())
                                    .data(event.getSource()).build());
                        } catch (IOException e) {
                            log.error("data sync error ", e);
                            // if push failed, retry
                            dataSyncDataBufferTemplate.push(event);
                        }
                    }
                });
            }
        });
    }

    @Scheduled(initialDelay = 1000, fixedRate = 3000)
    public void sync() throws InterruptedException {
        //noinspection InfiniteLoopStatement
        while (true) {
            EntityChangeListener.DbChangeEvent e = dataSyncDataBufferTemplate.peek(null);
            sync(e);
            log.info("*** get data sync , start to send *** {} , {} wait to sync", e, dataSyncDataBufferTemplate.size(null));
        }
    }
}