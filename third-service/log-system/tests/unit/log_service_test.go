package unit

import (
	"context"
	"testing"
	"time"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/mock"
)

// 模拟日志存储
type MockLogStore struct {
	mock.Mock
}

// 更新接口方法匹配 SysLogModel 的实际接口
func (m *MockLogStore) WriteLog(ctx context.Context, log model.WriteLogParams) error {
	args := m.Called(ctx, log)
	return args.Error(0)
}

func (m *MockLogStore) BatchWriteLogs(ctx context.Context, logs []model.WriteLogParams) error {
	args := m.Called(ctx, logs)
	return args.Error(0)
}

func (m *MockLogStore) GetFilteredLogsWithCount(ctx context.Context, params model.LogQueryParams) ([]model.SysLog, int, error) {
	args := m.Called(ctx, params)
	return args.Get(0).([]model.SysLog), args.Get(1).(int), args.Error(2)
}

// 自定义测试服务实现
type TestLogService struct {
	store     *MockLogStore
	QueryLogs func(ctx context.Context, req *pb.QueryLogsRequest) (*pb.QueryLogsResponse, error)
}

func NewTestLogService(store *MockLogStore) *TestLogService {
	return &TestLogService{
		store: store,
	}
}

// 实现 WriteLog 方法
func (s *TestLogService) WriteLog(ctx context.Context, req *pb.WriteLogRequest) (*pb.WriteLogResponse, error) {
	// 将 pb 请求转换为模型请求
	var logs []model.WriteLogParams
	for _, entry := range req.LogEntries {
		logs = append(logs, model.WriteLogParams{
			Timestamp: entry.Timestamp,
			Thread:    entry.Thread,
			Level:     entry.Level,
			Logger:    entry.Logger,
			Message:   entry.Message,
			TableID:   int(entry.TableId),
			UserId:    entry.UserId,
		})
	}

	// 调用存储层的 BatchWriteLogs 方法
	err := s.store.BatchWriteLogs(ctx, logs)
	if err != nil {
		return &pb.WriteLogResponse{
			Status: "error",
		}, err
	}

	return &pb.WriteLogResponse{
		Status: "success",
	}, nil
}

func TestWriteLog(t *testing.T) {
	// 创建模拟存储
	mockStore := new(MockLogStore)

	// 设置期望 - 修改为匹配新接口
	mockStore.On("BatchWriteLogs", mock.Anything, mock.Anything).Return(nil)

	// 创建测试服务
	logService := NewTestLogService(mockStore)

	// 准备测试请求
	req := &pb.WriteLogRequest{
		LogEntries: []*pb.LogEntry{
			{
				Timestamp: time.Now().Format(time.RFC3339),
				Level:     "INFO",
				Thread:    "test-thread",
				Logger:    "test-logger",
				Message:   "测试消息",
				TableId:   1,
				UserId:    "test-user",
			},
		},
	}

	// 调用服务方法
	resp, err := logService.WriteLog(context.Background(), req)

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.Equal(t, "success", resp.Status)

	// 验证模拟是否按预期调用
	mockStore.AssertExpectations(t)
}

func TestQueryLogs(t *testing.T) {
	// 创建模拟存储
	mockStore := new(MockLogStore)

	// 设置期望
	mockLogs := []model.SysLog{
		{
			Id:        1,
			Timestamp: time.Now().Format(time.RFC3339),
			Thread:    "test-thread",
			Level:     "INFO",
			Logger:    "test-logger",
			Message:   "测试消息1",
			UserId:    "test-user-1",
		},
		{
			Id:        2,
			Timestamp: time.Now().Format(time.RFC3339),
			Thread:    "test-thread",
			Level:     "INFO",
			Logger:    "test-logger",
			Message:   "测试消息2",
			UserId:    "test-user-2",
		},
	}

	expectedCount := 2
	expectedError := error(nil)

	// 设置GetFilteredLogsWithCount的模拟行为
	mockStore.On("GetFilteredLogsWithCount", mock.Anything, mock.Anything).Return(mockLogs, expectedCount, expectedError)

	// 创建测试服务
	logService := NewTestLogService(mockStore)

	// 实现QueryLogs方法
	logService.QueryLogs = func(ctx context.Context, req *pb.QueryLogsRequest) (*pb.QueryLogsResponse, error) {
		// 转换参数
		params := model.LogQueryParams{
			TableID:   int(req.TableId),
			Level:     req.Level,
			Thread:    req.Thread,
			Logger:    req.Logger,
			Message:   req.Message,
			DateRange: req.DateRange,
			Page:      int(req.Page),
			PageSize:  int(req.PageSize),
			UserId:    req.UserId,
		}

		// 调用底层存储
		logs, totalCount, err := mockStore.GetFilteredLogsWithCount(ctx, params)
		if err != nil {
			return nil, err
		}

		// 构建响应
		var pbLogs []*pb.LogEntry
		for _, log := range logs {
			pbLogs = append(pbLogs, &pb.LogEntry{
				Timestamp: log.Timestamp,
				Thread:    log.Thread,
				Level:     log.Level,
				Logger:    log.Logger,
				Message:   log.Message,
				UserId:    log.UserId,
			})
		}

		return &pb.QueryLogsResponse{
			Logs:       pbLogs,
			TotalCount: int32(totalCount),
		}, nil
	}

	// 准备测试请求
	req := &pb.QueryLogsRequest{
		TableId:   1,
		Level:     "INFO",
		Thread:    "test-thread",
		Logger:    "test-logger",
		Message:   "测试消息",
		Page:      1,
		PageSize:  10,
		DateRange: "",
		UserId:    "test-user",
	}

	// 调用服务方法
	resp, err := logService.QueryLogs(context.Background(), req)

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.Equal(t, 2, len(resp.Logs))
	assert.Equal(t, int32(2), resp.TotalCount)

	// 验证模拟是否按预期调用
	mockStore.AssertExpectations(t)
}
