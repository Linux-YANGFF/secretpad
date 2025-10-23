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

package org.secretflow.secretpad.service.log;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Admin log parameters model
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Data
@Builder
@Slf4j
public class AdminLogParams {
    
    /**
     * User identifier
     */
    private String userId;
    
    /**
     * Operation type (CREATE, UPDATE, DELETE, QUERY, etc.)
     */
    private String operationType;
    
    /**
     * Result status (SUCCESS, FAILED)
     */
    private String resultStatus;
    
    /**
     * Client IP address
     */
    private String clientIp;
    
    /**
     * Module name
     */
    private String module;
    
    /**
     * Request path (HTTP URI)
     */
    private String requestPath;
    
    /**
     * Request parameters in JSON format
     */
    private String requestParams;
    
    /**
     * Response data in JSON format
     */
    private String responseData;
    
    /**
     * Session identifier
     */
    private String sessionId;
    
    /**
     * Build request parameters JSON from request object
     * 
     * @param request request object (can be a DTO or a Map)
     * @param sensitiveFields field names to mask (e.g., "password", "token")
     * @return JSON string of request parameters
     */
    @SuppressWarnings("unchecked")
    public static String buildParamsFromRequest(Object request, String... sensitiveFields) {
        if (request == null) {
            return "{}";
        }
        
        try {
            // Build set of sensitive field names (case-insensitive)
            java.util.Set<String> sensitiveSet = new java.util.HashSet<>();
            if (sensitiveFields != null) {
                for (String field : sensitiveFields) {
                    sensitiveSet.add(field.toLowerCase());
                }
            }
            
            Map<String, Object> paramMap = new HashMap<>();
            
            // Handle Map directly (for method with multiple parameters)
            if (request instanceof Map) {
                Map<String, Object> sourceMap = (Map<String, Object>) request;
                for (Map.Entry<String, Object> entry : sourceMap.entrySet()) {
                    String fieldName = entry.getKey();
                    boolean isSensitive = isSensitiveField(fieldName, sensitiveSet);
                    paramMap.put(fieldName, isSensitive ? "***" : entry.getValue());
                }
            } else {
                // Handle DTO object using reflection
                Class<?> clazz = request.getClass();
                
                // Try all getter methods
                for (Method method : clazz.getMethods()) {
                    String methodName = method.getName();
                    if (methodName.startsWith("get") && !methodName.equals("getClass") 
                            && method.getParameterCount() == 0) {
                        
                        String fieldName = methodName.substring(3);
                        fieldName = fieldName.substring(0, 1).toLowerCase() + fieldName.substring(1);
                        
                        boolean isSensitive = isSensitiveField(fieldName, sensitiveSet);
                        
                        try {
                            Object value = method.invoke(request);
                            if (isSensitive) {
                                paramMap.put(fieldName, "***");
                            } else {
                                paramMap.put(fieldName, value);
                            }
                        } catch (Exception e) {
                            log.trace("Failed to invoke getter: {}", methodName);
                        }
                    }
                }
            }
            
            // Convert to JSON
            ObjectMapper objectMapper = new ObjectMapper();
            return objectMapper.writeValueAsString(paramMap);
            
        } catch (Exception e) {
            log.warn("Failed to build params from request: {}", e.getMessage());
            return "{}";
        }
    }
    
    private static boolean isSensitiveField(String fieldName, java.util.Set<String> sensitiveSet) {
        String fieldNameLower = fieldName.toLowerCase();
        for (String sensitiveField : sensitiveSet) {
            if (fieldNameLower.contains(sensitiveField)) {
                return true;
            }
        }
        return false;
    }
}

