package main

import (
	"context"
	"errors"
	"flag"
	"io"
	"math/rand"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"third-service/common/config"
	"third-service/common/db"
	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/service"

	"github.com/prometheus/client_golang/prometheus/promhttp"
	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
	"github.com/zeromicro/go-zero/zrpc"
	"google.golang.org/grpc"
	"google.golang.org/grpc/health"
	healthpb "google.golang.org/grpc/health/grpc_health_v1"
	"google.golang.org/grpc/reflection"
)

var configFile = flag.String("f", "/etc/log-system/log-system.yaml", "配置文件路径")
var metricsServer *http.Server

func main() {
	flag.Parse()
	rand.Seed(time.Now().UnixNano())

	logLevel := os.Getenv("LOG_LEVEL")
	if logLevel == "" {
		logLevel = "info"
	}
	logx.MustSetup(logx.LogConf{
		ServiceName: "log-system",
		Mode:        "console",
		Encoding:    "json",
		Level:       logLevel,
	})
	defer logx.Close()

	cfg, err := config.LoadConfig(*configFile)
	if err != nil {
		logx.Errorf("Failed to load configuration: %v", err)
		os.Exit(1)
	}
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	conn, err := db.NewMysqlConnFromConfig(&cfg.MySQL)
	if err != nil {
		logx.Errorf("Failed to connect to database: %v", err)
		os.Exit(1)
	}

	logModel := model.NewLogModel(conn)
	logService := service.NewLogService(logModel)

	rpcConfig := zrpc.RpcServerConf{
		ListenOn: cfg.ListenOn,
		Timeout:  15000,
		Middlewares: zrpc.ServerMiddlewaresConf{
			Trace:      true,
			Recover:    true,
			Stat:       true,
			Prometheus: true,
			Breaker:    true,
		},
	}

	server := zrpc.MustNewServer(rpcConfig, func(grpcServer *grpc.Server) {
		pb.RegisterLogServiceServer(grpcServer, logService)

		healthServer := health.NewServer()
		healthServer.SetServingStatus("", healthpb.HealthCheckResponse_SERVING)
		healthpb.RegisterHealthServer(grpcServer, healthServer)
		reflection.Register(grpcServer)
	})

	metricsMux := http.NewServeMux()
	metricsMux.Handle("/metrics", promhttp.Handler())
	metricsServer = &http.Server{
		Addr:    ":9091",
		Handler: metricsMux,
	}
	go func() {
		logx.Infof("Starting metrics server at :9091")
		if err := metricsServer.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			logx.Errorf("Metrics server failed: %v", err)
		}
	}()

	shutdown := make(chan os.Signal, 1)
	signal.Notify(shutdown, syscall.SIGINT, syscall.SIGTERM, syscall.SIGQUIT)

	go func() {
		logx.Infof("Starting gRPC server at %s...", cfg.ListenOn)
		server.Start()
	}()

	sig := <-shutdown
	logx.Infof("Received signal: %v, starting graceful shutdown...", sig)

	gracefulStop(ctx, server, logService, conn)

	logx.Info("Shutdown complete.")
}

func gracefulStop(ctx context.Context, server *zrpc.RpcServer, svc *service.LogService, conn sqlx.SqlConn) {
	shutdownCtx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	if metricsServer != nil {
		logx.Info("Shutting down metrics server...")
		if err := metricsServer.Shutdown(shutdownCtx); err != nil {
			logx.Errorf("Metrics server shutdown error: %v", err)
		} else {
			logx.Info("Metrics server stopped.")
		}
	}

	logx.Info("Stopping gRPC server...")
	server.Stop()

	logx.Info("Waiting for log service shutdown...")
	if svc != nil {
		svc.WaitForShutdown()
	}
	logx.Info("Log service finished shutdown.")

	logx.Info("Closing database connection...")
	if closer, ok := conn.(io.Closer); ok {
		if err := closer.Close(); err != nil {
			logx.Errorf("Failed to close database connection: %v", err)
		} else {
			logx.Info("Database connection closed.")
		}
	} else {
		logx.Errorf("Database connection does not implement io.Closer.")
	}
}
