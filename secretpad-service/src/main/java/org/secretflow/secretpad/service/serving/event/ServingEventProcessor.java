package org.secretflow.secretpad.service.serving.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.secretflow.secretpad.common.errorcode.ServingErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.i18n.MessageResolver;
import org.secretflow.secretpad.manager.integration.serving.AbstractKusciaServingManager.KusciaServingEvent;
import org.secretflow.secretpad.persistence.repository.NodeRepository;
import org.secretflow.secretpad.persistence.repository.ProjectModelServiceRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;
import org.secretflow.secretpad.persistence.entity.NodeDO;

import org.secretflow.v1alpha1.kusciaapi.Serving;
import org.secretflow.v1alpha1.kusciaapi.Serving.QueryServingResponseData;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 服务事件处理器
 * 管理服务状态回调，支持异步事件监听和状态查询
 *
 * @author yangfangfan
 * @date 2025/04/18
 */
@Slf4j
@Component
public class ServingEventProcessor {

    @Autowired
    private KusciaGrpcClientAdapter kusciaGrpcClientAdapter;
    
    @Autowired
    private ProjectModelServiceRepository projectModelServiceRepository;
    
    @Autowired
    private NodeRepository nodeRepository;
    
    @Autowired
    private EnvService envService;
    
    @Value("${secretpad.serving.ready-timeout-seconds:180}")
    private int serviceReadyTimeoutSeconds;
    
    @Value("${secretpad.serving.check-interval-millis:3000}")
    private int checkIntervalMillis;
    
    // 服务状态回调处理器
    private final Map<String, ServingStatusCallback> callbackMap = new ConcurrentHashMap<>();
    
    // 定时任务执行器
    private final ScheduledExecutorService scheduler = new ScheduledThreadPoolExecutor(2);
    
    // 正在监控的服务ID集合
    private final Map<String, AtomicBoolean> monitoringServings = new ConcurrentHashMap<>();
    
    // 常量定义
    private static final String SERVICE_STATUS_AVAILABLE = "Available";

    /**
     * 注册服务状态回调
     * @param servingId 服务ID
     * @param callback 状态回调
     * @param timeoutSeconds 超时时间(秒)
     * @return CompletableFuture<ServingStatusVO> 状态结果Future
     */
    public CompletableFuture<ServingStatusVO> registerStatusCallback(
            String servingId, 
            Consumer<ServingStatusVO> callback,
            int timeoutSeconds) {
        
        if (timeoutSeconds <= 0) {
            timeoutSeconds = serviceReadyTimeoutSeconds;
        }
        
        log.info("注册服务状态回调: servingId={}, timeout={}s", servingId, timeoutSeconds);
        
        CompletableFuture<ServingStatusVO> future = new CompletableFuture<>();
        ServingStatusCallback statusCallback = new ServingStatusCallback(callback, future, timeoutSeconds);
        callbackMap.put(servingId, statusCallback);
        
        // 如果尚未监控该服务，启动监控
        if (!monitoringServings.containsKey(servingId)) {
            startMonitoring(servingId, timeoutSeconds);
        }
        
        return future;
    }
    
    /**
     * 取消服务状态回调注册
     * @param servingId 服务ID
     */
    public void unregisterStatusCallback(String servingId) {
        log.info("取消服务状态回调注册: servingId={}", servingId);
        callbackMap.remove(servingId);
        
        AtomicBoolean monitoring = monitoringServings.get(servingId);
        if (monitoring != null) {
            monitoring.set(false);
            monitoringServings.remove(servingId);
        }
    }
    
    /**
     * 监听Kuscia服务事件
     */
    @Async
    @EventListener
    public void onServingEvent(KusciaServingEvent event) {
        String servingId = event.getServingId();
        String action = event.getAction();
        
        log.debug("收到服务事件: servingId={}, action={}", servingId, action);
        
        // 对于创建和更新事件，需要主动查询服务状态
        if ("create".equals(action) || "update".equals(action)) {
            queryAndProcessServingStatus(servingId);
        }
        // 对于删除事件，通知相关回调服务已删除
        else if ("delete".equals(action)) {
            ServingStatusCallback callback = callbackMap.get(servingId);
            if (callback != null) {
                ServingStatusVO status = ServingStatusVO.builder()
                        .servingId(servingId)
                        .state("Deleted")
                        .available(false)
                        .build();
                
                try {
                    callback.getCallback().accept(status);
                    callback.getFuture().complete(status);
                } catch (Exception e) {
                    log.error("处理服务删除事件异常: servingId={}", servingId, e);
                } finally {
                    unregisterStatusCallback(servingId);
                }
            }
        }
    }
    
    /**
     * 启动服务状态监控
     */
    private void startMonitoring(String servingId, int timeoutSeconds) {
        AtomicBoolean monitoring = new AtomicBoolean(true);
        monitoringServings.put(servingId, monitoring);
        
        // 计算轮询次数
        final int maxPollCount = (timeoutSeconds * 1000) / checkIntervalMillis;
        final AtomicBoolean serviceReady = new AtomicBoolean(false);
        final AtomicBoolean taskCompleted = new AtomicBoolean(false);
        
        // 启动定时轮询任务
        scheduler.scheduleAtFixedRate(() -> {
            // 如果已取消监控或服务已就绪，结束轮询
            if (!monitoring.get() || serviceReady.get() || taskCompleted.get()) {
                return;
            }
            
            try {
                queryAndProcessServingStatus(servingId);
            } catch (Exception e) {
                log.error("查询服务状态异常: servingId={}", servingId, e);
            }
        }, 0, checkIntervalMillis, TimeUnit.MILLISECONDS);
        
        // 设置超时任务
        scheduler.schedule(() -> {
            if (!serviceReady.get() && monitoring.get()) {
                log.warn("服务状态查询超时: servingId={}, timeout={}s", servingId, timeoutSeconds);
                taskCompleted.set(true);
                
                ServingStatusCallback callback = callbackMap.get(servingId);
                if (callback != null) {
                    callback.getFuture().completeExceptionally(
                            SecretpadException.of(ServingErrorCode.SERVING_TIMEOUT));
                    unregisterStatusCallback(servingId);
                }
            }
        }, timeoutSeconds, TimeUnit.SECONDS);
    }
    
    /**
     * 查询服务状态并处理结果
     */
    private void queryAndProcessServingStatus(String servingId) {
        ServingStatusCallback callback = callbackMap.get(servingId);
        if (callback == null) {
            return;
        }
        
        try {
            // 从数据库获取服务信息
            var servingOpt = projectModelServiceRepository.findById(servingId);
            if (servingOpt.isEmpty()) {
                log.warn("服务记录不存在: servingId={}", servingId);
                return;
            }
            
            var serving = servingOpt.get();
            String initiator = serving.getInitiator();
            
            // 查询Kuscia API
            Serving.QueryServingRequest queryRequest = Serving.QueryServingRequest.newBuilder()
                    .setServingId(servingId)
                    .build();
            
            Serving.QueryServingResponse response;
            if (envService.isAutonomy()) {
                response = kusciaGrpcClientAdapter.queryServing(queryRequest, initiator);
            } else {
                response = kusciaGrpcClientAdapter.queryServing(queryRequest);
            }
            
            if (response.getStatus().getCode() != 0 || !response.hasData()) {
                log.warn("查询服务状态失败: servingId={}, code={}, message={}", 
                        servingId, response.getStatus().getCode(), response.getStatus().getMessage());
                return;
            }
            
            // 转换为状态VO
            ServingStatusVO status = buildServingStatusVO(servingId, response.getData());
            
            // 调用回调处理状态
            callback.getCallback().accept(status);
            
            // 如果服务可用，完成Future
            if (status.isAvailable()) {
                log.info("服务已就绪: servingId={}", servingId);
                callback.getFuture().complete(status);
                unregisterStatusCallback(servingId);
            }
        } catch (Exception e) {
            log.error("查询服务状态异常: servingId={}", servingId, e);
        }
    }

    /**
     * 构建服务状态对象
     */
    private ServingStatusVO buildServingStatusVO(String servingId, QueryServingResponseData responseData) {
        // 从响应数据中获取状态详情
        Serving.ServingStatusDetail status = responseData.getStatus();
        
        // 记录状态详情
        log.debug("服务状态详情: servingId={}, state={}, message={}, createTime={}, partyStatusesCount={}", 
                servingId, status.getState(), status.getMessage(), status.getCreateTime(), 
                status.getPartyStatusesCount());
        
        // 判断服务是否可用
        boolean available = SERVICE_STATUS_AVAILABLE.equals(status.getState());
        String state = status.getState();
        
        if (state == null || state.isEmpty()) {
            log.warn("服务状态为空: servingId={}", servingId);
            state = "Pending"; // 设置默认状态
        }
        
        // 构建参与方状态列表
        List<ServingStatusVO.PartyStatus> partyStatuses = new ArrayList<>();
        for (Serving.PartyServingStatus partyStatus : status.getPartyStatusesList()) {
            String nodeId = partyStatus.getDomainId();
            String partyState = partyStatus.getState();
            
            log.debug("参与方状态: servingId={}, nodeId={}, state={}, endpointsCount={}", 
                    servingId, nodeId, partyState, partyStatus.getEndpointsCount());
            
            // 提取端点信息
            Map<String, String> endpoints = new HashMap<>();
            for (Serving.ServingPartyEndpoint endpoint : partyStatus.getEndpointsList()) {
                endpoints.put(endpoint.getPortName(), endpoint.getEndpoint());
                log.debug("服务端点: servingId={}, nodeId={}, portName={}, endpoint={}", 
                        servingId, nodeId, endpoint.getPortName(), endpoint.getEndpoint());
            }
            
            // 获取节点名称
            NodeDO nodeDO = nodeRepository.findByNodeId(nodeId);
            String nodeName = (nodeDO != null) ? nodeDO.getName() : nodeId;
            
            ServingStatusVO.PartyStatus partyStatusVO = ServingStatusVO.PartyStatus.builder()
                    .nodeId(nodeId)
                    .state(partyState)
                    .nodeName(nodeName)
                    .endpoints(endpoints)
                    .build();
            
            partyStatuses.add(partyStatusVO);
        }
        
        return ServingStatusVO.builder()
                .servingId(servingId)
                .state(state)
                .available(available)
                .createTime(status.getCreateTime())
                .partyStatuses(partyStatuses)
                .build();
    }
    
    /**
     * 服务状态回调包装类
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    private static class ServingStatusCallback {
        // 状态回调
        private Consumer<ServingStatusVO> callback;
        // 结果Future
        private CompletableFuture<ServingStatusVO> future;
        // 超时时间(秒)
        private int timeoutSeconds;
    }
}
