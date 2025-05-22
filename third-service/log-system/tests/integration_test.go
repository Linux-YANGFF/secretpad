//go:build integration
// +build integration

package integration

import (
	"context"
	"fmt"
	"os"
	"testing"
	"time"

	"github.com/stretchr/testify/assert"
	"github.com/zeromicro/go-zero/core/stores/sqlx"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/service"
)

// 设置测试数据库连接
func setupTestDB() (sqlx.SqlConn, error) {
	// 从环境变量获取数据库配置
	host := os.Getenv("MYSQL_HOST")
	if host == "" {
		host = "localhost"
	}

	port := os.Getenv("MYSQL_PORT")
	if port == "" {
		port = "3306"
	}

	user := os.Getenv("MYSQL_USER")
	if user == "" {
		user = "root"
	}

	password := os.Getenv("MYSQL_PASSWORD")
	if password == "" {
		password = "Bjdx@123"
	}

	database := os.Getenv("MYSQL_DATABASE")
	if database == "" {
		database = "logs"
	}

	// 构建DSN
	dsn := fmt.Sprintf("%s:%s@tcp(%s:%s)/%s?charset=utf8mb4&parseTime=True&loc=Local",
		user, password, host, port, database)

	// 创建数据库连接
	conn := sqlx.NewMysql(dsn)

	return conn, nil
}

// 集成测试 - 系统日志读写
func TestIntegrationSysLogWriteAndQuery(t *testing.T) {
	// 如果不是运行集成测试，则跳过
	if os.Getenv("RUN_INTEGRATION_TESTS") != "true" {
		t.Skip("跳过集成测试，设置RUN_INTEGRATION_TESTS=true以运行")
	}

	// 设置测试数据库
	conn, err := setupTestDB()
	if err != nil {
		t.Fatalf("设置测试数据库失败: %v", err)
	}

	// 创建模型和服务
	logModel := model.NewLogModel(conn)
	logService := service.NewLogService(logModel, 10)

	// 测试唯一标识
	testId := fmt.Sprintf("integration-%d", time.Now().UnixNano())

	// 创建系统日志
	sysLog := &pb.SysLog{
		Thread:      "integration-test-thread",
		Level:       "INFO",
		Logger:      "integration-test-logger",
		Message:     fmt.Sprintf("集成测试系统日志-%s", testId),
		UserId:      "integration-test-user",
		EventType:   "INTEGRATION_TEST",
		ServiceName: "log-system-test",
		ClientIp:    "127.0.0.1",
		RequestPath: "/api/integration-test",
	}

	// 写入日志
	writeResp, err := logService.WriteSysLog(context.Background(), &pb.WriteSysLogRequest{
		Log: sysLog,
	})

	// 验证写入结果
	assert.NoError(t, err)
	assert.True(t, writeResp.Success)

	// 等待写入完成
	time.Sleep(1 * time.Second)

	// 创建查询请求
	queryReq := &pb.QuerySysLogsRequest{
		Message:   fmt.Sprintf("集成测试系统日志-%s", testId),
		EventType: "INTEGRATION_TEST",
		Page:      1,
		PageSize:  10,
	}

	// 查询日志
	queryResp, err := logService.QuerySysLogs(context.Background(), queryReq)

	// 验证查询结果
	assert.NoError(t, err)
	assert.NotNil(t, queryResp)
	assert.GreaterOrEqual(t, queryResp.Total, int64(1))
	assert.GreaterOrEqual(t, len(queryResp.Logs), 1)

	// 验证日志内容
	found := false
	for _, log := range queryResp.Logs {
		if log.Message == fmt.Sprintf("集成测试系统日志-%s", testId) {
			found = true
			assert.Equal(t, "integration-test-thread", log.Thread)
			assert.Equal(t, "INFO", log.Level)
			assert.Equal(t, "integration-test-logger", log.Logger)
			assert.Equal(t, "integration-test-user", log.UserId)
			assert.Equal(t, "INTEGRATION_TEST", log.EventType)
			break
		}
	}
	assert.True(t, found, "未找到写入的测试日志")
}

// 集成测试 - 管理日志读写
func TestIntegrationAdminLogWriteAndQuery(t *testing.T) {
	// 如果不是运行集成测试，则跳过
	if os.Getenv("RUN_INTEGRATION_TESTS") != "true" {
		t.Skip("跳过集成测试，设置RUN_INTEGRATION_TESTS=true以运行")
	}

	// 设置测试数据库
	conn, err := setupTestDB()
	if err != nil {
		t.Fatalf("设置测试数据库失败: %v", err)
	}

	// 创建模型和服务
	logModel := model.NewLogModel(conn)
	logService := service.NewLogService(logModel, 10)

	// 测试唯一标识
	testId := fmt.Sprintf("integration-%d", time.Now().UnixNano())

	// 创建管理日志
	adminLog := &pb.AdminLog{
		Thread:        "integration-test-thread",
		Level:         "INFO",
		Logger:        "integration-test-logger",
		Message:       fmt.Sprintf("集成测试管理日志-%s", testId),
		UserId:        "integration-test-user",
		OperationType: "CREATE",
		ResultStatus:  "SUCCESS",
		Module:        "INTEGRATION_TEST",
		ClientIp:      "127.0.0.1",
		RequestPath:   "/api/integration-test",
	}

	// 写入日志
	writeResp, err := logService.WriteAdminLog(context.Background(), &pb.WriteAdminLogRequest{
		Log: adminLog,
	})

	// 验证写入结果
	assert.NoError(t, err)
	assert.True(t, writeResp.Success)

	// 等待写入完成
	time.Sleep(1 * time.Second)

	// 创建查询请求
	queryReq := &pb.QueryAdminLogsRequest{
		Message:       fmt.Sprintf("集成测试管理日志-%s", testId),
		OperationType: "CREATE",
		Module:        "INTEGRATION_TEST",
		Page:          1,
		PageSize:      10,
	}

	// 查询日志
	queryResp, err := logService.QueryAdminLogs(context.Background(), queryReq)

	// 验证查询结果
	assert.NoError(t, err)
	assert.NotNil(t, queryResp)
	assert.GreaterOrEqual(t, queryResp.Total, int64(1))
	assert.GreaterOrEqual(t, len(queryResp.Logs), 1)

	// 验证日志内容
	found := false
	for _, log := range queryResp.Logs {
		if log.Message == fmt.Sprintf("集成测试管理日志-%s", testId) {
			found = true
			assert.Equal(t, "integration-test-thread", log.Thread)
			assert.Equal(t, "INFO", log.Level)
			assert.Equal(t, "integration-test-logger", log.Logger)
			assert.Equal(t, "integration-test-user", log.UserId)
			assert.Equal(t, "CREATE", log.OperationType)
			assert.Equal(t, "SUCCESS", log.ResultStatus)
			assert.Equal(t, "INTEGRATION_TEST", log.Module)
			break
		}
	}
	assert.True(t, found, "未找到写入的测试日志")
}

// 集成测试 - 跨分区查询
func TestIntegrationCrossPartitionQuery(t *testing.T) {
	// 如果不是运行集成测试，则跳过
	if os.Getenv("RUN_INTEGRATION_TESTS") != "true" {
		t.Skip("跳过集成测试，设置RUN_INTEGRATION_TESTS=true以运行")
	}

	// 设置测试数据库
	conn, err := setupTestDB()
	if err != nil {
		t.Fatalf("设置测试数据库失败: %v", err)
	}

	// 获取当前日期
	now := time.Now()
	currentMonth := now.Format("200601")

	// 查询上个月和当前月的日期范围
	prevMonth := now.AddDate(0, -1, 0)
	startDate := prevMonth.Format("2006-01-01")
	endDate := now.Format("2006-01-31")

	// 创建模型和服务
	logModel := model.NewLogModel(conn)
	logService := service.NewLogService(logModel, 10)

	// 创建跨分区查询请求
	queryReq := &pb.QuerySysLogsRequest{
		Level:     "INFO",
		DateRange: fmt.Sprintf("%s,%s", startDate, endDate), // 跨两个月的日期范围
		Page:      1,
		PageSize:  100,
	}

	// 查询日志
	queryResp, err := logService.QuerySysLogs(context.Background(), queryReq)

	// 验证查询结果 - 不关注具体内容，主要验证查询可以执行
	assert.NoError(t, err)
	assert.NotNil(t, queryResp)

	// 输出查询到的日志总数
	t.Logf("跨分区查询结果: 总数 %d, 返回 %d 条记录", queryResp.Total, len(queryResp.Logs))
}
