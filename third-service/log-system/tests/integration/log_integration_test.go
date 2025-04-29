package integration

import (
	"context"
	"fmt"
	"os"
	"testing"
	"time"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/service"

	_ "github.com/go-sql-driver/mysql"
	"github.com/stretchr/testify/assert"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

func setupTestDB() (sqlx.SqlConn, error) {
	// 检测环境
	host := os.Getenv("MYSQL_HOST")
	if host == "" {
		host = "localhost" // 本地开发环境
	}

	dsn := fmt.Sprintf("root:Bjdx@123@tcp(%s:3306)/logs?charset=utf8mb4&parseTime=True&loc=Local", host)
	conn := sqlx.NewMysql(dsn)

	// 清理测试表 - 修改为实际存在的表
	_, err := conn.Exec("TRUNCATE TABLE syslog")
	if err != nil {
		return conn, err
	}
	_, err = conn.Exec("TRUNCATE TABLE adminlog")
	return conn, err
}

func TestLogServiceIntegration(t *testing.T) {
	// 跳过测试如果环境变量不存在
	if testing.Short() {
		t.Skip("跳过集成测试")
	}

	// 设置测试数据库
	conn, err := setupTestDB()
	if err != nil {
		t.Fatalf("设置测试数据库失败: %v", err)
	}

	// 创建日志存储和服务
	logStore := model.NewSysLogModel(conn)
	logService := service.NewLogService(logStore)

	// 测试写入日志
	writeReq := &pb.WriteLogRequest{
		LogEntries: []*pb.LogEntry{
			{
				Timestamp: time.Now().Format(time.RFC3339),
				Thread:    "test-thread-integration",
				Level:     "INFO",
				Logger:    "test-logger-integration",
				Message:   "集成测试消息",
				TableId:   1,
				UserId:    "test-user-integration",
			},
		},
	}

	writeResp, err := logService.WriteLog(context.Background(), writeReq)
	assert.NoError(t, err)
	assert.True(t, writeResp.Status == "success")

	// 测试查询日志
	queryReq := &pb.QueryLogsRequest{
		Level:    "INFO",
		Thread:   "test-thread-integration",
		Logger:   "test-logger-integration",
		Message:  "集成测试消息",
		TableId:  1,
		PageSize: 10,
		Page:     1,
	}

	queryResp, err := logService.QueryLogs(context.Background(), queryReq)
	assert.NoError(t, err)
	assert.GreaterOrEqual(t, queryResp.TotalCount, int32(1))
	assert.NotEmpty(t, queryResp.Logs)
}
