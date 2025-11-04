package org.secretflow.secretpad.third_service.goclient;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Data;

@Data
@Component
@ConfigurationProperties(prefix = "go.apis")
public class GoApiConfig {

    private Map<String, ApiDetails> services;
    
    // TLS配置
    private String tlsCertPath;
    private String tlsKeyPath;
    private String tlsCaPath;
    private String token;

    public Map<String, ApiDetails> getServices() {
        return services;
    }

    public void setServices(Map<String, ApiDetails> services) {
        this.services = services;
    }
    
    public String getTlsCertPath() {
        return tlsCertPath;
    }
    
    public void setTlsCertPath(String tlsCertPath) {
        this.tlsCertPath = tlsCertPath;
    }
    
    public String getTlsKeyPath() {
        return tlsKeyPath;
    }
    
    public void setTlsKeyPath(String tlsKeyPath) {
        this.tlsKeyPath = tlsKeyPath;
    }
    
    public String getTlsCaPath() {
        return tlsCaPath;
    }
    
    public void setTlsCaPath(String tlsCaPath) {
        this.tlsCaPath = tlsCaPath;
    }
    
    public String getToken() {
        return token;
    }
    
    public void setToken(String token) {
        this.token = token;
    }

    public static class ApiDetails {
        private String baseUrl;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }
    }

    /**
     * 根据服务枚举获取服务的 Base URL。
     *
     * @param serviceEnum 服务枚举
     * @return 服务对应的 Base URL
     */
    public String getBaseUrl(GoServiceEnum serviceEnum) {
        if (services == null) {
            throw new IllegalStateException("Services configuration is not initialized.");
        }
        ApiDetails apiDetails = services.get(serviceEnum.getServiceKey());
        if (apiDetails == null) {
            throw new IllegalArgumentException("Service not configured: " + serviceEnum.getServiceKey());
        }
        return apiDetails.getBaseUrl();
    }

    /**
     * 枚举类：标识不同的 Go 服务。
     */
    public enum GoServiceEnum {
        LOG_SERVICE("log-service"),
        OTHER_SERVICE("other-service");

        private final String serviceKey;

        GoServiceEnum(String serviceKey) {
            this.serviceKey = serviceKey;
        }

        public String getServiceKey() {
            return serviceKey;
        }
    }
}
