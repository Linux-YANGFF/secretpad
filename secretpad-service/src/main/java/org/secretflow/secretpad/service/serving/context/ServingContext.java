package org.secretflow.secretpad.service.serving.context;

import org.secretflow.secretpad.service.model.model.PredictModelServingRequest;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

/**
 * 服务上下文类 - 用于在责任链之间传递服务信息
 *
 * @author yangfangfan
 * @date 2025/04/18
 */
@Slf4j
public class ServingContext {
    private static final ThreadLocal<Context> CONTEXT = new ThreadLocal<>();

    /**
     * 获取上下文
     */
    private static Context getContext() {
        Context context = CONTEXT.get();
        if (context == null) {
            context = new Context();
            CONTEXT.set(context);
        }
        return context;
    }

    /**
     * 清除上下文
     */
    public static void remove() {
        CONTEXT.remove();
    }

    /**
     * 设置项目ID
     */
    public static void setProjectId(String projectId) {
        getContext().setProjectId(projectId);
    }

    /**
     * 获取项目ID
     */
    public static String getProjectId() {
        return getContext().getProjectId();
    }

    /**
     * 设置模型ID
     */
    public static void setModelId(String modelId) {
        getContext().setModelId(modelId);
    }

    /**
     * 获取模型ID
     */
    public static String getModelId() {
        return getContext().getModelId();
    }

    /**
     * 设置服务ID
     */
    public static void setServingId(String servingId) {
        getContext().setServingId(servingId);
    }

    /**
     * 获取服务ID
     */
    public static String getServingId() {
        return getContext().getServingId();
    }

    /**
     * 设置参与方配置
     */
    public static void setPartyConfigs(List<PredictModelServingRequest.PartyConfig> partyConfigs) {
        getContext().setPartyConfigs(partyConfigs);
    }

    /**
     * 获取参与方配置
     */
    public static List<PredictModelServingRequest.PartyConfig> getPartyConfigs() {
        return getContext().getPartyConfigs();
    }

    /**
     * 设置发起方节点ID
     */
    public static void setInitiatorNodeId(String initiatorNodeId) {
        getContext().setInitiatorNodeId(initiatorNodeId);
    }

    /**
     * 获取发起方节点ID
     */
    public static String getInitiatorNodeId() {
        return getContext().getInitiatorNodeId();
    }

    /**
     * 设置参与方节点ID
     */
    public static void setPartnerNodeId(String partnerNodeId) {
        getContext().setPartnerNodeId(partnerNodeId);
    }

    /**
     * 获取参与方节点ID
     */
    public static String getPartnerNodeId() {
        return getContext().getPartnerNodeId();
    }

    /**
     * 设置服务状态
     */
    public static void setServingStatus(ServingStatusVO servingStatus) {
        getContext().setServingStatus(servingStatus);
    }

    /**
     * 获取服务状态
     */
    public static ServingStatusVO getServingStatus() {
        return getContext().getServingStatus();
    }

    /**
     * 设置数据列表
     */
    public static void setDataList(List<String> dataList) {
        getContext().setDataList(dataList);
    }

    /**
     * 获取数据列表
     */
    public static List<String> getDataList() {
        return getContext().getDataList();
    }

    /**
     * 设置连接ID
     */
    public static void setJoinId(String joinId) {
        getContext().setJoinId(joinId);
    }

    /**
     * 获取连接ID
     */
    public static String getJoinId() {
        return getContext().getJoinId();
    }

    /**
     * 设置结果名称
     */
    public static void setResultName(String resultName) {
        getContext().setResultName(resultName);
    }

    /**
     * 获取结果名称
     */
    public static String getResultName() {
        return getContext().getResultName();
    }


    /**
     * 上下文数据
     */
    @Data
    private static class Context {
        // 项目ID
        private String projectId;
        
        // 模型ID
        private String modelId;
        
        // 服务ID
        private String servingId;
        
        // 参与方配置
        private List<PredictModelServingRequest.PartyConfig> partyConfigs;
        
        // 发起方节点ID
        private String initiatorNodeId;
        
        // 参与方节点ID
        private String partnerNodeId;
        
        // 服务状态
        private ServingStatusVO servingStatus;
        
        // 数据列表
        private List<String> dataList;
        
        // 连接ID
        private String joinId;
        
        // 结果名称
        private String resultName;
    }
} 