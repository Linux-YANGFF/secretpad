package test

import (
	"context"
	"fmt"
	"testing"
	"time"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/mock"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/service"
	"third-service/log-system/tests/mocks"
)

// 模拟数据库批量写入执行器
type MockBatchWriter struct {
	mockConn   *mocks.MockSqlConn
	mockResult *mocks.MockResult
	batchSize  int
}

func NewMockBatchWriter(batchSize int) *MockBatchWriter {
	mockConn := new(mocks.MockSqlConn)
	mockResult := new(mocks.MockResult)

	// 设置事务执行预期
	mockConn.On("TransactCtx", mock.Anything, mock.Anything).Return(nil)

	// 设置LastInsertId预期
	mockResult.On("LastInsertId").Return(1, nil)

	// 设置RowsAffected预期
	mockResult.On("RowsAffected").Return(batchSize, nil)

	return &MockBatchWriter{
		mockConn:   mockConn,
		mockResult: mockResult,
		batchSize:  batchSize,
	}
}

// 测试批量写入系统日志性能
func TestBatchWriteSysLogPerformance(t *testing.T) {
	// 批量大小和并发数
	batchSize := 10000

	// 创建模拟
	mockBW := NewMockBatchWriter(batchSize)

	// 创建模型和服务
	logModel := model.NewLogModel(mockBW.mockConn)
	logService := service.NewLogService(logModel, 32) // 使用32个工作协程

	// 创建大量日志请求
	logs := make([]*pb.SysLog, 0, batchSize)
	for i := 0; i < batchSize; i++ {
		logs = append(logs, &pb.SysLog{
			Thread:      fmt.Sprintf("thread-%d", i%100),
			Level:       "INFO",
			Logger:      "performance-test-logger",
			Message:     fmt.Sprintf("性能测试消息 %d", i),
			UserId:      fmt.Sprintf("user-%d", i%1000),
			EventType:   "PERF_TEST",
			ServiceName: "log-system-test",
		})
	}

	// 执行异步写入测试
	ctx := context.Background()

	// 收集性能指标
	start := time.Now()

	// 异步写入所有日志
	for _, log := range logs {
		_, err := logService.WriteSysLog(ctx, &pb.WriteSysLogRequest{Log: log})
		assert.NoError(t, err)
	}

	// 等待所有日志处理完成
	// 在实际测试中，这里可能需要等待一段时间或使用同步通知机制
	time.Sleep(1 * time.Second)

	// 开始优雅关闭
	logService.GracefulStop()

	// 计算性能指标
	duration := time.Since(start)
	logsPerSecond := float64(batchSize) / duration.Seconds()

	// 输出性能结果
	t.Logf("批量写入 %d 条系统日志耗时: %v", batchSize, duration)
	t.Logf("每秒处理日志数: %.2f logs/sec", logsPerSecond)

	// 验证Mock被正确调用
	mockBW.mockConn.AssertExpectations(t)
}

// 测试批量写入管理日志性能
func TestBatchWriteAdminLogPerformance(t *testing.T) {
	// 批量大小和并发数
	batchSize := 10000

	// 创建模拟
	mockBW := NewMockBatchWriter(batchSize)

	// 创建模型和服务
	logModel := model.NewLogModel(mockBW.mockConn)
	logService := service.NewLogService(logModel, 32) // 使用32个工作协程

	// 创建大量日志请求
	logs := make([]*pb.AdminLog, 0, batchSize)
	for i := 0; i < batchSize; i++ {
		logs = append(logs, &pb.AdminLog{
			Thread:        fmt.Sprintf("thread-%d", i%100),
			Level:         "INFO",
			Logger:        "performance-test-logger",
			Message:       fmt.Sprintf("性能测试消息 %d", i),
			UserId:        fmt.Sprintf("user-%d", i%1000),
			OperationType: "CREATE",
			ResultStatus:  "SUCCESS",
			Module:        "PERFORMANCE_TEST",
			ClientIp:      "127.0.0.1",
			RequestPath:   "/api/test",
		})
	}

	// 执行异步写入测试
	ctx := context.Background()

	// 收集性能指标
	start := time.Now()

	// 异步写入所有日志
	for _, log := range logs {
		_, err := logService.WriteAdminLog(ctx, &pb.WriteAdminLogRequest{Log: log})
		assert.NoError(t, err)
	}

	// 等待所有日志处理完成
	// 在实际测试中，这里可能需要等待一段时间或使用同步通知机制
	time.Sleep(1 * time.Second)

	// 开始优雅关闭
	logService.GracefulStop()

	// 计算性能指标
	duration := time.Since(start)
	logsPerSecond := float64(batchSize) / duration.Seconds()

	// 输出性能结果
	t.Logf("批量写入 %d 条管理日志耗时: %v", batchSize, duration)
	t.Logf("每秒处理日志数: %.2f logs/sec", logsPerSecond)

	// 验证Mock被正确调用
	mockBW.mockConn.AssertExpectations(t)
}

// 测试大批量查询性能
func TestLargeQueryPerformance(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// Precreate large result set
	resultSize := 10000
	mockLogs := make([]model.SysLogEntry, 0, resultSize)

	for i := 0; i < resultSize; i++ {
		mockLogs = append(mockLogs, model.SysLogEntry{
			Id:        int64(i + 1),
			LogTime:   time.Now().Add(-time.Duration(i) * time.Hour),
			Level:     "INFO",
			Thread:    fmt.Sprintf("thread-%d", i%100),
			Logger:    "performance-test-logger",
			Message:   fmt.Sprintf("性能测试消息 %d", i),
			UserId:    fmt.Sprintf("user-%d", i%1000),
			EventType: "PERF_TEST",
		})
	}

	// 设置预期行为 - 总数查询
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.Anything, mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置总数
			*(args.Get(1).(*int)) = resultSize
		}).Return(nil)

	// 设置预期行为 - 数据查询
	mockConn.On("QueryRowsCtx", mock.Anything, mock.AnythingOfType("*[]model.SysLogEntry"), mock.Anything, mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置查询结果
			dest := args.Get(1).(*[]model.SysLogEntry)
			*dest = mockLogs
		}).Return(nil)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 创建请求对象
	req := &pb.QuerySysLogsRequest{
		Level:     "INFO",
		EventType: "PERF_TEST",
		Page:      1,
		PageSize:  int32(resultSize), // 使用int32类型转换
	}

	// 执行查询并计时
	start := time.Now()
	resp, err := logService.QuerySysLogs(context.Background(), req)
	duration := time.Since(start)

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.Equal(t, int64(resultSize), resp.Total)
	assert.Equal(t, resultSize, len(resp.Logs))

	// 输出性能结果
	t.Logf("查询 %d 条系统日志耗时: %v", resultSize, duration)
	t.Logf("每秒处理日志数: %.2f logs/sec", float64(resultSize)/duration.Seconds())

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}
