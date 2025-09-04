package org.secretflow.secretpad.service.log;

import lombok.Builder;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 管理日志参数类 - 封装所有可能需要记录的管理日志字段
 * 
 * @author yangfangfan
 * @date 2025/05/18
 */
@Data
@Builder
public class AdminLogParams {
    
    /**
     * 操作类型，如CREATE、UPDATE、DELETE等
     */
    @Builder.Default
    private String operationType = "";
    
    /**
     * 操作结果状态，如SUCCESS、FAILED等
     */
    @Builder.Default
    private String resultStatus = "SUCCESS";
    
    /**
     * 客户端IP地址
     */
    @Builder.Default
    private String clientIp = "";
    
    /**
     * 所属模块，如USER、PROJECT、JOB等
     */
    @Builder.Default
    private String module = "";
    
    /**
     * 请求路径
     */
    @Builder.Default
    private String requestPath = "";
    
    /**
     * 请求参数
     */
    @Builder.Default
    private String requestParams = "";
    
    /**
     * 会话ID
     */
    @Builder.Default
    private String sessionId = "";
    
    /**
     * 创建一个成功状态的日志参数对象
     */
    public static AdminLogParams success() {
        return AdminLogParams.builder()
                .resultStatus("SUCCESS")
                .build();
    }
    
    /**
     * 创建一个失败状态的日志参数对象
     */
    public static AdminLogParams failed() {
        return AdminLogParams.builder()
                .resultStatus("FAILED")
                .build();
    }
    
    /**
     * 创建一个带有操作类型和模块的成功状态日志参数对象
     */
    public static AdminLogParams success(String operationType, String module) {
        return AdminLogParams.builder()
                .operationType(operationType)
                .module(module)
                .resultStatus("SUCCESS")
                .build();
    }
    
    /**
     * 创建一个带有操作类型和模块的失败状态日志参数对象
     */
    public static AdminLogParams failed(String operationType, String module) {
        return AdminLogParams.builder()
                .operationType(operationType)
                .module(module)
                .resultStatus("FAILED")
                .build();
    }
    
    /**
     * 链式方法：设置操作类型
     */
    public AdminLogParams withOperationType(String operationType) {
        this.operationType = operationType;
        return this;
    }
    
    /**
     * 链式方法：设置结果状态
     */
    public AdminLogParams withResultStatus(String resultStatus) {
        this.resultStatus = resultStatus;
        return this;
    }
    
    /**
     * 链式方法：设置模块
     */
    public AdminLogParams withModule(String module) {
        this.module = module;
        return this;
    }
    
    /**
     * 链式方法：设置客户端IP
     */
    public AdminLogParams withClientIp(String clientIp) {
        this.clientIp = clientIp;
        return this;
    }
    
    /**
     * 链式方法：设置请求路径
     */
    public AdminLogParams withRequestPath(String requestPath) {
        this.requestPath = requestPath;
        return this;
    }
    
    /**
     * 链式方法：设置请求参数
     */
    public AdminLogParams withRequestParams(String requestParams) {
        this.requestParams = requestParams;
        return this;
    }
    
    /**
     * 链式方法：设置请求参数 - Map版本
     * 将Map转换为格式化的参数字符串，如：key1=value1;key2=value2
     * 
     * @param paramsMap 请求参数Map
     * @return 当前对象
     */
    public AdminLogParams withRequestParams(Map<String, Object> paramsMap) {
        if (paramsMap != null && !paramsMap.isEmpty()) {
            this.requestParams = paramsMap.entrySet().stream()
                    .map(entry -> entry.getKey() + "=" + 
                         (entry.getValue() != null ? entry.getValue().toString() : "null"))
                    .collect(Collectors.joining(";"));
        }
        return this;
    }
    
    /**
     * 链式方法：添加单个请求参数
     * 
     * @param key 参数名
     * @param value 参数值
     * @return 当前对象
     */
    public AdminLogParams addRequestParam(String key, Object value) {
        String param = key + "=" + (value != null ? value.toString() : "null");
        
        if (this.requestParams == null || this.requestParams.isEmpty()) {
            this.requestParams = param;
        } else {
            this.requestParams += ";" + param;
        }
        
        return this;
    }
    
    /**
     * 链式方法：设置会话ID
     */
    public AdminLogParams withSessionId(String sessionId) {
        this.sessionId = sessionId;
        return this;
    }
    
    /**
     * Parameter extraction strategy interface
     */
    private interface ParameterExtractor {
        /**
         * Extract parameters from request object
         * 
         * @param request request object
         * @param excludeFields fields to exclude
         * @return extracted parameters map
         */
        Map<String, Object> extractParameters(Object request, java.util.Set<String> excludeFields);
    }
    
    /**
     * Reflection-based parameter extractor
     */
    private static class ReflectionParameterExtractor implements ParameterExtractor {
        
        @Override
        public Map<String, Object> extractParameters(Object request, java.util.Set<String> excludeFields) {
            Map<String, Object> result = new LinkedHashMap<>();
            
            java.lang.reflect.Method[] methods = request.getClass().getMethods();
            
            for (java.lang.reflect.Method method : methods) {
                if (isValidGetterMethod(method)) {
                    String fieldName = extractFieldName(method.getName());
                    
                    if (!excludeFields.contains(fieldName)) {
                        extractFieldValue(method, request, fieldName, result);
                    }
                }
            }
            
            return result;
        }
        
        /**
         * Check if method is a valid getter method
         * 
         * @param method method to check
         * @return true if valid getter method
         */
        private boolean isValidGetterMethod(java.lang.reflect.Method method) {
            String methodName = method.getName();
            return methodName.startsWith("get") && 
                   methodName.length() > 3 && 
                   method.getParameterCount() == 0 && 
                   !methodName.equals("getClass");
        }
        
        /**
         * Extract field name from getter method name
         * 
         * @param methodName getter method name
         * @return field name
         */
        private String extractFieldName(String methodName) {
            return methodName.substring(3, 4).toLowerCase() + methodName.substring(4);
        }
        
        /**
         * Extract field value using reflection
         * 
         * @param method getter method
         * @param request request object
         * @param fieldName field name
         * @param result result map to store extracted value
         */
        private void extractFieldValue(java.lang.reflect.Method method, Object request, 
                                     String fieldName, Map<String, Object> result) {
            try {
                Object value = method.invoke(request);
                if (value != null) {
                    result.put(fieldName, formatValue(value));
                }
            } catch (Exception e) {
                // Ignore reflection exceptions
            }
        }
        
        /**
         * Format value based on its type
         * 
         * @param value value to format
         * @return formatted value
         */
        private Object formatValue(Object value) {
            if (value instanceof java.util.Collection || value.getClass().isArray()) {
                return value.toString();
            }
            return value;
        }
    }
    
    /**
     * Parameter string builder
     */
    private static class ParameterStringBuilder {
        
        /**
         * Build parameter string from parameters map
         * 
         * @param parameters parameters map
         * @return formatted parameter string
         */
        public String buildParameterString(Map<String, Object> parameters) {
            return parameters.entrySet().stream()
                    .map(entry -> entry.getKey() + "=" + entry.getValue())
                    .collect(Collectors.joining(";"));
        }
    }
    
    // Static instances for reuse
    private static final ParameterExtractor PARAMETER_EXTRACTOR = new ReflectionParameterExtractor();
    private static final ParameterStringBuilder PARAMETER_STRING_BUILDER = new ParameterStringBuilder();
    
    /**
     * Build parameter string from request object
     * 
     * @param request request object
     * @param excludeFields fields to exclude (optional)
     * @return formatted parameter string
     */
    public static String buildParamsFromRequest(Object request, String... excludeFields) {
        if (request == null) {
            return "";
        }
        
        try {
            java.util.Set<String> excludeSet = buildExcludeSet(excludeFields);
            Map<String, Object> parameters = PARAMETER_EXTRACTOR.extractParameters(request, excludeSet);
            return PARAMETER_STRING_BUILDER.buildParameterString(parameters);
        } catch (Exception e) {
            return request.toString();
        }
    }
    
    /**
     * Build exclude fields set
     * 
     * @param excludeFields exclude fields array
     * @return exclude fields set
     */
    private static java.util.Set<String> buildExcludeSet(String... excludeFields) {
        java.util.Set<String> excludeSet = new java.util.HashSet<>();
        if (excludeFields != null) {
            for (String field : excludeFields) {
                excludeSet.add(field);
            }
        }
        return excludeSet;
    }
    
    // 常用的操作类型常量
    public static final class OperationType {
        public static final String CREATE = "CREATE";
        public static final String READ = "READ";
        public static final String UPDATE = "UPDATE";
        public static final String DELETE = "DELETE";
        public static final String DOWNLOAD = "DOWNLOAD";
        public static final String UPLOAD = "UPLOAD";
        public static final String LOGIN = "LOGIN";
        public static final String LOGOUT = "LOGOUT";
        public static final String CANCEL = "CANCEL";
        public static final String RESTART = "RESTART";
        public static final String STOP = "STOP";
        public static final String ARCHIVE = "ARCHIVE";
        public static final String ADD = "ADD";
        public static final String GRANT = "GRANT";
    }
    
    // 常用的模块类型常量
    public static final class Module {
        public static final String USER = "USER";
        public static final String PROJECT = "PROJECT";
        public static final String JOB = "JOB";
        public static final String NODE = "NODE";
        public static final String DATA = "DATA";
        public static final String SYSTEM = "SYSTEM";
        public static final String MODEL = "MODEL";
        public static final String PSI = "PSI";
        public static final String FI = "FI";
        public static final String NODE_INSTANCE = "NODE_INSTANCE";
        public static final String VOTE = "VOTE";
    }
}