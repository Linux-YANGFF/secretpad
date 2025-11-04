package auth

import (
	"testing"
	"time"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/require"
)

func TestNewTokenManager(t *testing.T) {
	tests := []struct {
		name    string
		config  TokenManagerConfig
		wantErr bool
	}{
		{
			name: "valid HMAC config",
			config: TokenManagerConfig{
				TokenType:  "hmac",
				HMACSecret: "test-secret",
			},
			wantErr: false,
		},
		{
			name: "valid JWT config",
			config: TokenManagerConfig{
				TokenType: "jwt",
				JWTSecret: "test-secret",
			},
			wantErr: false,
		},
		{
			name: "missing HMAC secret",
			config: TokenManagerConfig{
				TokenType: "hmac",
			},
			wantErr: true,
		},
		{
			name: "missing JWT secret",
			config: TokenManagerConfig{
				TokenType: "jwt",
			},
			wantErr: true,
		},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			tm, err := NewTokenManager(tt.config)

			if tt.wantErr {
				assert.Error(t, err)
				assert.Nil(t, tm)
			} else {
				assert.NoError(t, err)
				assert.NotNil(t, tm)
			}
		})
	}
}

func TestTokenManager_RegisterAndVerify(t *testing.T) {
	tm, err := NewTokenManager(TokenManagerConfig{
		TokenType:  "hmac",
		HMACSecret: "test-secret",
	})
	require.NoError(t, err)

	// 注册token
	tenantID := "test-tenant"
	token := "test-token-12345"
	tm.RegisterToken(tenantID, token)

	// 验证token
	verifiedTenantID, err := tm.VerifyToken(token)
	assert.NoError(t, err)
	assert.Equal(t, tenantID, verifiedTenantID)

	// 验证无效token
	_, err = tm.VerifyToken("invalid-token")
	assert.Error(t, err)
}

func TestTokenManager_GenerateHMACToken(t *testing.T) {
	tm, err := NewTokenManager(TokenManagerConfig{
		TokenType:  "hmac",
		HMACSecret: "test-secret",
	})
	require.NoError(t, err)

	tenantID := "test-tenant"

	// 生成token
	token, err := tm.GenerateHMACToken(tenantID)
	assert.NoError(t, err)
	assert.NotEmpty(t, token)

	// 验证生成的token
	verifiedTenantID, err := tm.VerifyToken(token)
	assert.NoError(t, err)
	assert.Equal(t, tenantID, verifiedTenantID)
}

func TestTokenManager_GenerateJWT(t *testing.T) {
	tm, err := NewTokenManager(TokenManagerConfig{
		TokenType: "jwt",
		JWTSecret: "test-secret",
	})
	require.NoError(t, err)

	tenantID := "test-tenant"
	expiresIn := 1 * time.Hour

	// 生成JWT token
	token, err := tm.GenerateJWT(tenantID, expiresIn)
	assert.NoError(t, err)
	assert.NotEmpty(t, token)

	// 验证生成的token
	verifiedTenantID, err := tm.VerifyToken(token)
	assert.NoError(t, err)
	assert.Equal(t, tenantID, verifiedTenantID)
}

func TestTokenManager_RemoveToken(t *testing.T) {
	tm, err := NewTokenManager(TokenManagerConfig{
		TokenType:  "hmac",
		HMACSecret: "test-secret",
	})
	require.NoError(t, err)

	tenantID := "test-tenant"
	token := "test-token"

	// 注册并验证
	tm.RegisterToken(tenantID, token)
	_, err = tm.VerifyToken(token)
	assert.NoError(t, err)

	// 删除token
	tm.RemoveToken(tenantID)

	// 验证token应失败
	_, err = tm.VerifyToken(token)
	assert.Error(t, err)
}

func TestTokenManager_ListTenants(t *testing.T) {
	tm, err := NewTokenManager(TokenManagerConfig{
		TokenType:  "hmac",
		HMACSecret: "test-secret",
	})
	require.NoError(t, err)

	// 注册多个租户
	tm.RegisterToken("alice", "token-alice")
	tm.RegisterToken("bob", "token-bob")
	tm.RegisterToken("charlie", "token-charlie")

	// 列出租户
	tenants := tm.ListTenants()
	assert.Len(t, tenants, 3)
	assert.Contains(t, tenants, "alice")
	assert.Contains(t, tenants, "bob")
	assert.Contains(t, tenants, "charlie")
}

func TestTokenManager_BearerTokenPrefix(t *testing.T) {
	tm, err := NewTokenManager(TokenManagerConfig{
		TokenType:  "hmac",
		HMACSecret: "test-secret",
	})
	require.NoError(t, err)

	tenantID := "test-tenant"
	token := "test-token"
	tm.RegisterToken(tenantID, token)

	// 测试带Bearer前缀的token
	verifiedTenantID, err := tm.VerifyToken("Bearer " + token)
	assert.NoError(t, err)
	assert.Equal(t, tenantID, verifiedTenantID)

	// 测试带空格的token
	verifiedTenantID, err = tm.VerifyToken("  " + token + "  ")
	assert.NoError(t, err)
	assert.Equal(t, tenantID, verifiedTenantID)
}


