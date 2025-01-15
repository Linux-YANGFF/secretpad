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

    public Map<String, ApiDetails> getServices() {
        return services;
    }

    public void setServices(Map<String, ApiDetails> services) {
        this.services = services;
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
