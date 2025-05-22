package service

import (
	"context"
	"fmt"
	"time"

	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
	healthpb "google.golang.org/grpc/health/grpc_health_v1"
)

// HealthService 实现gRPC健康检查服务
type HealthService struct {
	healthpb.UnimplementedHealthServer
	statusMap map[string]healthpb.HealthCheckResponse_ServingStatus
	db        sqlx.SqlConn // 数据库连接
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
			logx.Errorf("数据库健康检查失败: %v", err)
			return &healthpb.HealthCheckResponse{
				Status: healthpb.HealthCheckResponse_NOT_SERVING,
			}, nil
		}
	}

	// 检查指定服务状态
	if status, ok := s.statusMap[req.Service]; ok {
		return &healthpb.HealthCheckResponse{
			Status: status,
		}, nil
	}

	// 默认返回健康状态
	return &healthpb.HealthCheckResponse{
		Status: healthpb.HealthCheckResponse_SERVING,
	}, nil
}

// 数据库连接检查
func (s *HealthService) checkDatabaseConnection(ctx context.Context) error {
	// 添加超时控制
	ctx, cancel := context.WithTimeout(ctx, 3*time.Second)
	defer cancel()

	// 使用数据库连接执行简单查询，检查MySQL服务是否正常
	var result int
	err := s.db.QueryRowCtx(ctx, &result, "SELECT 1")
	if err != nil {
		return fmt.Errorf("数据库连接检查失败: %w", err)
	}

	// 检查查询结果是否为1
	if result != 1 {
		return fmt.Errorf("数据库查询结果异常: 期望值=1, 实际值=%d", result)
	}

	return nil
}

// Watch 监控服务健康状态
func (s *HealthService) Watch(req *healthpb.HealthCheckRequest, server healthpb.Health_WatchServer) error {
	// 简单实现，仅返回当前状态
	var status healthpb.HealthCheckResponse_ServingStatus

	if req.Service == "database" {
		if err := s.checkDatabaseConnection(server.Context()); err != nil {
			status = healthpb.HealthCheckResponse_NOT_SERVING
		} else {
			status = healthpb.HealthCheckResponse_SERVING
		}
	} else if st, ok := s.statusMap[req.Service]; ok {
		status = st
	} else {
		status = healthpb.HealthCheckResponse_SERVING
	}

	return server.Send(&healthpb.HealthCheckResponse{
		Status: status,
	})
}

// SetStatus 设置服务状态
func (s *HealthService) SetStatus(service string, status healthpb.HealthCheckResponse_ServingStatus) {
	s.statusMap[service] = status
	logx.Infof("服务 %s 的健康状态已设置为 %v", service, status)
}
