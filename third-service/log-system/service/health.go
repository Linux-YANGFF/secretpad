package service

import (
	"context"

	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
	healthpb "google.golang.org/grpc/health/grpc_health_v1"
)

// HealthService 实现健康检查
type HealthService struct {
	healthpb.UnimplementedHealthServer
	statusMap map[string]healthpb.HealthCheckResponse_ServingStatus
	db        sqlx.SqlConn // 添加数据库连接
}

// NewHealthService 创建新的健康检查服务
func NewHealthService(db sqlx.SqlConn) *HealthService {
	return &HealthService{
		statusMap: make(map[string]healthpb.HealthCheckResponse_ServingStatus),
		db:        db,
	}
}

// Check 检查服务健康状态
func (s *HealthService) Check(ctx context.Context, req *healthpb.HealthCheckRequest) (*healthpb.HealthCheckResponse, error) {
	// 检查数据库连接
	if req.Service == "database" {
		// 执行简单查询检查数据库连接
		if err := s.checkDatabaseConnection(ctx); err != nil {
			return &healthpb.HealthCheckResponse{
				Status: healthpb.HealthCheckResponse_NOT_SERVING,
			}, nil
		}
	}

	if status, ok := s.statusMap[req.Service]; ok {
		return &healthpb.HealthCheckResponse{
			Status: status,
		}, nil
	}
	return &healthpb.HealthCheckResponse{
		Status: healthpb.HealthCheckResponse_SERVING,
	}, nil
}

// 数据库连接检查
func (s *HealthService) checkDatabaseConnection(ctx context.Context) error {
	// 使用数据库连接执行简单查询
	_, err := s.db.ExecCtx(ctx, "SELECT 1")
	if err != nil {
		logx.Errorf("Database health check failed: %v", err)
		return err
	}
	return nil
}

// Watch 监控服务健康状态
func (s *HealthService) Watch(req *healthpb.HealthCheckRequest, server healthpb.Health_WatchServer) error {
	status := healthpb.HealthCheckResponse_SERVING
	if s, ok := s.statusMap[req.Service]; ok {
		status = s
	}

	err := server.Send(&healthpb.HealthCheckResponse{
		Status: status,
	})
	if err != nil {
		return err
	}

	// 这里可以实现完整的监控
	// 在实际实现中应该监听状态变化并发送通知
	<-server.Context().Done()
	return nil
}

// SetStatus 设置服务状态
func (s *HealthService) SetStatus(service string, status healthpb.HealthCheckResponse_ServingStatus) {
	s.statusMap[service] = status
}
