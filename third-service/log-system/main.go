package main

import (
	"context"
	_ "crypto/tls" // 用于main_auth_helpers.go中的TLS配置
	"flag"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"runtime"
	"runtime/debug"
	"strconv"
	"time"

	"third-service/common/config"
	"third-service/common/db"
	"third-service/common/rest"
	_ "third-service/log-system/auth" // 用于main_auth_helpers.go中的认证管理器
	"third-service/log-system/initializer"
	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/service"
	"third-service/log-system/utils/errcode"

	"github.com/prometheus/client_golang/prometheus/promhttp"
	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
	"google.golang.org/grpc"
	"google.golang.org/grpc/credentials"
	"google.golang.org/grpc/health/grpc_health_v1"
	"google.golang.org/grpc/reflection"
)

var (
	configFile = flag.String("f", "etc/log.yaml", "the config file")
	healthPort = flag.Int("health-port", 8866, "the health check port")
	entryPoint = flag.String("entrypoint", "init", "the entry point")
	lang       = flag.String("lang", "zh", "language (en/zh)")
)

func main() {
	// 解析命令行参数
	flag.Parse()

	// 设置全局默认语言
	setDefaultLanguage()

	// 根据入口点决定执行方式
	switch *entryPoint {
	case "init":
		// 初始化日志系统
		err := initializer.InitLogSystem(*configFile)
		if err != nil {
			fmt.Printf("初始化日志系统失败：%v\n", err)
			os.Exit(1)
		}
		os.Exit(0)
	case "grpc":
		// 启动GRPC服务
		startGRPCServer()
	case "rest":
		// 启动REST服务
		startRESTServer()
	default:
		fmt.Printf("未知的入口点：%s\n", *entryPoint)
		os.Exit(1)
	}
}

// setDefaultLanguage 设置默认语言
func setDefaultLanguage() {
	// 从环境变量获取语言配置
	envLang := os.Getenv("LOG_SYSTEM_LANG")
	if envLang != "" {
		*lang = envLang
	}

	// 设置默认语言
	switch *lang {
	case "zh":
		errcode.SetDefaultLanguage(errcode.LangZH)
	case "en":
		errcode.SetDefaultLanguage(errcode.LangEN)
	default:
		errcode.SetDefaultLanguage(errcode.LangZH) // 默认使用中文
	}
}

// startGRPCServer 启动GRPC服务
func startGRPCServer() {
	// 加载配置 - 改用 common/config/LoadConfig 以确保解密逻辑一致
	appConfig, loadErr := config.LoadConfig(*configFile)
	if loadErr != nil {
		// 尝试使用 errcode 记录错误，如果 errcode 本身初始化依赖配置，则可能早期阶段无法使用
		fmt.Printf("加载配置文件失败：%v\n", loadErr) // 早期错误使用 fmt
		logx.Errorf("加载配置文件失败：%v", loadErr)  // 也尝试使用 logx
		os.Exit(1)
	}
	// 假设 LoadConfig 返回 *config.Config，如果不是，需要调整对 appConfig 的使用
	c := *appConfig

	// 配置日志级别
	configLogLevel(c.LogLevel)

	// 创建日志模型（支持单库和多租户模式）
	var logModel *model.LogModel
	var healthCheckConn sqlx.SqlConn // 用于健康检查的数据库连接

	if c.TenantDB.Enabled {
		logx.Info("启用多租户数据库隔离模式")

		// 创建TenantDBManager配置
		tenantDBConfig := &model.TenantDBConfig{
			ControlDBConfig:          c.TenantDB.ControlDB,
			TenantDBTemplate:         c.TenantDB.TenantTemplate,
			DatabasePrefix:           c.TenantDB.DatabasePrefix,
			AutoCreateDB:             c.TenantDB.AutoCreateDB,
			DefaultSyslogRetention:   c.TenantDB.SyslogRetention,
			DefaultAdminlogRetention: c.TenantDB.AdminlogRetention,
		}

		// 初始化TenantDBManager
		tenantDBManager, err := model.NewTenantDBManager(tenantDBConfig)
		if err != nil {
			logErr := errcode.Wrap(errcode.ErrDatabaseConnect, err).SetLanguage(errcode.GetDefaultLanguage())
			logx.Errorf("初始化TenantDBManager失败：%v", logErr)
			os.Exit(1)
		}

		// 使用多租户模式创建LogModel
		logModel = model.NewLogModelWithTenantDB(tenantDBManager)
		logx.Infof("多租户模式已启用，已加载 %d 个租户", len(tenantDBManager.ListTenants()))

		// 使用主控数据库连接进行健康检查
		healthCheckConn, err = db.NewMysqlConnFromConfig(&c.TenantDB.ControlDB)
		if err != nil {
			logErr := errcode.Wrap(errcode.ErrDatabaseConnect, err).SetLanguage(errcode.GetDefaultLanguage())
			logx.Errorf("无法连接主控数据库：%v", logErr)
			os.Exit(1)
		}
	} else {
		logx.Info("使用单数据库模式（向后兼容）")

		// 单数据库模式（向后兼容）
		dbConn, err := db.NewMysqlConnFromConfig(&c.MySQL)
		if err != nil {
			logErr := errcode.Wrap(errcode.ErrDatabaseConnect, err).SetLanguage(errcode.GetDefaultLanguage())
			logx.Errorf("无法连接数据库：%v", logErr)
			os.Exit(1)
		}
		logModel = model.NewLogModel(dbConn)
		healthCheckConn = dbConn
	}

	// 线程管理
	concurrency := 10
	if val := os.Getenv("LOG_SERVICE_CONCURRENCY"); val != "" {
		if num, err := strconv.Atoi(val); err == nil && num > 0 {
			concurrency = num
		}
	}

	// 创建日志服务
	logService := service.NewLogService(logModel, concurrency)

	// 创建健康检查服务
	healthService := service.NewHealthService(healthCheckConn)

	// 初始化认证系统
	authMode := getAuthMode()
	var authInterceptor *service.AuthInterceptor
	var tlsCredentials credentials.TransportCredentials

	if authMode != service.AuthModeDisabled {
		// 初始化证书管理器
		certManager, err := initCertManager()
		if err != nil && authMode != service.AuthModeTokenOnly {
			logx.Errorf("初始化证书管理器失败: %v", err)
			os.Exit(1)
		}

		// 初始化Token管理器
		tokenManager, err := initTokenManager()
		if err != nil && authMode != service.AuthModeCertOnly {
			logx.Errorf("初始化Token管理器失败: %v", err)
			os.Exit(1)
		}

		// 创建认证拦截器
		authInterceptor = service.NewAuthInterceptor(service.AuthConfig{
			Mode:                authMode,
			CertManager:         certManager,
			TokenManager:        tokenManager,
			AllowTenantMismatch: getBoolEnv("LOG_SYSTEM_ALLOW_TENANT_MISMATCH", false),
		})

		// 配置mTLS（如果需要证书认证）
		if authMode == service.AuthModeCertOnly || authMode == service.AuthModeBoth {
			tlsConfig, err := certManager.CreateTLSConfig(
				getEnv("LOG_SYSTEM_SERVER_CERT", "/etc/log-system-certs/server/server.crt"),
				getEnv("LOG_SYSTEM_SERVER_KEY", "/etc/log-system-certs/server/server.key"),
			)
			if err != nil {
				logx.Errorf("创建TLS配置失败: %v", err)
				os.Exit(1)
			}
			tlsCredentials = credentials.NewTLS(tlsConfig)
			logx.Info("mTLS已启用")
		}
	}

	// 创建GRPC服务器
	listenAddr := c.ListenOn
	if envListenAddr := os.Getenv("LOG_SERVICE_PORT"); envListenAddr != "" {
		listenAddr = fmt.Sprintf(":%s", envListenAddr)
	}

	// 构建服务器选项
	serverOpts := []grpc.ServerOption{}

	// 添加TLS凭证（如果启用）
	if tlsCredentials != nil {
		serverOpts = append(serverOpts, grpc.Creds(tlsCredentials))
	}

	// 添加拦截器链
	interceptors := []grpc.UnaryServerInterceptor{
		service.TenantUnaryServerInterceptor(),
	}
	if authInterceptor != nil {
		interceptors = append(interceptors, authInterceptor.UnaryServerInterceptor())
	}
	serverOpts = append(serverOpts, grpc.ChainUnaryInterceptor(interceptors...))

	// 创建服务器
	server := grpc.NewServer(serverOpts...)

	// 注册GRPC服务
	pb.RegisterLogServiceServer(server, logService)
	grpc_health_v1.RegisterHealthServer(server, healthService)

	// 开启反射，支持gRPC工具
	reflection.Register(server)

	// 启动健康检查服务
	go startHealthCheckServer()

	// 启动日志自动清理服务
	if getBoolEnv("LOG_SYSTEM_ENABLE_CLEANUP", true) {
		if c.TenantDB.Enabled {
			// 多租户模式：暂时禁用日志清理
			// TODO: 实现针对每个租户数据库的日志清理
			logx.Info("多租户模式下日志清理功能暂未启用，请手动管理分区")
		} else {
			// 单库模式：使用原有的日志清理
			dbConn, _ := db.NewMysqlConnFromConfig(&c.MySQL)
			startLogCleanup(dbConn)
		}
	}

	// 启动服务
	logx.Infof("启动gRPC服务，监听 %s", listenAddr)
	listener, err := net.Listen("tcp", listenAddr)
	if err != nil {
		logErr := errcode.Wrap(errcode.ErrServiceUnavail, err).SetLanguage(errcode.GetDefaultLanguage())
		logx.Errorf("无法创建监听器：%v", logErr)
		os.Exit(1)
	}
	defer listener.Close()

	if err := server.Serve(listener); err != nil {
		logErr := errcode.Wrap(errcode.ErrServiceUnavail, err).SetLanguage(errcode.GetDefaultLanguage())
		logx.Errorf("启动gRPC服务失败：%v", logErr)
		os.Exit(1)
	}
}

// startRESTServer 启动REST服务
func startRESTServer() {
	// 加载配置 - 改用 common/config/LoadConfig
	appConfig, loadErr := config.LoadConfig(*configFile)
	if loadErr != nil {
		fmt.Printf("加载配置文件失败：%v\n", loadErr)
		logx.Errorf("加载配置文件失败：%v", loadErr)
		os.Exit(1)
	}
	c := *appConfig // 假设 LoadConfig 返回 *config.Config

	// 配置日志级别
	configLogLevel(c.LogLevel)

	// 启动REST服务
	logx.Info("启动REST服务")
	server := rest.NewServerManager(c.Rest.Host, c.Rest.Port)
	defer server.Stop()

	// 注册路由
	// TODO: 实现REST接口

	// 启动服务
	server.Start()
}

// startHealthCheckServer 启动健康检查服务
func startHealthCheckServer() {
	// 创建一个单独的HTTP服务器
	mux := http.NewServeMux()
	mux.Handle("/metrics", promhttp.Handler())
	mux.HandleFunc("/health", func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusOK)
		w.Write([]byte("ok"))
	})

	// 创建HTTP服务器并配置超时
	server := &http.Server{
		Addr:         fmt.Sprintf(":%d", *healthPort),
		Handler:      mux,
		ReadTimeout:  5 * time.Second,
		WriteTimeout: 10 * time.Second,
		IdleTimeout:  60 * time.Second,
	}

	// 捕获服务器关闭信号的通道
	idleConnsClosed := make(chan struct{})

	// 在goroutine中启动服务器
	go func() {
		logx.Infof("启动健康检查服务，监听 %d", *healthPort)

		// 启动服务器，当服务器被关闭时，ListenAndServe将返回错误
		if err := server.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			logErr := errcode.Wrap(errcode.ErrServiceUnavail, err).SetLanguage(errcode.GetDefaultLanguage())
			logx.Errorf("启动健康检查服务失败：%v", logErr)
		}

		// 服务器已关闭，通知主goroutine
		close(idleConnsClosed)
	}()

	// 注册信号处理，在应用程序关闭时优雅地关闭HTTP服务器
	// 注意：这里无法真正阻塞等待，因为函数必须继续执行
	// 程序退出时，HTTP服务器会作为资源自动清理
}

// configLogLevel 配置日志级别
func configLogLevel(logLevel string) {
	switch logLevel {
	case "debug":
		logx.SetLevel(logx.DebugLevel)
	case "info":
		logx.SetLevel(logx.InfoLevel)
	case "error":
		logx.SetLevel(logx.ErrorLevel)
	case "severe":
		logx.SetLevel(logx.SevereLevel)
	default:
		logx.SetLevel(logx.InfoLevel)
	}
	logx.Infof("设置日志级别为 %s", logLevel)
}

func gracefulStop(ctx context.Context, server *grpc.Server, svc *service.LogService, conn io.Closer) {
	// 设置context的deadline，确保即使有问题也会超时退出
	shutdownCtx, cancel := context.WithTimeout(ctx, 30*time.Second)
	defer cancel()

	logx.Info("Stopping gRPC server...")
	// 优雅停止gRPC服务器，使其不再接受新连接，但完成已有请求
	server.GracefulStop()

	logx.Info("Waiting for log service shutdown...")
	if svc != nil {
		// 停止日志服务，等待处理中的任务完成
		svc.GracefulStop()
	}
	logx.Info("Log service finished shutdown.")

	logx.Info("Closing database connection...")
	if conn != nil {
		if closer, ok := conn.(io.Closer); ok {
			// 确保数据库连接在退出前关闭
			if err := closer.Close(); err != nil {
				logx.Errorf("Failed to close database connection: %v", err)
			} else {
				logx.Info("Database connection closed.")
			}
		} else {
			logx.Errorf("Database connection does not implement io.Closer.")
		}
	} else {
		logx.Infof("Database connection is nil, nothing to close.")
	}

	// 等待所有请求处理完成或超时
	select {
	case <-shutdownCtx.Done():
		if shutdownCtx.Err() == context.DeadlineExceeded {
			logx.Errorf("Graceful shutdown timed out, forcing exit")
		}
	default:
		logx.Info("Graceful shutdown completed")
	}

	// 最后资源释放检查
	runtime.GC()
	debug.FreeOSMemory()
	logx.Info("Graceful shutdown completed, process exiting")
}
