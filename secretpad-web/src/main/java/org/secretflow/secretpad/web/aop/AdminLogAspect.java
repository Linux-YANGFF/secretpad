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

package org.secretflow.secretpad.web.aop;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.secretflow.secretpad.common.annotation.AdminLog;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Admin log aspect for automatic admin operation logging
 * 
 * Simple and elegant implementation inspired by ApiResource pattern
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
@Aspect
@Component
@Slf4j
@RequiredArgsConstructor
public class AdminLogAspect {

    private final ExternalLogService externalLogService;
    
    private final ParameterNameDiscoverer parameterNameDiscoverer = new DefaultParameterNameDiscoverer();

    /**
     * Around advice for methods annotated with @AdminLog
     * 
     * @param joinPoint method execution join point
     * @param adminLog admin log annotation
     * @return method execution result
     * @throws Throwable if method execution fails
     */
    @Around("@annotation(adminLog)")
    public Object around(ProceedingJoinPoint joinPoint, AdminLog adminLog) throws Throwable {
        String logCode = adminLog.value();
        String[] messageParamNames = adminLog.messageParams();
        
        Object[] args = joinPoint.getArgs();
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        
        // Determine if we have a single Request object or multiple parameters
        Object requestObject = null;
        Object[] messageParams = new Object[0];
        
        if (args.length == 1 && isRequestObject(args[0])) {
            // Single Request object case
            requestObject = args[0];
            messageParams = extractMessageParams(requestObject, messageParamNames);
        } else if (args.length > 0) {
            // Multiple parameters case - build from method parameters
            String[] paramNames = parameterNameDiscoverer.getParameterNames(method);
            requestObject = buildRequestFromArgs(args, paramNames);
            messageParams = extractMessageParamsFromArgs(args, paramNames, messageParamNames);
        }
        
        // Capture context in main thread (ThreadLocal values won't be available in async thread)
        LogContext context = captureContext();
        
        try {
            // Execute the method
            Object result = joinPoint.proceed();
            
            // Log successful operation asynchronously
            logAsync(logCode, requestObject, messageParams, context, "SUCCESS");
            
            return result;
        } catch (Exception e) {
            // Log failed operation asynchronously
            logAsync(logCode, requestObject, messageParams, context, "FAILED");
            throw e;
        }
    }

    /**
     * Check if the object is a Request object (user-defined DTO/VO)
     * We consider it a Request object if it's not a primitive type, String, or JDK class
     */
    private boolean isRequestObject(Object obj) {
        if (obj == null) {
            return false;
        }
        
        Class<?> clazz = obj.getClass();
        String packageName = clazz.getPackage() != null ? clazz.getPackage().getName() : "";
        
        // Check if it's a project-defined class (typically in org.secretflow.secretpad package)
        return packageName.startsWith("org.secretflow.secretpad") && 
               !clazz.isEnum() && 
               !clazz.isPrimitive();
    }
    
    /**
     * Build a Map-like object from method arguments for serialization
     */
    private Object buildRequestFromArgs(Object[] args, String[] paramNames) {
        if (args == null || args.length == 0) {
            return null;
        }
        
        java.util.Map<String, Object> paramMap = new java.util.LinkedHashMap<>();
        for (int i = 0; i < args.length && i < (paramNames != null ? paramNames.length : 0); i++) {
            paramMap.put(paramNames[i], args[i]);
        }
        
        return paramMap;
    }
    
    /**
     * Extract message parameters from method arguments by parameter names
     */
    private Object[] extractMessageParamsFromArgs(Object[] args, String[] paramNames, String[] messageParamNames) {
        if (messageParamNames == null || messageParamNames.length == 0) {
            return new Object[0];
        }
        
        if (paramNames == null || args == null) {
            return new Object[messageParamNames.length];
        }
        
        Object[] messageParams = new Object[messageParamNames.length];
        for (int i = 0; i < messageParamNames.length; i++) {
            String targetParamName = messageParamNames[i];
            
            // Step 1: Find the argument by parameter name
            for (int j = 0; j < paramNames.length && j < args.length; j++) {
                if (targetParamName.equals(paramNames[j])) {
                    messageParams[i] = args[j];
                    break;
                }
            }
            
            // Step 2: If not found by parameter name, try to extract from Request objects
            if (messageParams[i] == null) {
                for (Object arg : args) {
                    if (isRequestObject(arg)) {
                        Object fieldValue = getFieldValue(arg, targetParamName);
                        if (fieldValue != null && !"".equals(fieldValue)) {
                            messageParams[i] = fieldValue;
                            break;
                        }
                    }
                }
            }
            
            if (messageParams[i] == null) {
                messageParams[i] = "";
            }
        }
        
        return messageParams;
    }
    
    /**
     * Extract message parameters from request object using getter methods
     * 
     * @param request request object
     * @param paramNames parameter field names
     * @return array of parameter values
     */
    private Object[] extractMessageParams(Object request, String[] paramNames) {
        if (paramNames == null || paramNames.length == 0 || request == null) {
            return new Object[0];
        }
        
        Object[] params = new Object[paramNames.length];
        for (int i = 0; i < paramNames.length; i++) {
            params[i] = getFieldValue(request, paramNames[i]);
        }
        return params;
    }

    /**
     * Get field value from object using getter method
     * 
     * @param obj target object
     * @param fieldName field name
     * @return field value or empty string if not found
     */
    private Object getFieldValue(Object obj, String fieldName) {
        if (obj == null || fieldName == null) {
            return "";
        }
        
        try {
            // Try standard getter: getName()
            String getterName = "get" + fieldName.substring(0, 1).toUpperCase() + fieldName.substring(1);
            Method getter = obj.getClass().getMethod(getterName);
            Object value = getter.invoke(obj);
            return value != null ? value : "";
        } catch (Exception e) {
            log.debug("Failed to extract field '{}' from {}", fieldName, obj.getClass().getSimpleName());
            return "";
        }
    }

    /**
     * Capture context information from main thread
     * ThreadLocal values (UserContext, RequestContextHolder, LocaleContextHolder) won't be available in async thread
     */
    private LogContext captureContext() {
        LogContext context = new LogContext();
        
        // Capture user info
        try {
            context.userId = UserContext.getUser() != null ? UserContext.getUser().getName() : "system";
        } catch (Exception e) {
            log.debug("Failed to get user from UserContext: {}", e.getMessage());
            context.userId = "system";
        }
        
        // Capture locale
        try {
            context.locale = LocaleContextHolder.getLocale();
        } catch (Exception e) {
            log.debug("Failed to get locale: {}", e.getMessage());
            context.locale = Locale.getDefault();
        }
        
        // Capture request info (path and clientIp)
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                context.requestPath = request.getRequestURI();
                context.clientIp = extractClientIp(request);
            }
        } catch (Exception e) {
            log.debug("Failed to get request attributes: {}", e.getMessage());
        }
        
        return context;
    }
    
    /**
     * Extract client IP from HTTP request
     */
    private String extractClientIp(HttpServletRequest request) {
        String[] headers = {
            "X-Forwarded-For", "Proxy-Client-IP", "WL-Proxy-Client-IP",
            "HTTP_CLIENT_IP", "HTTP_X_FORWARDED_FOR", "X-Real-IP"
        };
        
        for (String header : headers) {
            String ip = request.getHeader(header);
            if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
                // Handle multiple IPs in X-Forwarded-For
                if (ip.contains(",")) {
                    ip = ip.split(",")[0].trim();
                }
                return ip;
            }
        }
        
        String ip = request.getRemoteAddr();
        return (ip != null && !ip.isEmpty()) ? ip : "unknown";
    }

    /**
     * Log admin operation asynchronously to avoid blocking the main thread
     * 
     * @param logCode log code from AdminLogCodeConstants
     * @param request request object for extracting full request parameters
     * @param messageParams message parameters for i18n template substitution
     * @param context log context captured from main thread
     * @param status operation status (SUCCESS/FAILED)
     */
    private void logAsync(String logCode, Object request, Object[] messageParams, LogContext context, String status) {
        // Async execution to avoid impacting business logic performance
        new Thread(() -> {
            try {
                // Convert log code format: PSI_JOB_CREATE -> PSI_JOB.CREATE
                String messageKey = convertLogCodeToMessageKey(logCode);
                
                // Call service to write admin log with context
                externalLogService.writeAdminLog(context.userId, messageKey, request, status, 
                        context.locale, context.requestPath, context.clientIp, messageParams);
            } catch (Exception e) {
                log.error("Failed to write admin log: code={}, status={}", logCode, status, e);
            }
        }, "AdminLog_" + logCode).start();
    }

    /**
     * Convert log code to i18n message key format
     * Simply replace all underscores with dots
     * Examples:
     *   PSI_JOB_CREATE -> PSI_JOB.CREATE
     *   PROJECT_ADD_DATATABLE -> PROJECT.ADD_DATATABLE
     *   MODEL_SERVING_PUBLISH -> MODEL.SERVING.PUBLISH
     * 
     * @param logCode log code constant
     * @return message key for i18n properties
     */
    private String convertLogCodeToMessageKey(String logCode) {
        if (logCode == null || logCode.isEmpty()) {
            return logCode;
        }
        
        // Replace all underscores with dots
        return logCode.replace('_', '.');
    }

    /**
     * Log context to capture ThreadLocal values from main thread
     */
    private static class LogContext {
        String userId;
        Locale locale;
        String requestPath;
        String clientIp;
    }

}