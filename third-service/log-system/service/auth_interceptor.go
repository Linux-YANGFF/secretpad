package service

import (
	"context"
	"crypto/x509"
	"fmt"

	"third-service/log-system/auth"

	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/credentials"
	"google.golang.org/grpc/metadata"
	"google.golang.org/grpc/peer"
	"google.golang.org/grpc/status"

	"github.com/zeromicro/go-zero/core/logx"
)

// AuthMode 认证模式
type AuthMode string

const (
	// AuthModeCertOnly 仅证书认证
	AuthModeCertOnly AuthMode = "cert_only"

	// AuthModeTokenOnly 仅Token认证
	AuthModeTokenOnly AuthMode = "token_only"

	// AuthModeBoth 证书和Token双重认证
	AuthModeBoth AuthMode = "both"

	// AuthModeDisabled 禁用认证（仅用于开发测试）
	AuthModeDisabled AuthMode = "disabled"
)

// AuthConfig 认证配置
type AuthConfig struct {
	// 认证模式
	Mode AuthMode

	// 证书管理器
	CertManager *auth.CertManager

	// Token管理器
	TokenManager *auth.TokenManager

	// 是否允许租户ID不匹配（仅用于调试）
	AllowTenantMismatch bool
}

// AuthInterceptor 认证拦截器
type AuthInterceptor struct {
	config AuthConfig
}

// NewAuthInterceptor 创建认证拦截器
func NewAuthInterceptor(config AuthConfig) *AuthInterceptor {
	return &AuthInterceptor{
		config: config,
	}
}

// UnaryServerInterceptor 一元RPC认证拦截器
func (ai *AuthInterceptor) UnaryServerInterceptor() grpc.UnaryServerInterceptor {
	return func(ctx context.Context, req interface{}, info *grpc.UnaryServerInfo, handler grpc.UnaryHandler) (interface{}, error) {
		// 如果认证被禁用，直接通过
		if ai.config.Mode == AuthModeDisabled {
			logx.Info("认证已禁用，这仅应在开发环境使用！")
			return handler(ctx, req)
		}

		// 执行认证
		tenantID, err := ai.authenticate(ctx)
		if err != nil {
			logx.Errorf("认证失败: %v, method: %s", err, info.FullMethod)
			return nil, status.Errorf(codes.Unauthenticated, "authentication failed: %v", err)
		}

		// 将租户ID注入到context中
		ctx = context.WithValue(ctx, ctxTenantKey, tenantID)
		logx.Infof("认证成功: tenant=%s, method=%s", tenantID, info.FullMethod)

		// 调用实际的处理器
		return handler(ctx, req)
	}
}

// authenticate 执行认证逻辑
func (ai *AuthInterceptor) authenticate(ctx context.Context) (string, error) {
	var certTenantID string
	var tokenTenantID string
	var certErr error
	var tokenErr error

	// 根据认证模式执行相应的认证
	switch ai.config.Mode {
	case AuthModeCertOnly:
		certTenantID, certErr = ai.authenticateWithCert(ctx)
		if certErr != nil {
			return "", fmt.Errorf("certificate authentication failed: %w", certErr)
		}
		return certTenantID, nil

	case AuthModeTokenOnly:
		tokenTenantID, tokenErr = ai.authenticateWithToken(ctx)
		if tokenErr != nil {
			return "", fmt.Errorf("token authentication failed: %w", tokenErr)
		}
		return tokenTenantID, nil

	case AuthModeBoth:
		// 双重认证：证书和Token都必须验证通过
		certTenantID, certErr = ai.authenticateWithCert(ctx)
		if certErr != nil {
			return "", fmt.Errorf("certificate authentication failed: %w", certErr)
		}

		tokenTenantID, tokenErr = ai.authenticateWithToken(ctx)
		if tokenErr != nil {
			return "", fmt.Errorf("token authentication failed: %w", tokenErr)
		}

		// 验证从证书和Token中提取的租户ID是否一致
		if certTenantID != tokenTenantID {
			if !ai.config.AllowTenantMismatch {
				return "", fmt.Errorf("tenant ID mismatch: cert=%s, token=%s", certTenantID, tokenTenantID)
			}
			logx.Infof("租户ID不匹配（已允许）: cert=%s, token=%s", certTenantID, tokenTenantID)
		}

		return certTenantID, nil

	default:
		return "", fmt.Errorf("unknown authentication mode: %s", ai.config.Mode)
	}
}

// authenticateWithCert 使用证书认证
func (ai *AuthInterceptor) authenticateWithCert(ctx context.Context) (string, error) {
	if ai.config.CertManager == nil {
		return "", fmt.Errorf("certificate manager not configured")
	}

	// 从context中获取peer信息
	p, ok := peer.FromContext(ctx)
	if !ok {
		return "", fmt.Errorf("failed to get peer from context")
	}

	// 提取TLS信息
	tlsInfo, ok := p.AuthInfo.(credentials.TLSInfo)
	if !ok {
		return "", fmt.Errorf("failed to get TLS info from peer")
	}

	// 检查是否有客户端证书
	if len(tlsInfo.State.PeerCertificates) == 0 {
		return "", fmt.Errorf("no client certificate provided")
	}

	// 获取客户端证书（链中的第一个证书）
	clientCert := tlsInfo.State.PeerCertificates[0]

	// 使用CertManager验证证书并提取租户ID
	tenantID, err := ai.config.CertManager.VerifyCertificate(clientCert)
	if err != nil {
		return "", fmt.Errorf("certificate verification failed: %w", err)
	}

	logx.Infof("证书认证成功: tenant=%s, CN=%s", tenantID, clientCert.Subject.CommonName)
	return tenantID, nil
}

// authenticateWithToken 使用Token认证
func (ai *AuthInterceptor) authenticateWithToken(ctx context.Context) (string, error) {
	if ai.config.TokenManager == nil {
		return "", fmt.Errorf("token manager not configured")
	}

	// 从metadata中提取Token
	md, ok := metadata.FromIncomingContext(ctx)
	if !ok {
		return "", fmt.Errorf("failed to get metadata from context")
	}

	// 尝试从authorization header获取token
	authHeaders := md.Get("authorization")
	if len(authHeaders) == 0 {
		return "", fmt.Errorf("authorization header not found")
	}

	tokenString := authHeaders[0]
	if tokenString == "" {
		return "", fmt.Errorf("authorization token is empty")
	}

	// 验证Token并提取租户ID
	tenantID, err := ai.config.TokenManager.VerifyToken(tokenString)
	if err != nil {
		return "", fmt.Errorf("token verification failed: %w", err)
	}

	logx.Infof("Token认证成功: tenant=%s", tenantID)
	return tenantID, nil
}

// StreamServerInterceptor 流式RPC认证拦截器
func (ai *AuthInterceptor) StreamServerInterceptor() grpc.StreamServerInterceptor {
	return func(srv interface{}, ss grpc.ServerStream, info *grpc.StreamServerInfo, handler grpc.StreamHandler) error {
		// 如果认证被禁用，直接通过
		if ai.config.Mode == AuthModeDisabled {
			logx.Info("认证已禁用，这仅应在开发环境使用！")
			return handler(srv, ss)
		}

		// 执行认证
		tenantID, err := ai.authenticate(ss.Context())
		if err != nil {
			logx.Errorf("认证失败: %v, method: %s", err, info.FullMethod)
			return status.Errorf(codes.Unauthenticated, "authentication failed: %v", err)
		}

		// 将租户ID注入到context中
		ctx := context.WithValue(ss.Context(), ctxTenantKey, tenantID)
		wrappedStream := &wrappedServerStream{
			ServerStream: ss,
			ctx:          ctx,
		}

		logx.Infof("认证成功: tenant=%s, method=%s", tenantID, info.FullMethod)

		// 调用实际的处理器
		return handler(srv, wrappedStream)
	}
}

// wrappedServerStream 包装的ServerStream，用于注入context
type wrappedServerStream struct {
	grpc.ServerStream
	ctx context.Context
}

func (w *wrappedServerStream) Context() context.Context {
	return w.ctx
}

// ExtractClientCert 从context中提取客户端证书（辅助函数）
func ExtractClientCert(ctx context.Context) (*x509.Certificate, error) {
	p, ok := peer.FromContext(ctx)
	if !ok {
		return nil, fmt.Errorf("failed to get peer from context")
	}

	tlsInfo, ok := p.AuthInfo.(credentials.TLSInfo)
	if !ok {
		return nil, fmt.Errorf("failed to get TLS info from peer")
	}

	if len(tlsInfo.State.PeerCertificates) == 0 {
		return nil, fmt.Errorf("no client certificate provided")
	}

	return tlsInfo.State.PeerCertificates[0], nil
}
