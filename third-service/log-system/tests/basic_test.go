package test

import (
	"context"
	"database/sql"
	"testing"
	"time"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/mock"
	"github.com/zeromicro/go-zero/core/stores/sqlx"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/service"
	"third-service/log-system/tests/mocks"
)

// SysLog写入测试 - 直接测试同步方法
func TestWriteSysLog(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockResult := new(mocks.MockResult)
	mockStmt := new(mocks.MockStmtSession)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Run(func(args mock.Arguments) {
		fn := args.Get(1).(func(context.Context, sqlx.Session) error)
		// 模拟执行事务处理函数
		mockSession := new(mocks.MockSession)
		mockSession.On("ExecCtx", mock.Anything, mock.AnythingOfType("string"), mock.Anything).Return(mockResult, nil)
		fn(context.Background(), mockSession)
	}).Return(nil)

	mockStmt.On("QueryRows", mock.Anything, mock.Anything).Return(nil).Maybe()
	mockStmt.On("QueryRow", mock.Anything).Return(&sql.Row{}).Maybe()
	mockStmt.On("Exec", mock.Anything).Return(mockResult, nil).Maybe()

	mockResult.On("LastInsertId").Return(int64(1), nil)
	mockResult.On("RowsAffected").Return(int64(1), nil)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 0)

	// 创建测试日志对象
	testLog := &pb.SysLog{
		Level:       "INFO",
		Thread:      "test-thread",
		Logger:      "test-logger",
		Message:     "测试系统日志消息",
		UserId:      "test-user",
		EventType:   "TEST",
		ServiceName: "log-system-test",
	}

	// 直接调用写入同步方法 - 通过反射访问非导出方法
	// 由于我们无法通过反射调用私有方法，所以先停止服务后调用正常方法
	logService.GracefulStop()

	// 现在服务处于停止状态，所有写入都将同步处理
	resp, err := logService.WriteSysLog(context.Background(), &pb.WriteSysLogRequest{Log: testLog})

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.True(t, resp.Success)

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// AdminLog写入测试 - 直接测试同步方法
func TestWriteAdminLog(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockResult := new(mocks.MockResult)
	mockStmt := new(mocks.MockStmtSession)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Run(func(args mock.Arguments) {
		fn := args.Get(1).(func(context.Context, sqlx.Session) error)
		// 模拟执行事务处理函数
		mockSession := new(mocks.MockSession)
		mockSession.On("ExecCtx", mock.Anything, mock.AnythingOfType("string"), mock.Anything).Return(mockResult, nil)
		fn(context.Background(), mockSession)
	}).Return(nil)

	mockStmt.On("QueryRows", mock.Anything, mock.Anything).Return(nil).Maybe()
	mockStmt.On("QueryRow", mock.Anything).Return(&sql.Row{}).Maybe()
	mockStmt.On("Exec", mock.Anything).Return(mockResult, nil).Maybe()

	mockResult.On("LastInsertId").Return(int64(1), nil)
	mockResult.On("RowsAffected").Return(int64(1), nil)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 0)

	// 创建测试日志对象
	testLog := &pb.AdminLog{
		Level:         "INFO",
		Thread:        "test-thread",
		Logger:        "test-logger",
		Message:       "测试管理日志消息",
		UserId:        "test-user",
		OperationType: "CREATE",
		ResultStatus:  "SUCCESS",
		Module:        "USER_MANAGEMENT",
		ClientIp:      "127.0.0.1",
		RequestPath:   "/api/test",
	}

	// 停止服务，使其使用同步处理模式
	logService.GracefulStop()

	// 现在服务处于停止状态，所有写入都将同步处理
	resp, err := logService.WriteAdminLog(context.Background(), &pb.WriteAdminLogRequest{Log: testLog})

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.True(t, resp.Success)

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// SysLog查询测试
func TestQuerySysLogs(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockStmt := new(mocks.MockStmtSession)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Return(nil).Maybe()

	// 模拟查询结果
	mockLogs := []model.SysLogEntry{
		{
			Id:        1,
			LogTime:   time.Now(),
			Level:     "INFO",
			Thread:    "test-thread",
			Logger:    "test-logger",
			Message:   "测试消息1",
			UserId:    "test-user",
			EventType: "TEST",
		},
		{
			Id:        2,
			LogTime:   time.Now(),
			Level:     "INFO",
			Thread:    "test-thread",
			Logger:    "test-logger",
			Message:   "测试消息2",
			UserId:    "test-user",
			EventType: "TEST",
		},
	}

	// 设置预期行为 - 总数查询
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置总数为2
			*(args.Get(1).(*int)) = 2
		}).Return(nil)

	// 设置预期行为 - 数据查询
	mockConn.On("QueryRowsCtx", mock.Anything, mock.AnythingOfType("*[]model.SysLogEntry"), mock.AnythingOfType("string"), mock.Anything).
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
		Thread:    "test-thread",
		Logger:    "test-logger",
		Message:   "测试消息",
		UserId:    "test-user",
		EventType: "TEST",
		Page:      1,
		PageSize:  10,
	}

	// 执行请求
	resp, err := logService.QuerySysLogs(context.Background(), req)

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.Equal(t, int64(2), resp.Total)
	assert.Equal(t, 2, len(resp.Logs))

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// AdminLog查询测试
func TestQueryAdminLogs(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockStmt := new(mocks.MockStmtSession)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Return(nil).Maybe()

	// 模拟查询结果
	mockLogs := []model.AdminLogEntry{
		{
			Id:            1,
			LogTime:       time.Now(),
			Level:         "INFO",
			Thread:        "test-thread",
			Logger:        "test-logger",
			Message:       "测试消息1",
			UserId:        "test-user",
			OperationType: "CREATE",
			ResultStatus:  "SUCCESS",
		},
		{
			Id:            2,
			LogTime:       time.Now(),
			Level:         "INFO",
			Thread:        "test-thread",
			Logger:        "test-logger",
			Message:       "测试消息2",
			UserId:        "test-user",
			OperationType: "UPDATE",
			ResultStatus:  "SUCCESS",
		},
	}

	// 设置预期行为 - 总数查询
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置总数为2
			*(args.Get(1).(*int)) = 2
		}).Return(nil)

	// 设置预期行为 - 数据查询
	mockConn.On("QueryRowsCtx", mock.Anything, mock.AnythingOfType("*[]model.AdminLogEntry"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置查询结果
			dest := args.Get(1).(*[]model.AdminLogEntry)
			*dest = mockLogs
		}).Return(nil)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 创建请求对象
	req := &pb.QueryAdminLogsRequest{
		Level:         "INFO",
		Thread:        "test-thread",
		Logger:        "test-logger",
		Message:       "测试消息",
		UserId:        "test-user",
		OperationType: "CREATE",
		Page:          1,
		PageSize:      10,
	}

	// 执行请求
	resp, err := logService.QueryAdminLogs(context.Background(), req)

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.Equal(t, int64(2), resp.Total)
	assert.Equal(t, 2, len(resp.Logs))

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}
