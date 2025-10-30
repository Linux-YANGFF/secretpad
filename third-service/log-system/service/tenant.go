package service

import (
	"context"
	"os"
	"strings"

	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/metadata"
	"google.golang.org/grpc/status"
)

// TenantMetadataKey 定义客户端需要传递的租户标识 header
const TenantMetadataKey = "x-tenant-id"

type tenantContextKey struct{}

var (
	ctxTenantKey          = tenantContextKey{}
	defaultTenantEnvKey   = "LOG_SYSTEM_DEFAULT_TENANT"
	permissionDeniedError = status.Error(codes.PermissionDenied, "tenant_id mismatch")
	missingTenantError    = status.Error(codes.Unauthenticated, "tenant_id is required")
)

// TenantUnaryServerInterceptor 将租户信息注入 context，供后续业务逻辑使用。
func TenantUnaryServerInterceptor() grpc.UnaryServerInterceptor {
	return func(ctx context.Context, req interface{}, info *grpc.UnaryServerInfo, handler grpc.UnaryHandler) (interface{}, error) {
		tenantID := extractTenantFromMetadata(ctx)
		if tenantID != "" {
			ctx = context.WithValue(ctx, ctxTenantKey, tenantID)
		}
		return handler(ctx, req)
	}
}

// resolveTenantID 校验租户标识，优先使用上下文中的信息，必要时回退到请求或默认值。
func resolveTenantID(ctx context.Context, claimedTenant string) (string, error) {
	claimedTenant = strings.TrimSpace(claimedTenant)
	ctxTenant := tenantFromContext(ctx)
	if ctxTenant != "" {
		if claimedTenant != "" && !strings.EqualFold(ctxTenant, claimedTenant) {
			return "", permissionDeniedError
		}
		return ctxTenant, nil
	}
	if claimedTenant != "" {
		return claimedTenant, nil
	}
	if fallback := strings.TrimSpace(os.Getenv(defaultTenantEnvKey)); fallback != "" {
		return fallback, nil
	}
	return "", missingTenantError
}

// tenantFromContext 读取 context 中缓存的租户标识。
func tenantFromContext(ctx context.Context) string {
	if ctx == nil {
		return ""
	}
	if value, ok := ctx.Value(ctxTenantKey).(string); ok {
		return strings.TrimSpace(value)
	}
	return ""
}

func extractTenantFromMetadata(ctx context.Context) string {
	md, ok := metadata.FromIncomingContext(ctx)
	if !ok {
		return ""
	}
	values := md.Get(TenantMetadataKey)
	if len(values) == 0 {
		return ""
	}
	return strings.TrimSpace(values[0])
}
