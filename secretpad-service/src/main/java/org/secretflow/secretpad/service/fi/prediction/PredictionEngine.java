/*
 * Copyright 2025 Ant Group Co., Ltd.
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

package org.secretflow.secretpad.service.fi.prediction;

import org.secretflow.secretpad.common.errorcode.FiErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Prediction engine
 * Handles HTTP prediction requests to serving endpoints
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
public class PredictionEngine {
    
    private static final String HTTP_PREFIX = "http://";
    private static final String PREDICTION_API_PATH = "/PredictionService/Predict";
    private static final String HEADER_HOST = "Host";
    private static final String HEADER_KUSCIA_SOURCE = "Kuscia-Source";
    private static final String HEADER_CONTENT_TYPE = "Content-Type";
    private static final String CONTENT_TYPE_JSON = "application/json";
    
    private static final String JSON_FIELD_SERVICE_SPEC = "service_spec";
    private static final String JSON_FIELD_ID = "id";
    private static final String JSON_FIELD_FS_PARAMS = "fs_params";
    private static final String JSON_FIELD_QUERY_DATAS = "query_datas";
    private static final String JSON_FIELD_RESULTS = "results";
    private static final String JSON_FIELD_SCORES = "scores";
    private static final String JSON_FIELD_VALUE = "value";
    
    private static final int CONNECTION_TIMEOUT_MILLIS = 30 * 1000;
    private static final int READ_TIMEOUT_SECONDS = 30;
    private static final int WRITE_TIMEOUT_SECONDS = 60;
    private static final int MAX_RETRIES = 3;
    
    @Value("${secretpad.gateway}")
    private String kusciaLiteGateway;
    
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    private final ObjectMapper objectMapper;
    private final WebClient webClient;
    
    public PredictionEngine() {
        this.objectMapper = new ObjectMapper();
        this.webClient = createOptimizedWebClient();
    }
    
    /**
     * Execute prediction for a batch of input data
     *
     * @param servingId serving ID
     * @param initiatorNodeId initiator node ID
     * @param partnerNodeId partner node ID
     * @param inputData input data list
     * @param servingStatus serving status for endpoint extraction
     * @return prediction results
     */
    public List<String> executePrediction(
            String servingId,
            String initiatorNodeId,
            String partnerNodeId,
            List<String> inputData,
            ServingStatusVO servingStatus) {
        
        // Extract endpoint from serving status
        String endpoint = extractServiceEndpoint(servingStatus, initiatorNodeId);
        
        // Build prediction URL and headers
        String predictionUrl = buildPredictionUrl();
        Map<String, String> headers = buildPredictionHeaders(endpoint);
        
        // Build request body
        Map<String, Object> requestBody = buildPredictionRequestBody(
                servingId, initiatorNodeId, partnerNodeId, inputData);
        
        // Execute prediction with retry
        return executePredictionWithRetry(predictionUrl, headers, requestBody);
    }
    
    /**
     * Build prediction request body
     *
     * @param servingId serving ID
     * @param initiatorNodeId initiator node ID
     * @param partnerNodeId partner node ID
     * @param queryData query data list
     * @return request body map
     */
    public Map<String, Object> buildPredictionRequestBody(
            String servingId,
            String initiatorNodeId,
            String partnerNodeId,
            List<String> queryData) {
        
        Map<String, Object> requestBody = new HashMap<>();
        Map<String, Object> serviceSpec = new HashMap<>();
        serviceSpec.put(JSON_FIELD_ID, servingId);
        requestBody.put(JSON_FIELD_SERVICE_SPEC, serviceSpec);
        
        Map<String, Object> fsParams = new HashMap<>();
        fsParams.put(initiatorNodeId, Map.of(JSON_FIELD_QUERY_DATAS, queryData));
        fsParams.put(partnerNodeId, Map.of(JSON_FIELD_QUERY_DATAS, queryData));
        requestBody.put(JSON_FIELD_FS_PARAMS, fsParams);
        
        return requestBody;
    }
    
    /**
     * Parse prediction response
     *
     * @param response response JSON string
     * @return prediction results
     */
    public List<String> parsePredictionResponse(String response) {
        try {
            List<String> results = new ArrayList<>();
            JsonNode rootNode = objectMapper.readTree(response);
            
            for (JsonNode result : rootNode.path(JSON_FIELD_RESULTS)) {
                for (JsonNode score : result.path(JSON_FIELD_SCORES)) {
                    results.add(score.path(JSON_FIELD_VALUE).asText());
                }
            }
            
            return results;
        } catch (Exception e) {
            log.error("Failed to parse prediction response: {}", e.getMessage(), e);
            throw SecretpadException.of(FiErrorCode.FI_PREDICTION_EXECUTION_FAILED,
                    "Failed to parse prediction response: " + e.getMessage());
        }
    }
    
    // Private helper methods
    
    private String buildPredictionUrl() {
        return HTTP_PREFIX + kusciaLiteGateway + PREDICTION_API_PATH;
    }
    
    private Map<String, String> buildPredictionHeaders(String endpoint) {
        Map<String, String> headers = new HashMap<>();
        headers.put(HEADER_HOST, endpoint);
        headers.put(HEADER_KUSCIA_SOURCE, localNodeId);
        headers.put(HEADER_CONTENT_TYPE, CONTENT_TYPE_JSON);
        return headers;
    }
    
    private String extractServiceEndpoint(ServingStatusVO status, String initiatorNodeId) {
        // Extract endpoint from party statuses
        if (status.getPartyStatuses() == null || status.getPartyStatuses().isEmpty()) {
            throw SecretpadException.of(FiErrorCode.FI_SERVING_ENDPOINT_NOT_FOUND,
                    "Party statuses not available in serving status: " + status.getServingId());
        }
        
        return status.getPartyStatuses().stream()
                .filter(party -> party.getNodeId().equals(initiatorNodeId))
                .findFirst()
                .map(party -> party.getEndpoints().get("service"))
                .orElseThrow(() -> SecretpadException.of(FiErrorCode.FI_SERVING_ENDPOINT_NOT_FOUND,
                        "Service endpoint not found for initiator: " + initiatorNodeId));
    }
    
    private List<String> executePredictionWithRetry(
            String url,
            Map<String, String> headers,
            Map<String, Object> requestBody) {
        
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                log.debug("Executing prediction request, attempt {}/{}", attempt, MAX_RETRIES);
                
                String response = webClient.post()
                        .uri(url)
                        .headers(httpHeaders -> headers.forEach(httpHeaders::set))
                        .bodyValue(requestBody)
                        .retrieve()
                        .onStatus(HttpStatusCode::isError, clientResponse -> {
                            return clientResponse.bodyToMono(String.class)
                                    .flatMap(errorBody -> {
                                        String errorMsg = String.format("HTTP %d: %s",
                                                clientResponse.statusCode().value(), errorBody);
                                        return Mono.error(new RuntimeException(errorMsg));
                                    });
                        })
                        .bodyToMono(String.class)
                        .block();
                
                List<String> predictions = parsePredictionResponse(response);
                
                if (predictions == null || predictions.isEmpty()) {
                    log.warn("Empty prediction response on attempt {}", attempt);
                    if (attempt == MAX_RETRIES) {
                        throw new RuntimeException("All prediction attempts returned empty results");
                    }
                    continue;
                }
                
                log.debug("Prediction request successful on attempt {}, received {} predictions",
                        attempt, predictions.size());
                return predictions;
                
            } catch (Exception e) {
                log.warn("Prediction attempt {}/{} failed: {}", attempt, MAX_RETRIES, e.getMessage());
                
                if (attempt == MAX_RETRIES) {
                    throw SecretpadException.of(FiErrorCode.FI_PREDICTION_EXECUTION_FAILED,
                            String.format("Prediction failed after %d attempts: %s", MAX_RETRIES, e.getMessage()));
                }
                
                // Exponential backoff with jitter
                try {
                    long backoffMs = (long) (Math.pow(2, attempt - 1) * 1000 + Math.random() * 1000);
                    Thread.sleep(Math.min(backoffMs, 10000)); // Cap at 10 seconds
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw SecretpadException.of(FiErrorCode.FI_PREDICTION_EXECUTION_FAILED,
                            "Prediction retry interrupted");
                }
            }
        }
        
        throw SecretpadException.of(FiErrorCode.FI_PREDICTION_EXECUTION_FAILED,
                "Prediction execution failed - should not reach here");
    }
    
    private static WebClient createOptimizedWebClient() {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECTION_TIMEOUT_MILLIS)
                .doOnConnected(conn -> conn
                        .addHandlerLast(new ReadTimeoutHandler(READ_TIMEOUT_SECONDS))
                        .addHandlerLast(new WriteTimeoutHandler(WRITE_TIMEOUT_SECONDS)));
        
        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}



