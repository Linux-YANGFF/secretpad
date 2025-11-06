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

package org.secretflow.secretpad.web.filter;

import org.secretflow.secretpad.common.constant.SystemConstants;
import org.secretflow.secretpad.common.errorcode.AuthErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.persistence.entity.TokensDO;
import org.secretflow.secretpad.persistence.repository.UserTokensRepository;
import org.secretflow.secretpad.service.EnvService;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.web.util.AuthUtils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.Ordered;
import org.springframework.http.*;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestTemplate;

import javax.swing.text.StyledEditorKit;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;


/**
 * @author yutu
 * @date 2023/10/26
 */
@Profile(value = {SystemConstants.EDGE})
@WebFilter
@Component
@Log4j2
@Configuration
@ConfigurationProperties("edge")
@Data
@RequiredArgsConstructor
public class EdgeRequestFilter implements Filter, Ordered {
    /**
     * Expiration time
     * one hour
     */
    private static final long EXPIRE = 60 * 60 * 24;
    private final UserTokensRepository userTokensRepository;
    private final ObjectMapper jacksonObjectMapper;
    private final RestTemplate restTemplate = new RestTemplate();
    private final EnvService envService;
    private final ExternalLogService externalLogService;
    @Value("${secretpad.gateway}")
    private String kusciaLiteGateway;
    @Value("${secretpad.center-platform-service}")
    private String routeHeader;
    @Value("${secretpad.node-id}")
    private String nodeId;
    private List<String> forward;
    private List<String> include;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        String uri = req.getServletPath();
        log.info("uri raw {}", uri);

        if (forward.contains(uri)) {
            try {
                checkUserLogin(req);
            } catch (SecretpadException e) {
                SecretPadResponse<Object> objectSecretPadResponse =
                        new SecretPadResponse<>(new SecretPadResponse.SecretPadResponseStatus(e.getErrorCode().getCode(), e.getMessage()), null);

                response.setContentType("application/json");
                response.setCharacterEncoding("UTF-8");
                String s = convertObjectToJson(objectSecretPadResponse);
                OutputStream out = response.getOutputStream();
                out.write(s.getBytes(StandardCharsets.UTF_8));
                out.flush();
                return;
            }
            
            // Record admin log before forwarding to center node
            byte[] body = parseRequestBody(req);
            recordAdminLogBeforeForward(uri, body, req);
            
            log.info("edge forward {} ", uri);
            String redirectUrl = "http://" + kusciaLiteGateway + uri;
            MultiValueMap<String, String> headers = parseRequestHeader(req);
            @SuppressWarnings(value = {"rawtypes"})
            RequestEntity requestEntity = new RequestEntity(body, headers, HttpMethod.POST, URI.create(redirectUrl));
            restTemplate.getMessageConverters().set(1, new StringHttpMessageConverter(StandardCharsets.UTF_8));
            ResponseEntity<String> result = restTemplate.exchange(requestEntity, String.class);
            HttpHeaders resultHeaders = result.getHeaders();
            log.info("resultHeaders {}", resultHeaders);
            MediaType contentType = resultHeaders.getContentType();
            if (contentType != null) {
                resp.setContentType(contentType.toString());
            }
            resp.setCharacterEncoding("UTF-8");
            resp.setStatus(result.getStatusCode().value());
            resp.getWriter().write(Objects.requireNonNull(result.getBody()));
        } else {
            if (uri.startsWith("/api/v1alpha1") && !include.contains(uri)) {

                response.setContentType("application/json");
                response.setCharacterEncoding("UTF-8");
                ((HttpServletResponse) response).setStatus(HttpServletResponse.SC_NOT_FOUND);
                response.getOutputStream().flush();
                return;
            }
            chain.doFilter(request, response);
        }
    }

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        Filter.super.init(filterConfig);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    private byte[] parseRequestBody(HttpServletRequest request) throws IOException {
        InputStream inputStream = request.getInputStream();
        return StreamUtils.copyToByteArray(inputStream);
    }

    private MultiValueMap<String, String> parseRequestHeader(HttpServletRequest request) {
        HttpHeaders httpHeaders = new HttpHeaders();
        List<String> headerNames = Collections.list(request.getHeaderNames());
        for (String headerName : headerNames) {
            List<String> headerValues = Collections.list(request.getHeaders(headerName));
            for (String headerValue : headerValues) {
                httpHeaders.add(headerName, headerValue);
            }
        }
        httpHeaders.remove("host");
        httpHeaders.add("host", routeHeader);
        httpHeaders.add("kuscia-origin-source", nodeId);
        httpHeaders.remove("accept-encoding");
        log.info("httpHeaders {}", httpHeaders);
        return httpHeaders;
    }

    private void checkUserLogin(HttpServletRequest request) {
        String token = AuthUtils.findTokenInHeader(request);
        Optional<TokensDO> tokensDO = userTokensRepository.findByToken(token);
        if (tokensDO.isEmpty()) {
            throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "Cannot find token in db, user not login in.");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime gmtToken = tokensDO.get().getGmtToken();
        long until = gmtToken.until(now, ChronoUnit.SECONDS);
        if (until > EXPIRE) {
            throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "The login session is expire, please login again.");
        }
        String sessionData = tokensDO.get().getSessionData();
        if (StringUtils.isBlank(sessionData)) {
            throw SecretpadException.of(AuthErrorCode.AUTH_FAILED, "The login session is null, please login again.");
        }
    }

    public String convertObjectToJson(Object object) throws JsonProcessingException {
        if (object == null) {
            object = SecretPadResponse.success();
        }
        return jacksonObjectMapper.writeValueAsString(object);
    }
    
    /**
     * Record admin log before forwarding request to center node
     * This ensures edge node also has admin log records
     */
    private void recordAdminLogBeforeForward(String uri, byte[] body, HttpServletRequest request) {
        try {
            // Get admin log code from URI
            String logCode = getAdminLogCodeFromUri(uri);
            if (logCode == null) {
                log.debug("No admin log mapping for URI: {}", uri);
                return;
            }
            
            // Parse request body
            Map<String, Object> requestBody = new HashMap<>();
            if (body != null && body.length > 0) {
                try {
                    JsonNode jsonNode = jacksonObjectMapper.readTree(body);
                    requestBody = jacksonObjectMapper.convertValue(jsonNode, Map.class);
                } catch (Exception e) {
                    log.warn("Failed to parse request body for admin log: {}", e.getMessage());
                }
            }
            
            // Extract message parameters based on log code
            Object[] messageParams = extractMessageParams(logCode, requestBody);
            
            // Get user info
            String userId = null;
            try {
                log.info("UserContext.getUserName() = {}", UserContext.getUserName());
                if (UserContext.getUserName() != null) {
                    userId = UserContext.getUserName();
                }
            } catch (Exception e) {
                log.debug("Failed to get user from UserContext: {}", e.getMessage());
            }
            if (userId == null) {
                userId = nodeId; // Fallback to nodeId
            }
            
            // Get client IP
            String clientIp = extractClientIp(request);
            
            // Get locale from request or use Chinese as default for edge node
            Locale locale = getLocaleFromRequest(request);
            
            // Convert log code to message key
            String messageKey = logCode.replace('_', '.');
            
            // Record admin log asynchronously
            log.info("Edge node recording admin log: uri={}, logCode={}, userId={}, locale={}", uri, logCode, userId, locale);
            externalLogService.writeAdminLog(userId, messageKey, requestBody, "SUCCESS", 
                    locale, uri, clientIp, messageParams);
                    
        } catch (Exception e) {
            log.error("Failed to record admin log before forwarding: uri={}", uri, e);
        }
    }
    
    /**
     * Map URI to admin log code
     */
    private String getAdminLogCodeFromUri(String uri) {
        // URI to AdminLogCodeConstants mapping
        Map<String, String> uriToLogCode = new HashMap<>();
        uriToLogCode.put("/api/v1alpha1/project/datatable/add", "PROJECT_ADD_DATATABLE");
        uriToLogCode.put("/api/v1alpha1/project/datatable/delete", "PROJECT_DELETE_DATATABLE");
        uriToLogCode.put("/api/v1alpha1/project/update/tableConfig", "PROJECT_DATATABLE_CONFIG_UPDATE");
        uriToLogCode.put("/api/v1alpha1/node/update", "NODE_UPDATE");
        uriToLogCode.put("/api/v1alpha1/nodeRoute/update", "NODE_ROUTE_UPDATE");
        uriToLogCode.put("/api/v1alpha1/nodeRoute/delete", "NODE_ROUTE_DELETE");
        uriToLogCode.put("/api/v1alpha1/datatable/delete", "DATATABLE_DELETE");
        uriToLogCode.put("/api/v1alpha1/datatable/create", "DATATABLE_CREATE");
        uriToLogCode.put("/api/v1alpha1/approval/create", "APPROVAL_CREATE");
        
        return uriToLogCode.get(uri);
    }
    
    /**
     * Extract message parameters from request body based on log code
     */
    private Object[] extractMessageParams(String logCode, Map<String, Object> requestBody) {
        if (requestBody == null || requestBody.isEmpty()) {
            return new Object[0];
        }
        
        // Define parameter extraction rules for different log codes
        switch (logCode) {
            case "PROJECT_ADD_DATATABLE":
                // messageParams = {"datatableId", "name"}
                return new Object[]{
                    requestBody.getOrDefault("datatableName", ""),
                    requestBody.getOrDefault("projectName", ""),
                };
            case "PROJECT_DELETE_DATATABLE":
                // messageParams = {"datatableId", "projectId"}
                return new Object[]{
                    requestBody.getOrDefault("datatableName", ""),
                    requestBody.getOrDefault("projectName", "")
                };
            case "PROJECT_DATATABLE_CONFIG_UPDATE":
                // messageParams = {"datatableName", "name"}
                return new Object[]{
                    requestBody.getOrDefault("datatableName", ""),
                    requestBody.getOrDefault("projectName", "")
                };
            case "NODE_UPDATE":
                // messageParams = {"nodeId"}
                return new Object[]{
                    requestBody.getOrDefault("nodeId", "")
                };
            case "NODE_ROUTE_UPDATE":
                // messageParams = {"nodeRouteId"}
                return new Object[]{
                    requestBody.getOrDefault("routerId", "")
                };
            case "NODE_ROUTE_DELETE":
                // messageParams = {"nodeRouteId"}
                return new Object[]{
                    requestBody.getOrDefault("routerId", "")
                };
            case "DATATABLE_DELETE":
                // messageParams = {"datatableId"}
                return new Object[]{
                    requestBody.getOrDefault("datatableName", "")
                };
            case "DATATABLE_CREATE":
                // messageParams = {"datatableName"}
                return new Object[]{
                    requestBody.getOrDefault("datatableName", "")
                };
            case "APPROVAL_CREATE":
                // messageParams = {"voteType"}
                return new Object[]{
                    requestBody.getOrDefault("voteType", "")
                };
            default:
                return new Object[0];
        }
    }
    
    /**
     * Extract client IP from request
     */
    private String extractClientIp(HttpServletRequest request) {
        String[] headers = {
            "X-Forwarded-For", "Proxy-Client-IP", "WL-Proxy-Client-IP",
            "HTTP_CLIENT_IP", "HTTP_X_FORWARDED_FOR", "X-Real-IP"
        };
        for (String header : headers) {
            String ip = request.getHeader(header);
            if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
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
     * Get locale from HTTP request
     * Priority: Accept-Language header > LocaleContextHolder > Default (zh_CN for Chinese deployment)
     */
    private Locale getLocaleFromRequest(HttpServletRequest request) {
        try {
            // 1. Try to get from Accept-Language header
            String acceptLanguage = request.getHeader("Accept-Language");
            if (acceptLanguage != null && !acceptLanguage.isEmpty()) {
                // Parse Accept-Language header (e.g., "zh-CN,zh;q=0.9,en;q=0.8")
                String[] languages = acceptLanguage.split(",");
                if (languages.length > 0) {
                    String primaryLanguage = languages[0].trim();
                    // Remove quality value if present (e.g., "zh-CN;q=0.9" -> "zh-CN")
                    if (primaryLanguage.contains(";")) {
                        primaryLanguage = primaryLanguage.split(";")[0].trim();
                    }
                    
                    // Convert language tag to Locale
                    if (primaryLanguage.contains("-")) {
                        String[] parts = primaryLanguage.split("-");
                        if (parts.length == 2) {
                            return new Locale(parts[0], parts[1]);
                        }
                    } else if (primaryLanguage.length() >= 2) {
                        return new Locale(primaryLanguage);
                    }
                }
            }
            
            // 2. Try to get from LocaleContextHolder (may not be set in Filter stage)
            Locale contextLocale = LocaleContextHolder.getLocale();
            if (contextLocale != null && !Locale.getDefault().equals(contextLocale)) {
                return contextLocale;
            }
        } catch (Exception e) {
            log.debug("Failed to get locale from request: {}", e.getMessage());
        }
        
        // 3. Default to Chinese (zh_CN) for Chinese deployment
        return Locale.SIMPLIFIED_CHINESE;
    }
}