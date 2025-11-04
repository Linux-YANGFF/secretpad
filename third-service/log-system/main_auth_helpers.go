package main

import (
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"

	"third-service/log-system/auth"
	"third-service/log-system/service"

	"github.com/zeromicro/go-zero/core/logx"
)

// getAuthMode 从环境变量获取认证模式
func getAuthMode() service.AuthMode {
	mode := strings.ToLower(getEnv("LOG_SYSTEM_AUTH_MODE", "disabled"))
	switch mode {
	case "cert_only":
		return service.AuthModeCertOnly
	case "token_only":
		return service.AuthModeTokenOnly
	case "both":
		return service.AuthModeBoth
	case "disabled":
		return service.AuthModeDisabled
	default:
		logx.Infof("未知的认证模式: %s, 使用默认值: disabled", mode)
		return service.AuthModeDisabled
	}
}

// initCertManager 初始化证书管理器
func initCertManager() (*auth.CertManager, error) {
	caCertFile := getEnv("LOG_SYSTEM_CA_CERT", "/etc/log-system-certs/server/ca.crt")
	tenantCertsDir := getEnv("LOG_SYSTEM_TENANT_CERTS_DIR", "/etc/log-system-certs/tenants")
	refreshInterval := getDurationEnv("LOG_SYSTEM_CERT_REFRESH_INTERVAL", 5*time.Minute)

	config := auth.CertManagerConfig{
		CACertFile:      caCertFile,
		TenantCertsDir:  tenantCertsDir,
		RefreshInterval: refreshInterval,
	}

	certManager, err := auth.NewCertManager(config)
	if err != nil {
		return nil, fmt.Errorf("failed to create cert manager: %w", err)
	}

	logx.Infof("证书管理器初始化完成，CA证书: %s, 租户证书目录: %s", caCertFile, tenantCertsDir)
	return certManager, nil
}

// initTokenManager 初始化Token管理器
func initTokenManager() (*auth.TokenManager, error) {
	tokenType := getEnv("LOG_SYSTEM_TOKEN_TYPE", "hmac")
	jwtSecret := getEnv("LOG_SYSTEM_JWT_SECRET", "")
	hmacSecret := getEnv("LOG_SYSTEM_HMAC_SECRET", "default-hmac-secret-change-me")
	tokenConfigPath := getEnv("LOG_SYSTEM_TOKEN_CONFIG", "/etc/log-system/tokens.json")

	config := auth.TokenManagerConfig{
		TokenType:       tokenType,
		JWTSecret:       jwtSecret,
		HMACSecret:      hmacSecret,
		TokenConfigPath: tokenConfigPath,
	}

	tokenManager, err := auth.NewTokenManager(config)
	if err != nil {
		return nil, fmt.Errorf("failed to create token manager: %w", err)
	}

	logx.Infof("Token管理器初始化完成，类型: %s", tokenType)
	return tokenManager, nil
}

// getEnv 获取环境变量，如果不存在则返回默认值
func getEnv(key, defaultValue string) string {
	if value := os.Getenv(key); value != "" {
		return value
	}
	return defaultValue
}

// getBoolEnv 获取布尔型环境变量
func getBoolEnv(key string, defaultValue bool) bool {
	value := os.Getenv(key)
	if value == "" {
		return defaultValue
	}

	boolValue, err := strconv.ParseBool(value)
	if err != nil {
		logx.Infof("无法解析环境变量 %s 的值: %s, 使用默认值: %v", key, value, defaultValue)
		return defaultValue
	}

	return boolValue
}

// getDurationEnv 获取时间段环境变量
func getDurationEnv(key string, defaultValue time.Duration) time.Duration {
	value := os.Getenv(key)
	if value == "" {
		return defaultValue
	}

	duration, err := time.ParseDuration(value)
	if err != nil {
		logx.Infof("无法解析环境变量 %s 的值: %s, 使用默认值: %v", key, value, defaultValue)
		return defaultValue
	}

	return duration
}


