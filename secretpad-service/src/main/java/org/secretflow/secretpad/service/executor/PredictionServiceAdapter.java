package org.secretflow.secretpad.service.executor;

import java.util.List;
import java.util.Map;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 预测服务接口 - 解耦循环依赖
 */
public interface PredictionServiceAdapter {
    
    // 获取基础URL
    String getBaseUrl();
    
    // 创建WebClient
    WebClient createWebClient(String baseUrl);
    
    // 构建请求体
    Map<String, Object> buildPredictionRequestBody(String servingId, String initiatorNodeId, 
                                             String otherNodeId, List<String> queryData);
    
    // 解析响应
    List<String> parsePredictionResponse(String response) throws Exception;
    
    // 获取API路径
    String getPredictionApiPath();
    
    // 获取请求头
    String getHeaderHost();
    String getHeaderKusciaSource();
    String getHeaderContentType();
    String getContentTypeJson();
}
