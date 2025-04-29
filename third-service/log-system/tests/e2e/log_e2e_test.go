package e2e

import (
	"context"
	"testing"
	"time"

	pb "third-service/log-system/proto/pb"

	"github.com/stretchr/testify/assert"
	"google.golang.org/grpc"
	"google.golang.org/grpc/credentials/insecure"
)

const (
	serviceAddress = "localhost:50052"
)

func TestLogServiceE2E(t *testing.T) {
	// 跳过测试如果环境变量不存在
	if testing.Short() {
		t.Skip("跳过端到端测试")
	}

	// 连接服务
	conn, err := grpc.Dial(serviceAddress, grpc.WithTransportCredentials(insecure.NewCredentials()))
	if err != nil {
		t.Fatalf("无法连接到服务: %v", err)
	}
	defer conn.Close()

	// 创建客户端
	client := pb.NewLogServiceClient(conn)

	// 测试写入日志
	writeReq := &pb.WriteLogRequest{
		LogEntries: []*pb.LogEntry{
			{
				Timestamp: time.Now().Format(time.RFC3339),
				Thread:    "test-thread-e2e",
				Level:     "INFO",
				Logger:    "test-logger-e2e",
				Message:   "端到端测试消息",
				TableId:   1,
				UserId:    "test-user-e2e",
			},
		},
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	writeResp, err := client.WriteLog(ctx, writeReq)
	assert.NoError(t, err)
	assert.True(t, writeResp.Status == "success")

	// 测试查询日志
	queryReq := &pb.QueryLogsRequest{
		Level:     "INFO",
		Thread:    "test-thread-e2e",
		Logger:    "test-logger-e2e",
		Message:   "端到端测试消息",
		UserId:    "test-user-e2e",
		TableId:   1,
		PageSize:  10,
		Page:      1,
		DateRange: "2025-03-27,2025-03-29",
	}

	queryResp, err := client.QueryLogs(ctx, queryReq)
	assert.NoError(t, err)
	assert.GreaterOrEqual(t, queryResp.TotalCount, int32(1))
	assert.NotEmpty(t, queryResp.Logs)
}

func TestLogServiceE2EWithDifferentLevels(t *testing.T) {
	// 跳过测试如果环境变量不存在
	if testing.Short() {
		t.Skip("跳过端到端测试")
	}

	// 连接服务
	conn, err := grpc.Dial(serviceAddress, grpc.WithTransportCredentials(insecure.NewCredentials()))
	if err != nil {
		t.Fatalf("无法连接到服务: %v", err)
	}
	defer conn.Close()

	// 创建客户端
	client := pb.NewLogServiceClient(conn)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	// 测试不同级别的日志写入
	logLevels := []string{"DEBUG", "INFO", "WARN", "ERROR"}

	for _, level := range logLevels {
		// 写入特定级别的日志
		writeReq := &pb.WriteLogRequest{
			LogEntries: []*pb.LogEntry{
				{
					Timestamp: time.Now().Format(time.RFC3339),
					Thread:    "test-thread-" + level,
					Level:     level,
					Logger:    "test-logger-e2e",
					Message:   "端到端测试消息 - " + level,
					TableId:   1,
					UserId:    "test-user",
				},
			},
		}

		writeResp, err := client.WriteLog(ctx, writeReq)
		assert.NoError(t, err)
		assert.True(t, writeResp.Status == "success")

		// 查询特定级别的日志
		queryReq := &pb.QueryLogsRequest{
			Level:     level,
			PageSize:  10,
			Page:      1,
			DateRange: "2025-03-27,2025-03-29",
			TableId:   1,
		}

		queryResp, err := client.QueryLogs(ctx, queryReq)
		assert.NoError(t, err)

		// 检查是否至少找到一条符合条件的日志
		found := false
		for _, log := range queryResp.Logs {
			if log.Level == level {
				found = true
				break
			}
		}
		assert.True(t, found, "未找到级别为 %s 的日志", level)
	}
}
