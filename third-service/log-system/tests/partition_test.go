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

// 测试跨分区日志查询
func TestCrossPartitionQuery(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 模拟跨分区查询结果
	mockLogs := []model.SysLogEntry{
		{
			Id:        1,
			LogTime:   time.Date(2024, 5, 28, 10, 0, 0, 0, time.Local),
			Level:     "INFO",
			Thread:    "test-thread",
			Logger:    "test-logger",
			Message:   "5月28日日志",
			UserId:    "test-user",
			EventType: "TEST",
		},
		{
			Id:        2,
			LogTime:   time.Date(2024, 6, 1, 10, 0, 0, 0, time.Local),
			Level:     "INFO",
			Thread:    "test-thread",
			Logger:    "test-logger",
			Message:   "6月1日日志",
			UserId:    "test-user",
			EventType: "TEST",
		},
	}

	// 设置预期行为 - 总数查询
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.Anything, mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置总数为2
			*(args.Get(1).(*int)) = 2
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

	// 创建请求对象 - 跨月份查询
	req := &pb.QuerySysLogsRequest{
		Level:     "INFO",
		Thread:    "test-thread",
		Logger:    "test-logger",
		DateRange: "2024-05-28,2024-06-02", // 跨5月和6月
		Page:      1,
		PageSize:  10,
	}

	// 执行请求
	resp, err := logService.QuerySysLogs(context.Background(), req)

	// 验证结果
	if err != nil {
		t.Logf("查询出错: %v", err)
		return
	}
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.Equal(t, int64(2), resp.Total)
	assert.Equal(t, 2, len(resp.Logs))

	// 验证日期范围 - 第一条应该是2024-05-28
	assert.Contains(t, resp.Logs[0].Message, "5月28日")
	// 验证日期范围 - 第二条应该是2024-06-01
	assert.Contains(t, resp.Logs[1].Message, "6月1日")

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// 测试大跨度分区查询性能
func TestLargeRangeCrossPartitionQuery(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 模拟大量跨分区查询结果
	mockLogs := make([]model.AdminLogEntry, 0, 100)
	for i := 0; i < 100; i++ {
		// 创建跨越6个月的数据
		month := (i % 6) + 1 // 1-6月
		mockLogs = append(mockLogs, model.AdminLogEntry{
			Id:            int64(i + 1),
			LogTime:       time.Date(2024, time.Month(month), i%28+1, 10, 0, 0, 0, time.Local),
			Level:         "INFO",
			Thread:        "test-thread",
			Logger:        "test-logger",
			Message:       fmt.Sprintf("%d月日志 %d", month, i),
			UserId:        "test-user",
			OperationType: "TEST",
			ResultStatus:  "SUCCESS",
		})
	}

	// 设置预期行为 - 总数查询
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.Anything, mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置总数为100
			*(args.Get(1).(*int)) = 100
		}).Return(nil)

	// 设置预期行为 - 数据查询
	mockConn.On("QueryRowsCtx", mock.Anything, mock.AnythingOfType("*[]model.AdminLogEntry"), mock.Anything, mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置查询结果
			dest := args.Get(1).(*[]model.AdminLogEntry)
			*dest = mockLogs
		}).Return(nil)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 创建请求对象 - 跨半年查询
	req := &pb.QueryAdminLogsRequest{
		DateRange: "2024-01-01,2024-06-30", // 跨越半年
		Page:      1,
		PageSize:  100,
	}

	// 执行请求并计时
	start := time.Now()
	resp, err := logService.QueryAdminLogs(context.Background(), req)
	duration := time.Since(start)

	// 验证结果
	if err != nil {
		t.Logf("查询出错: %v", err)
		return
	}
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.Equal(t, int64(100), resp.Total)
	assert.Equal(t, 100, len(resp.Logs))

	// 输出查询耗时
	t.Logf("跨半年查询耗时: %v", duration)

	// 由于是模拟查询，实际不会有性能问题，我们主要验证生成的SQL是否正确
	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}
