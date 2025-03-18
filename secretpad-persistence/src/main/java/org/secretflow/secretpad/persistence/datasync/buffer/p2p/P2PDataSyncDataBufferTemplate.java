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

package org.secretflow.secretpad.persistence.datasync.buffer.p2p;

import org.secretflow.secretpad.common.util.UniqueLinkedBlockingQueue;
import org.secretflow.secretpad.persistence.datasync.buffer.DataSyncDataBufferTemplate;
import org.secretflow.secretpad.persistence.datasync.event.P2pDataSyncSendEvent;
import org.secretflow.secretpad.persistence.datasync.listener.EntityChangeListener;
import org.secretflow.secretpad.persistence.datasync.producer.p2p.P2pDataSyncProducerTemplate;
import org.secretflow.secretpad.persistence.entity.BaseAggregationRoot;
import org.secretflow.secretpad.persistence.model.DbChangeAction;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.compress.utils.IOUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;
import org.springframework.util.ResourceUtils;

import java.io.*;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * @author yutu
 * @date 2023/12/10
 */
@Slf4j
@RequiredArgsConstructor
public class P2PDataSyncDataBufferTemplate extends DataSyncDataBufferTemplate {

    private final Object lock = new Object();
    private final ApplicationEventPublisher applicationEventPublisher;
    @Value("${secretpad.sync-path:./config/sync/}")
    @Setter
    private String syncPath;

    /**
     * push data at end of buffer
     *
     * @param event
     */
    @Override
    public void push(EntityChangeListener.DbChangeEvent<BaseAggregationRoot> event) {
        List<String> nodeIds = event.getNodeIds();
        if (CollectionUtils.isEmpty(nodeIds)) {
            return;
        }

        StackTraceElement[] stackTrace = Thread.currentThread().getStackTrace();
        StringBuilder caller = new StringBuilder();
        for (int i = 2; i < Math.min(6, stackTrace.length); i++) {
            caller.append("\n  at ").append(stackTrace[i]);
        }
        log.info("数据同步事件push源头: {}, 事件类型: {}, 实体类型: {}, 节点列表: {}{}", 
            stackTrace[2], event.getAction(), event.getSource().getClass().getSimpleName(), 
            nodeIds, caller);
        nodeIds.forEach(nodeId -> {
            if (nodeId.equals(P2pDataSyncProducerTemplate.instId)) {
                return;
            }
            event.setDstNode(nodeId);
            log.info("p2pDayaSyncDataBufferTemplate push data {} {}", nodeId, event);
            UniqueLinkedBlockingQueue<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>> queue = QUEUE_MAP.getOrDefault(nodeId, new UniqueLinkedBlockingQueue<>());
            Iterator<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>> iterator = queue.iterator();
            while (iterator.hasNext()) {
                EntityChangeListener.DbChangeEvent<BaseAggregationRoot> next = iterator.next();
                BaseAggregationRoot nextSource = next.getSource();
                BaseAggregationRoot eventSource = event.getSource();
                if (ObjectUtils.isEmpty(nextSource.getId()) || ObjectUtils.isEmpty(eventSource.getId())) {
                    continue;
                }
                if (next.getAction().equals(DbChangeAction.UPDATE.val) && next.getDType().equals(event.getDType()) && nextSource.getId().equals(eventSource.getId())) {
                    iterator.remove();
                    log.info("data sync queue remove some update db action {}", iterator);
                }
            }
            try {
                queue.put(event);
            } catch (InterruptedException e) {
                log.error("p2pDayaSyncDataBufferTemplate push data error", e);
            }
            QUEUE_MAP.put(nodeId, queue);
            endurance(nodeId);
            applicationEventPublisher.publishEvent(new P2pDataSyncSendEvent(this, nodeId));
        });
    }

    /**
     * 从缓冲区获取数据（不移除）
     * 当 nodeId 为 null 时，尝试从任一队列获取一条数据
     */
    @Override
    public EntityChangeListener.DbChangeEvent<BaseAggregationRoot> peek(String nodeId) throws InterruptedException {
        // 当 nodeId 为 null 时，尝试从任何一个非空队列中获取数据
        if (nodeId == null) {
            // 如果没有队列，返回 null
            if (QUEUE_MAP.isEmpty()) {
                log.debug("数据同步缓冲区为空，没有可用队列");
                return null;
            }
            
            // 尝试从任意一个非空队列中获取数据
            for (Map.Entry<String, UniqueLinkedBlockingQueue<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>>> entry : QUEUE_MAP.entrySet()) {
                UniqueLinkedBlockingQueue<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>> queue = entry.getValue();
                if (queue != null && !queue.isEmpty()) {
                    log.debug("从节点 {} 队列中获取同步数据", entry.getKey());
                    return queue.peek();
                }
            }
            
            return null;
        }
        
        // 获取指定节点的队列
        UniqueLinkedBlockingQueue<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>> queue =
                QUEUE_MAP.getOrDefault(nodeId, null);
        
        // 如果队列不存在或为空，返回 null
        if (ObjectUtils.isEmpty(queue) || queue.isEmpty()) {
            log.debug("节点 {} 的数据同步队列为空", nodeId);
            return null;
        }
        
        return queue.peek();
    }

    /**
     * pop data at first of buffer
     *
     * @param nodeId
     */
    @Override
    public EntityChangeListener.DbChangeEvent<BaseAggregationRoot> poll(String nodeId) throws InterruptedException {
        UniqueLinkedBlockingQueue<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>> queue =
                QUEUE_MAP.getOrDefault(nodeId, null);
        return ObjectUtils.isEmpty(queue) ? null : queue.poll();
    }

    @Override
    public int size(String nodeId) {
        UniqueLinkedBlockingQueue<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>> queue =
                QUEUE_MAP.getOrDefault(nodeId, null);
        return ObjectUtils.isEmpty(queue) ? 0 : queue.size();
    }

    @Override
    public void commit(String nodeId, EntityChangeListener.DbChangeEvent<BaseAggregationRoot> event) {
        UniqueLinkedBlockingQueue<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>> queue =
                QUEUE_MAP.getOrDefault(nodeId, null);
        queue.remove(event);
        endurance(nodeId);
        log.info("{} commit {}", nodeId, event);
    }

    @Override
    public void endurance(String nodeId) {
        UniqueLinkedBlockingQueue<EntityChangeListener.DbChangeEvent<BaseAggregationRoot>> queue =
                QUEUE_MAP.getOrDefault(nodeId, null);
        synchronized (lock) {
            if (queue != null) {
                try {
                    serializableWrite(nodeId, queue);
                } catch (Exception e) {
                    log.error("serializableWrite error", e);
                }
            }
        }
    }

    @PostConstruct
    public void init() throws IOException {
        File file = ResourceUtils.getFile(syncPath);
        File[] files = file.listFiles();
        if (files == null) {
            return;
        }
        for (File f : files) {
            if (f.isFile()) {
                String nodeId = f.getName();
                QUEUE_MAP.put(nodeId, serializableRead(nodeId));
                applicationEventPublisher.publishEvent(new P2pDataSyncSendEvent(this, nodeId));
            }
        }
    }

    public void serializableWrite(String nodeId, UniqueLinkedBlockingQueue queue) throws IOException {
        log.info("serializableWrite ---{}", queue.size());
        ObjectOutputStream os = null;
        File file = ResourceUtils.getFile(syncPath + nodeId);
        if (!file.exists() && file.getParentFile().mkdirs() && !file.createNewFile()) {
            log.error("create serializableWrite file error");
        }
        try {
            os = new ObjectOutputStream(new FileOutputStream(file));
            os.writeObject(queue);
        } finally {
            IOUtils.closeQuietly(os);
        }
    }

    public UniqueLinkedBlockingQueue serializableRead(String nodeId) throws IOException {
        ObjectInputStream in = null;
        UniqueLinkedBlockingQueue queue = new UniqueLinkedBlockingQueue();
        File file = ResourceUtils.getFile(syncPath + nodeId);
        if (!file.exists()) {
            return null;
        }
        try {
            in = new ObjectInputStream(new FileInputStream(file));
            queue = (UniqueLinkedBlockingQueue) in.readObject();
        } catch (Exception e) {
            log.error("serializableRead error ", e);
        } finally {
            IOUtils.closeQuietly(in);
        }
        log.info("serializableRead ---{} {}", nodeId, queue.size());
        return queue;
    }

}