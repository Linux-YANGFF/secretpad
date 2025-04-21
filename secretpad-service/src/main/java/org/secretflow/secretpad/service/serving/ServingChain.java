package org.secretflow.secretpad.service.serving;

import java.util.List;

import org.secretflow.secretpad.service.serving.chain.AbstractServingHandler;
import org.secretflow.secretpad.service.serving.context.ServingContext;
import org.secretflow.secretpad.service.serving.context.ServingContextDTO;

/**
 * 服务责任链 - 按顺序执行服务处理器
 *
 * @author yangfangfan
 * @date 2025/04/18
 */
public class ServingChain {
    private final AbstractServingHandler handler;

    /**
     * 构建服务责任链
     *
     * @param servingHandlers 所有服务处理器列表
     */
    public ServingChain(List<AbstractServingHandler> servingHandlers) {
        AbstractServingHandler.Builder builder = new AbstractServingHandler.Builder();
        servingHandlers.forEach(builder::addHandler);
        handler = builder.build();
    }

    /**
     * 执行服务处理 - 使用上下文数据传输对象
     *
     * @param context 服务上下文DTO
     * @return 处理后的服务上下文DTO
     */
    public ServingContextDTO proceed(ServingContextDTO context) {
        handler.doHandler(context);
        return context;
    }
    
    /**
     * 执行服务处理 - 使用上下文线程变量
     * 
     * @return 处理后的服务上下文DTO
     */
    public ServingContextDTO proceed() {
        ServingContextDTO context = createContextFromThreadLocal();
        handler.doHandler(context);
        return context;
    }
    
    /**
     * 从线程本地变量创建上下文DTO
     */
    private ServingContextDTO createContextFromThreadLocal() {
        return ServingContextDTO.builder()
                .projectId(ServingContext.getProjectId())
                .modelId(ServingContext.getModelId())
                .servingId(ServingContext.getServingId())
                .partyConfigs(ServingContext.getPartyConfigs())
                .initiatorNodeId(ServingContext.getInitiatorNodeId())
                .partnerNodeId(ServingContext.getPartnerNodeId())
                .servingStatus(ServingContext.getServingStatus())
                .dataList(ServingContext.getDataList())
                .joinId(ServingContext.getJoinId())
                .resultName(ServingContext.getResultName())
                .build();
    }
} 