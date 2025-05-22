package test

import (
	"context"
	"database/sql"
	"testing"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/mock"
	"github.com/zeromicro/go-zero/core/stores/sqlx"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/service"
	"third-service/log-system/tests/mocks"
)

// TestSyncWriteSysLog 测试系统日志同步写入
func TestSyncWriteSysLog(t *testing.T) {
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

	// 关键修复：确保LastInsertId和RowsAffected返回正确的类型参数
	// LastInsertId返回(int64, error)
	mockResult.On("LastInsertId").Return(int64(1), nil)
	// RowsAffected返回(int64, error)
	mockResult.On("RowsAffected").Return(int64(1), nil)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	// 创建服务但不启动工作协程（通过设置isRunning为false）
	logService := &service.LogService{}
	// 用反射访问私有字段或使用更复杂的方法，为了简单起见，我们创建一个新的服务实例
	logService = service.NewLogService(logModel, 0)
	// 停止服务，使其使用同步处理模式
	logService.GracefulStop()

	// 创建请求对象
	req := &pb.WriteSysLogRequest{
		Log: &pb.SysLog{
			Level:       "INFO",
			Thread:      "test-thread",
			Logger:      "test-logger",
			Message:     "测试系统日志消息",
			UserId:      "test-user",
			EventType:   "TEST",
			ServiceName: "log-system-test",
		},
	}

	// 执行请求（现在一定会使用同步方式）
	resp, err := logService.WriteSysLog(context.Background(), req)

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.True(t, resp.Success)

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// TestSyncWriteAdminLog 测试管理日志同步写入
func TestSyncWriteAdminLog(t *testing.T) {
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

	// 关键修复：确保LastInsertId和RowsAffected返回正确的类型参数
	// LastInsertId返回(int64, error)
	mockResult.On("LastInsertId").Return(int64(1), nil)
	// RowsAffected返回(int64, error)
	mockResult.On("RowsAffected").Return(int64(1), nil)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	// 创建服务但不启动工作协程（通过设置isRunning为false）
	logService := service.NewLogService(logModel, 0)
	// 停止服务，使其使用同步处理模式
	logService.GracefulStop()

	// 创建请求对象
	req := &pb.WriteAdminLogRequest{
		Log: &pb.AdminLog{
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
		},
	}

	// 执行请求（现在一定会使用同步方式）
	resp, err := logService.WriteAdminLog(context.Background(), req)

	// 验证结果
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.True(t, resp.Success)

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}
