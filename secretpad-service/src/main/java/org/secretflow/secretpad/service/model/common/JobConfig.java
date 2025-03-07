package org.secretflow.secretpad.service.model.common;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 通用任务配置接口
 * 所有特定任务配置类都应该实现此接口
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class JobConfig {
    
    // 通用参数
    private String datatableId;
    private List<String> selectedColumns;
    private Map<String, Object> advancedParams = new HashMap<>();
    
    /**
     * 从JSON字符串解析配置
     */
    public static JobConfig fromJson(String json) {
        try {
            if (json == null || json.isEmpty()) {
                return new JobConfig();
            }
            return new ObjectMapper().readValue(json, JobConfig.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse job config", e);
        }
    }
    
    /**
     * 转换为JSON字符串
     */
    public String toJson() {
        try {
            return new ObjectMapper().writeValueAsString(this);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize job config", e);
        }
    }
    
    /**
     * 获取字符串参数
     */
    public String getStringParam(String key, String defaultValue) {
        if (advancedParams != null && advancedParams.containsKey(key)) {
            Object value = advancedParams.get(key);
            return value != null ? value.toString() : defaultValue;
        }
        return defaultValue;
    }
    
    /**
     * 获取布尔参数
     */
    public Boolean getBooleanParam(String key, Boolean defaultValue) {
        if (advancedParams != null && advancedParams.containsKey(key)) {
            Object value = advancedParams.get(key);
            if (value instanceof Boolean) {
                return (Boolean) value;
            } else if (value != null) {
                return Boolean.valueOf(value.toString());
            }
        }
        return defaultValue;
    }
    
    /**
     * 获取整数参数
     */
    public Integer getIntParam(String key, Integer defaultValue) {
        if (advancedParams != null && advancedParams.containsKey(key)) {
            Object value = advancedParams.get(key);
            if (value instanceof Number) {
                return ((Number) value).intValue();
            } else if (value != null) {
                try {
                    return Integer.valueOf(value.toString());
                } catch (NumberFormatException e) {
                    // 忽略转换错误
                }
            }
        }
        return defaultValue;
    }
} 