package middlewares

import (
	"context"
	"fmt"
	"time"

	"github.com/prometheus/client_golang/prometheus"
	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stat"
	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
)

type Middlewares struct {
	Trace      bool
	Recovery   bool
	Metrics    bool
	RateLimit  bool
	Prometheus bool
}

// UnaryServerInterceptors 返回一组一元拦截器
func (m *Middlewares) UnaryServerInterceptors() []grpc.UnaryServerInterceptor {
	var interceptors []grpc.UnaryServerInterceptor

	// 链路追踪拦截器
	if m.Trace {
		interceptors = append(interceptors, traceUnaryServerInterceptor())
	}

	// 恢复拦截器
	if m.Recovery {
		interceptors = append(interceptors, recoveryUnaryServerInterceptor())
	}

	// 断路器拦截器
	if m.Metrics {
		interceptors = append(interceptors, metricUnaryServerInterceptor())
	}

	return interceptors
}

// 链路追踪一元拦截器
func traceUnaryServerInterceptor() grpc.UnaryServerInterceptor {
	return func(ctx context.Context, req interface{}, info *grpc.UnaryServerInfo, handler grpc.UnaryHandler) (interface{}, error) {
		// 实现链路追踪逻辑
		return handler(ctx, req)
	}
}

// 恢复一元拦截器
func recoveryUnaryServerInterceptor() grpc.UnaryServerInterceptor {
	return func(ctx context.Context, req interface{}, info *grpc.UnaryServerInfo, handler grpc.UnaryHandler) (resp interface{}, err error) {
		defer func() {
			if r := recover(); r != nil {
				logx.WithContext(ctx).Errorf("GRPC panic: %v", r)
				err = status.Errorf(codes.Internal, "Internal server error")
			}
		}()

		return handler(ctx, req)
	}
}

// 指标一元拦截器
func metricUnaryServerInterceptor() grpc.UnaryServerInterceptor {
	// 定义指标
	var (
		requestCounter = prometheus.NewCounterVec(
			prometheus.CounterOpts{
				Name: "grpc_server_requests_total",
				Help: "Total number of gRPC requests received",
			},
			[]string{"method", "status"},
		)
		requestDuration = prometheus.NewHistogramVec(
			prometheus.HistogramOpts{
				Name:    "grpc_server_request_duration_seconds",
				Help:    "Duration of gRPC requests in seconds",
				Buckets: prometheus.DefBuckets,
			},
			[]string{"method", "status"},
		)
	)

	// 注册指标
	prometheus.MustRegister(requestCounter, requestDuration)

	return func(ctx context.Context, req interface{}, info *grpc.UnaryServerInfo, handler grpc.UnaryHandler) (interface{}, error) {
		startTime := time.Now()
		resp, err := handler(ctx, req)
		duration := time.Since(startTime)

		// 记录请求指标
		method := info.FullMethod
		code := "ok"
		if err != nil {
			code = status.Code(err).String()
		}

		// 更新Prometheus指标
		requestCounter.WithLabelValues(method, code).Inc()
		requestDuration.WithLabelValues(method, code).Observe(duration.Seconds())

		// 也可以同时记录到日志
		message := fmt.Sprintf("Method: %s, Duration: %v, Status: %s",
			method, duration, code)
		stat.Report(message)

		return resp, err
	}
}
