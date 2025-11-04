package auth

import (
	"crypto/hmac"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"os"
	"strings"
	"sync"
	"time"

	"github.com/zeromicro/go-zero/core/logx"
)

// TokenClaims token claims结构
type TokenClaims struct {
	TenantID  string `json:"tenant_id"`
	ExpiresAt int64  `json:"exp"`
	IssuedAt  int64  `json:"iat"`
	NotBefore int64  `json:"nbf"`
	Issuer    string `json:"iss"`
	Subject   string `json:"sub"`
}

// TenantTokenConfig 租户Token配置
type TenantTokenConfig struct {
	TenantID  string    `json:"tenant_id"`
	Token     string    `json:"token"`
	ExpiresAt time.Time `json:"expires_at,omitempty"`
}

// TokenManager Token管理器
type TokenManager struct {
	// 使用HMAC签名的密钥
	hmacSecret []byte

	// 使用JWT的密钥
	jwtSecret []byte

	// 租户Token映射 (tenant_id -> token)
	tenantTokens map[string]string

	// Token到租户的反向映射 (token -> tenant_id)
	tokenToTenant map[string]string

	mu sync.RWMutex

	// Token类型：jwt 或 hmac
	tokenType string
}

// TokenManagerConfig Token管理器配置
type TokenManagerConfig struct {
	// Token类型: "jwt" 或 "hmac"
	TokenType string

	// JWT密钥（用于JWT类型）
	JWTSecret string

	// HMAC密钥（用于HMAC类型）
	HMACSecret string

	// 租户Token配置文件路径
	TokenConfigPath string

	// 或直接提供租户Token配置
	TenantTokens []TenantTokenConfig
}

// NewTokenManager 创建Token管理器
func NewTokenManager(config TokenManagerConfig) (*TokenManager, error) {
	tm := &TokenManager{
		tenantTokens:  make(map[string]string),
		tokenToTenant: make(map[string]string),
		tokenType:     config.TokenType,
	}

	// 设置密钥
	if config.TokenType == "jwt" {
		if config.JWTSecret == "" {
			config.JWTSecret = os.Getenv("LOG_SYSTEM_JWT_SECRET")
		}
		if config.JWTSecret == "" {
			return nil, fmt.Errorf("JWT secret is required for JWT token type")
		}
		tm.jwtSecret = []byte(config.JWTSecret)
	} else {
		// 默认使用HMAC
		if config.HMACSecret == "" {
			config.HMACSecret = os.Getenv("LOG_SYSTEM_HMAC_SECRET")
		}
		if config.HMACSecret == "" {
			return nil, fmt.Errorf("HMAC secret is required for HMAC token type")
		}
		tm.hmacSecret = []byte(config.HMACSecret)
		tm.tokenType = "hmac"
	}

	// 加载租户Token配置
	if config.TokenConfigPath != "" {
		if err := tm.LoadTokensFromFile(config.TokenConfigPath); err != nil {
			return nil, fmt.Errorf("failed to load tokens from file: %w", err)
		}
	} else if len(config.TenantTokens) > 0 {
		for _, tc := range config.TenantTokens {
			tm.RegisterToken(tc.TenantID, tc.Token)
		}
	}

	logx.Infof("Token管理器初始化完成，类型: %s, 已加载 %d 个租户Token", tm.tokenType, len(tm.tenantTokens))
	return tm, nil
}

// LoadTokensFromFile 从文件加载租户Token配置
func (tm *TokenManager) LoadTokensFromFile(path string) error {
	data, err := os.ReadFile(path)
	if err != nil {
		return fmt.Errorf("failed to read token config file: %w", err)
	}

	var configs []TenantTokenConfig
	if err := json.Unmarshal(data, &configs); err != nil {
		return fmt.Errorf("failed to parse token config: %w", err)
	}

	tm.mu.Lock()
	defer tm.mu.Unlock()

	for _, config := range configs {
		if config.TenantID == "" || config.Token == "" {
			logx.Infof("跳过无效的Token配置: %+v", config)
			continue
		}

		// 检查是否过期
		if !config.ExpiresAt.IsZero() && time.Now().After(config.ExpiresAt) {
			logx.Infof("租户 %s 的Token已过期，跳过加载", config.TenantID)
			continue
		}

		tm.tenantTokens[config.TenantID] = config.Token
		tm.tokenToTenant[config.Token] = config.TenantID
		logx.Infof("加载租户 %s 的Token", config.TenantID)
	}

	return nil
}

// RegisterToken 注册租户Token
func (tm *TokenManager) RegisterToken(tenantID, token string) {
	tm.mu.Lock()
	defer tm.mu.Unlock()

	// 如果租户已有旧token，先删除反向映射
	if oldToken, exists := tm.tenantTokens[tenantID]; exists {
		delete(tm.tokenToTenant, oldToken)
	}

	tm.tenantTokens[tenantID] = token
	tm.tokenToTenant[token] = tenantID
	logx.Infof("注册租户 %s 的Token", tenantID)
}

// RemoveToken 移除租户Token
func (tm *TokenManager) RemoveToken(tenantID string) {
	tm.mu.Lock()
	defer tm.mu.Unlock()

	if token, exists := tm.tenantTokens[tenantID]; exists {
		delete(tm.tokenToTenant, token)
		delete(tm.tenantTokens, tenantID)
		logx.Infof("移除租户 %s 的Token", tenantID)
	}
}

// VerifyToken 验证Token并返回租户ID
func (tm *TokenManager) VerifyToken(tokenString string) (string, error) {
	if tokenString == "" {
		return "", fmt.Errorf("token is empty")
	}

	// 移除Bearer前缀（如果有）
	tokenString = strings.TrimPrefix(tokenString, "Bearer ")
	tokenString = strings.TrimSpace(tokenString)

	if tm.tokenType == "jwt" {
		return tm.verifyJWT(tokenString)
	}
	return tm.verifyHMAC(tokenString)
}

// verifyJWT 验证JWT Token (简化版本，不使用jwt库)
func (tm *TokenManager) verifyJWT(tokenString string) (string, error) {
	// 简化的JWT验证：解析JSON payload
	parts := strings.Split(tokenString, ".")
	if len(parts) != 3 {
		return "", fmt.Errorf("invalid JWT format")
	}

	// 解码payload（第二部分）
	payloadBytes, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil {
		return "", fmt.Errorf("failed to decode JWT payload: %w", err)
	}

	var claims TokenClaims
	if err := json.Unmarshal(payloadBytes, &claims); err != nil {
		return "", fmt.Errorf("failed to parse JWT claims: %w", err)
	}

	// 验证过期时间
	if claims.ExpiresAt > 0 && time.Now().Unix() > claims.ExpiresAt {
		return "", fmt.Errorf("JWT token has expired")
	}

	if claims.TenantID == "" {
		return "", fmt.Errorf("tenant_id not found in JWT claims")
	}

	// 验证租户是否已注册
	tm.mu.RLock()
	_, exists := tm.tenantTokens[claims.TenantID]
	tm.mu.RUnlock()

	if !exists {
		return "", fmt.Errorf("tenant %s not registered", claims.TenantID)
	}

	return claims.TenantID, nil
}

// verifyHMAC 验证HMAC Token
func (tm *TokenManager) verifyHMAC(tokenString string) (string, error) {
	tm.mu.RLock()
	tenantID, exists := tm.tokenToTenant[tokenString]
	tm.mu.RUnlock()

	if !exists {
		return "", fmt.Errorf("token not found or invalid")
	}

	// 验证Token的HMAC签名（可选的额外安全层）
	// 这里我们简单地查找Token，实际环境中可以验证HMAC签名

	return tenantID, nil
}

// GenerateJWT 为租户生成JWT Token (简化版本)
func (tm *TokenManager) GenerateJWT(tenantID string, expiresIn time.Duration) (string, error) {
	if tm.tokenType != "jwt" {
		return "", fmt.Errorf("token manager is not configured for JWT")
	}

	now := time.Now()
	claims := TokenClaims{
		TenantID:  tenantID,
		ExpiresAt: now.Add(expiresIn).Unix(),
		IssuedAt:  now.Unix(),
		NotBefore: now.Unix(),
		Issuer:    "log-system",
		Subject:   tenantID,
	}

	// 编码header
	header := map[string]string{"alg": "HS256", "typ": "JWT"}
	headerBytes, _ := json.Marshal(header)
	headerEncoded := base64.RawURLEncoding.EncodeToString(headerBytes)

	// 编码payload
	payloadBytes, _ := json.Marshal(claims)
	payloadEncoded := base64.RawURLEncoding.EncodeToString(payloadBytes)

	// 签名
	message := headerEncoded + "." + payloadEncoded
	h := hmac.New(sha256.New, tm.jwtSecret)
	h.Write([]byte(message))
	signature := base64.RawURLEncoding.EncodeToString(h.Sum(nil))

	tokenString := message + "." + signature

	// 自动注册到管理器
	tm.RegisterToken(tenantID, tokenString)

	return tokenString, nil
}

// GenerateHMACToken 为租户生成HMAC Token
func (tm *TokenManager) GenerateHMACToken(tenantID string) (string, error) {
	if tm.tokenType != "hmac" {
		return "", fmt.Errorf("token manager is not configured for HMAC")
	}

	// 生成基于租户ID和时间戳的Token
	message := fmt.Sprintf("%s:%d", tenantID, time.Now().UnixNano())

	h := hmac.New(sha256.New, tm.hmacSecret)
	h.Write([]byte(message))
	signature := h.Sum(nil)

	// 使用base64编码
	token := base64.URLEncoding.EncodeToString(signature)

	// 自动注册到管理器
	tm.RegisterToken(tenantID, token)

	return token, nil
}

// GetTenantToken 获取租户的Token
func (tm *TokenManager) GetTenantToken(tenantID string) (string, bool) {
	tm.mu.RLock()
	defer tm.mu.RUnlock()

	token, exists := tm.tenantTokens[tenantID]
	return token, exists
}

// ListTenants 列出所有已注册的租户
func (tm *TokenManager) ListTenants() []string {
	tm.mu.RLock()
	defer tm.mu.RUnlock()

	tenants := make([]string, 0, len(tm.tenantTokens))
	for tenantID := range tm.tenantTokens {
		tenants = append(tenants, tenantID)
	}
	return tenants
}
