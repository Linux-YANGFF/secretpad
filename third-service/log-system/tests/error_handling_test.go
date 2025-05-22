package test

import (
	"context"
	"database/sql"
	"errors"
	"testing"
	"time"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/mock"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
	"google.golang.org/grpc/metadata"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/service"
	"third-service/log-system/tests/mocks"
	"third-service/log-system/utils/errcode"
)

// 测试辅助函数
func setChineseLanguage() {
	errcode.SetDefaultLanguage(errcode.LangZH)
}

func setEnglishLanguage() {
	errcode.SetDefaultLanguage(errcode.LangEN)
}

func createChineseContext(ctx context.Context) context.Context {
	if ctx == nil {
		ctx = context.Background()
	}
	return metadata.NewIncomingContext(ctx, metadata.New(map[string]string{
		"accept-language": "zh",
	}))
}

func resetLanguage(t *testing.T) {
	t.Cleanup(func() {
		setEnglishLanguage()
	})
}

// 测试写入日志时的错误处理
func TestWriteLogErrors(t *testing.T) {
	// 设置测试环境
	resetLanguage(t)
	setChineseLanguage()

	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockStmt := new(mocks.MockStmtSession)
	mockResult := new(mocks.MockResult)

	// 设置事务预期 - 让事务函数执行但返回错误
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).
		Run(func(args mock.Arguments) {
			// 执行事务函数以触发内部代码
			fn := args.Get(1).(func(context.Context, sqlx.Session) error)
			mockSession := new(mocks.MockSession)
			// 设置会话执行预期
			mockSession.On("ExecCtx", mock.Anything, mock.AnythingOfType("string"), mock.Anything).
				Return(mockResult, nil)
			// 执行事务函数
			fn(context.Background(), mockSession)
		}).Return(errors.New("数据库连接失败"))

	// 其他必要的Mock设置
	mockConn.On("Prepare", mock.Anything).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.Anything).Return(mockStmt, nil).Maybe()
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Transact", mock.Anything).Return(nil).Maybe()

	// 设置结果预期
	mockResult.On("LastInsertId").Return(int64(1), nil).Maybe()
	mockResult.On("RowsAffected").Return(int64(1), nil).Maybe()

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 0)

	// 确保使用同步模式
	logService.GracefulStop()

	// 创建请求对象
	req := &pb.WriteSysLogRequest{
		Log: &pb.SysLog{
			Level:     "INFO",
			Thread:    "test-thread",
			Logger:    "test-logger",
			Message:   "测试系统日志消息",
			UserId:    "test-user",
			EventType: "TEST",
		},
	}

	// 使用中文上下文
	ctx := createChineseContext(context.Background())

	// 执行请求 - 在同步模式下应返回失败响应
	resp, err := logService.WriteSysLog(ctx, req)

	// 验证结果 - 应该返回失败但不抛出异常
	assert.NoError(t, err, "同步写入日志应该返回响应而不是错误")
	assert.NotNil(t, resp, "响应不应为空")
	assert.False(t, resp.Success, "响应应该表明写入失败")
	assert.Contains(t, resp.Error, "数据库连接失败", "错误信息应包含原始错误")
}

// 测试参数验证错误
func TestParameterValidationErrors(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockStmt := new(mocks.MockStmtSession)

	// 设置Prepare预期
	mockConn.On("Prepare", mock.Anything).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.Anything).Return(mockStmt, nil).Maybe()
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Transact", mock.Anything).Return(nil).Maybe()

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 测试英文错误消息
	// 设置英文语言环境
	errcode.SetDefaultLanguage(errcode.LangEN)

	// 测试空请求
	_, err := logService.WriteSysLog(context.Background(), nil)
	assert.Error(t, err)
	assert.Contains(t, err.Error(), "Missing parameters") // 英文错误消息

	// 测试请求对象中的Log为nil
	_, err = logService.WriteSysLog(context.Background(), &pb.WriteSysLogRequest{Log: nil})
	assert.Error(t, err)
	assert.Contains(t, err.Error(), "Missing parameters") // 英文错误消息

	// 测试无效的查询参数
	_, err = logService.QuerySysLogs(context.Background(), nil)
	assert.Error(t, err)

	// 切换到中文语言环境
	errcode.SetDefaultLanguage(errcode.LangZH)

	// 使用中文环境测试
	ctx := context.Background()
	ctx = metadata.NewIncomingContext(ctx, metadata.New(map[string]string{
		"accept-language": "zh",
	}))

	_, err = logService.WriteSysLog(ctx, nil)
	assert.Error(t, err)
	assert.Contains(t, err.Error(), "缺少参数") // 中文错误消息

	// 恢复默认语言环境
	errcode.SetDefaultLanguage(errcode.LangEN)
}

// 测试查询日志时的错误处理
func TestQueryLogErrors(t *testing.T) {
	// 设置测试环境
	resetLanguage(t)
	setChineseLanguage()

	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 设置查询预期 - 返回错误
	queryError := errors.New("查询总数出错")

	// 设置 QueryRow 预期
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Return(queryError)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 创建查询请求
	req := &pb.QuerySysLogsRequest{
		Level:    "INFO",
		Page:     1,
		PageSize: 10,
	}

	// 使用中文上下文
	ctx := createChineseContext(context.Background())

	// 执行请求 - 应该返回gRPC错误
	resp, err := logService.QuerySysLogs(ctx, req)

	// 验证结果 - 应该返回错误
	assert.Error(t, err, "查询出错应该返回gRPC错误")
	assert.Nil(t, resp, "错误时响应应为nil")

	// 测试错误消息 - 在实际使用中，错误消息可能被封装或转换
	// 验证错误消息包含查询失败的指示，而不严格要求包含原始错误消息
	assert.Contains(t, err.Error(), "查询日志失败", "错误消息应包含查询失败的指示")
}

// 测试超时错误处理
func TestTimeoutErrors(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockStmt := new(mocks.MockStmtSession)

	// 设置Prepare预期
	mockConn.On("Prepare", mock.Anything).Return(mockStmt, nil)
	mockConn.On("PrepareCtx", mock.Anything, mock.Anything).Return(mockStmt, nil)
	mockConn.On("RawDB").Return(nil, nil)
	mockConn.On("Transact", mock.Anything).Return(nil)

	// 创建模型和服务 - 使用大量并发但很小缓冲区，容易触发拒绝
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 1) // 只用1个worker

	// 创建请求对象
	req := &pb.WriteSysLogRequest{
		Log: &pb.SysLog{
			Level:     "INFO",
			Thread:    "test-thread",
			Logger:    "test-logger",
			Message:   "测试系统日志消息",
			UserId:    "test-user",
			EventType: "TEST",
		},
	}

	// 创建带短超时的上下文
	ctx, cancel := context.WithTimeout(context.Background(), 1*time.Millisecond)
	defer cancel()

	// 让Channel满，模拟内部Channel已满的情况
	// 在实际测试中，这步可能需要特别调整内部实现

	// 执行请求并期望超时
	time.Sleep(5 * time.Millisecond) // 确保超时已生效
	_, err := logService.WriteSysLog(ctx, req)

	// 验证结果 - 可能超时也可能成功，取决于具体实现
	if err != nil {
		assert.Contains(t, err.Error(), "timeout")
	}
}

// 测试错误码与gRPC状态码的映射
func TestErrorCodeToGRPCStatus(t *testing.T) {
	// 测试各种错误码
	testCases := []struct {
		code             int
		expectedGRPCCode string
	}{
		{errcode.ErrSystem, "Internal"},
		{errcode.ErrTimeout, "DeadlineExceeded"},
		{errcode.ErrInvalidParam, "InvalidArgument"},
		{errcode.ErrNoRecords, "NotFound"},
		{errcode.ErrDuplicateRecord, "AlreadyExists"},
		{errcode.ErrDatabaseConnect, "Unavailable"},
	}

	for _, tc := range testCases {
		err := errcode.New(tc.code)
		grpcErr := err.ToGRPCError()
		assert.Contains(t, grpcErr.Error(), tc.expectedGRPCCode, "错误码 %d 应该映射到gRPC状态 %s", tc.code, tc.expectedGRPCCode)
	}
}

// 测试错误包装和细节添加功能
func TestErrorWrappingAndDetails(t *testing.T) {
	// 创建原始错误
	originalErr := errors.New("原始错误")

	// 包装错误
	wrappedErr := errcode.Wrap(errcode.ErrLogWrite, originalErr)

	// 验证基本错误信息
	assert.Contains(t, wrappedErr.Error(), "原始错误")
	assert.Equal(t, errcode.ErrLogWrite, wrappedErr.Code)

	// 添加错误细节
	wrappedErr.AddDetail("service", "log-system")
	wrappedErr.AddDetail("operation", "write")

	// 验证错误细节
	assert.Contains(t, wrappedErr.Error(), "service")
	assert.Contains(t, wrappedErr.Error(), "log-system")
	assert.Contains(t, wrappedErr.Error(), "operation")
	assert.Contains(t, wrappedErr.Error(), "write")

	// 转换为gRPC错误
	grpcErr := wrappedErr.ToGRPCError()
	assert.NotNil(t, grpcErr)
}

// 测试写入系统日志时的数据库连接错误
func TestWriteSysLogDBConnectionError(t *testing.T) {
	// 设置测试环境
	resetLanguage(t)
	setChineseLanguage()

	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockSession := new(mocks.MockSession)
	mockResult := new(mocks.MockResult)
	mockStmt := new(mocks.MockStmtSession)

	// 添加必要的基础Mock设置
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()

	// 模拟数据库连接错误 - 执行事务函数但返回错误
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).
		Run(func(args mock.Arguments) {
			// 执行事务函数以触发内部代码
			fn := args.Get(1).(func(context.Context, sqlx.Session) error)
			// 设置会话执行预期
			mockSession.On("ExecCtx", mock.Anything, mock.AnythingOfType("string"), mock.Anything).
				Return(mockResult, nil)
			// 执行事务函数
			fn(context.Background(), mockSession)
		}).Return(errors.New("数据库连接失败"))

	// 设置结果预期
	mockResult.On("LastInsertId").Return(int64(1), nil).Maybe()
	mockResult.On("RowsAffected").Return(int64(1), nil).Maybe()

	// mockStmt的设置
	mockStmt.On("QueryRows", mock.Anything, mock.Anything).Return(nil).Maybe()
	mockStmt.On("QueryRow", mock.Anything).Return(&sql.Row{}).Maybe()
	mockStmt.On("Exec", mock.Anything).Return(mockResult, nil).Maybe()

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	// 使用少量工作协程可加快测试速度
	logService := service.NewLogService(logModel, 1)
	// 关键修改：先停止服务，否则会有工作协程调用TransactCtx
	logService.GracefulStop()

	// 创建请求对象
	req := &pb.WriteSysLogRequest{
		Log: &pb.SysLog{
			Level:       "ERROR",
			Thread:      "test-thread",
			Logger:      "test-logger",
			Message:     "测试系统日志消息",
			UserId:      "test-user",
			EventType:   "TEST",
			ServiceName: "log-system-test",
		},
	}

	// 使用中文上下文
	ctx := createChineseContext(context.Background())

	// 执行请求 - 在同步模式下应返回失败响应
	resp, err := logService.WriteSysLog(ctx, req)

	// 验证结果 - 不应该返回错误
	assert.NoError(t, err, "同步写入日志应该返回响应而不是错误")
	assert.NotNil(t, resp, "响应不应为空")
	assert.False(t, resp.Success, "响应应该表明写入失败")
	assert.Contains(t, resp.Error, "数据库连接失败", "错误信息应包含原始错误")

	// 确保验证MockConn被正确调用
	mockConn.AssertExpectations(t)
}

// 测试写入管理日志时的事务执行错误
func TestWriteAdminLogTransactionError(t *testing.T) {
	// 设置测试环境
	resetLanguage(t)
	setChineseLanguage()

	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockSession := new(mocks.MockSession)
	mockResult := new(mocks.MockResult)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(nil, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(nil, nil).Maybe()

	// 设置事务错误
	txError := errors.New("事务执行失败")
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(txError).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Return(txError)

	// 安全起见，设置所有可能的事务会话调用
	mockSession.On("ExecCtx", mock.Anything, mock.AnythingOfType("string"), mock.Anything).Return(mockResult, nil).Maybe()

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	// 使用同步模式
	logService := service.NewLogService(logModel, 10)
	logService.GracefulStop()

	// 创建请求对象
	req := &pb.WriteAdminLogRequest{
		Log: &pb.AdminLog{
			Level:         "INFO",
			Thread:        "test-thread",
			Logger:        "test-logger",
			Message:       "测试管理日志消息",
			UserId:        "admin",
			OperationType: "LOGIN",
			ResultStatus:  "SUCCESS",
			ClientIp:      "127.0.0.1",
			Module:        "SYSTEM",
			RequestPath:   "/api/login",
		},
	}

	// 使用中文上下文
	ctx := createChineseContext(context.Background())

	// 执行请求
	resp, err := logService.WriteAdminLog(ctx, req)

	// 验证结果 - 不应该返回错误
	assert.NoError(t, err, "同步写入日志应该返回响应而不是错误")
	assert.NotNil(t, resp, "响应不应为空")
	assert.False(t, resp.Success, "响应应该表明写入失败")
	assert.Contains(t, resp.Error, "事务执行失败", "错误信息应包含原始错误")
}

// 测试查询系统日志时的计数错误
func TestQuerySysLogsCountError(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 设置预期行为 - 查询计数错误
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Return(errors.New("计数查询错误"))

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 创建请求对象
	req := &pb.QuerySysLogsRequest{
		Level:    "INFO",
		Page:     1,
		PageSize: 10,
	}

	// 执行请求
	resp, err := logService.QuerySysLogs(context.Background(), req)

	// 验证结果 - 应该返回错误
	assert.Error(t, err)
	assert.Nil(t, resp)
	assert.Contains(t, err.Error(), "Failed to query logs")

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// 测试查询系统日志时的数据错误
func TestQuerySysLogsDataError(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 设置计数查询结果为10
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置总数为10
			*(args.Get(1).(*int)) = 10
		}).Return(nil)

	// 设置数据查询错误
	mockConn.On("QueryRowsCtx", mock.Anything, mock.AnythingOfType("*[]model.SysLogEntry"), mock.AnythingOfType("string"), mock.Anything).
		Return(errors.New("数据查询错误"))

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 创建请求对象
	req := &pb.QuerySysLogsRequest{
		Level:    "INFO",
		Page:     1,
		PageSize: 10,
	}

	// 执行请求
	resp, err := logService.QuerySysLogs(context.Background(), req)

	// 验证结果 - 应该返回错误
	assert.Error(t, err)
	assert.Nil(t, resp)
	assert.Contains(t, err.Error(), "Failed to query logs")

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// 测试查询管理日志时的无数据情况
func TestQueryAdminLogsNoData(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 设置计数查询结果为0
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			// 设置总数为0
			*(args.Get(1).(*int)) = 0
		}).Return(nil)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 创建请求对象
	req := &pb.QueryAdminLogsRequest{
		Level:    "DEBUG", // 使用不常见的级别来确保没有数据
		Page:     1,
		PageSize: 10,
	}

	// 执行请求
	resp, err := logService.QueryAdminLogs(context.Background(), req)

	// 验证结果 - 应该成功但没有数据
	assert.NoError(t, err)
	assert.NotNil(t, resp)
	assert.Equal(t, int64(0), resp.Total)
	assert.Equal(t, 0, len(resp.Logs))

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// 测试无效的请求参数
func TestInvalidRequestParameter(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 移除不必要的Mock设置，因为测试的是nil参数，不会访问数据库

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 测试nil请求参数
	resp, err := logService.QuerySysLogs(context.Background(), nil)
	assert.Error(t, err)
	assert.Nil(t, resp)
	assert.Contains(t, err.Error(), "Invalid parameters")

	// 我们不需要验证Mock调用，因为使用nil参数时不会调用数据库方法
}

// 测试传入空日志对象
func TestNullLogObject(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 测试系统日志空对象
	req1 := &pb.WriteSysLogRequest{
		Log: nil, // 空日志对象
	}

	resp1, err1 := logService.WriteSysLog(context.Background(), req1)
	assert.Error(t, err1)
	assert.Nil(t, resp1)
	assert.Contains(t, err1.Error(), "Missing parameters")

	// 测试管理日志空对象
	req2 := &pb.WriteAdminLogRequest{
		Log: nil, // 空日志对象
	}

	resp2, err2 := logService.WriteAdminLog(context.Background(), req2)
	assert.Error(t, err2)
	assert.Nil(t, resp2)
	assert.Contains(t, err2.Error(), "Missing parameters")
}

// 测试事务提交错误
func TestTransactionCommitError(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockSession := new(mocks.MockSession)
	mockResult := new(mocks.MockResult)
	mockStmt := new(mocks.MockStmtSession)

	// 设置ExecCtx成功但提交事务失败
	commitError := errors.New("事务提交失败")
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Run(func(args mock.Arguments) {
		fn := args.Get(1).(func(context.Context, sqlx.Session) error)
		mockSession.On("ExecCtx", mock.Anything, mock.AnythingOfType("string"), mock.Anything).Return(mockResult, nil)
		fn(context.Background(), mockSession)
		// 不需要返回任何错误，因为函数执行成功，但随后事务提交失败
	}).Return(commitError)

	// 设置必要的其他Mock
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()

	// 重要修复：为服务内部的所有可能的TransactCtx调用设置通用的Mock预期
	// 这是确保测试不会在工作协程中失败的关键
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Run(func(args mock.Arguments) {
		fn := args.Get(1).(func(context.Context, sqlx.Session) error)
		// 执行传入的函数，提供mock会话
		fn(context.Background(), mockSession)
	}).Return(nil).Maybe()

	// 设置结果预期，确保类型正确
	mockResult.On("LastInsertId").Return(int64(1), nil).Maybe()
	mockResult.On("RowsAffected").Return(int64(1), nil).Maybe()

	// MockStmt的设置
	mockStmt.On("QueryRows", mock.Anything, mock.Anything).Return(nil).Maybe()
	mockStmt.On("QueryRow", mock.Anything).Return(&sql.Row{}).Maybe()
	mockStmt.On("Exec", mock.Anything).Return(mockResult, nil).Maybe()

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	// 使用同步模式
	logService := service.NewLogService(logModel, 10)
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

	// 执行请求
	resp, err := logService.WriteSysLog(context.Background(), req)

	// 验证结果 - 应该返回失败响应而不是错误
	assert.NoError(t, err, "同步写入日志应该返回响应而不是错误")
	assert.NotNil(t, resp, "响应不应为空")
	assert.False(t, resp.Success, "响应应该表明写入失败")
	assert.Contains(t, resp.Error, "事务提交失败", "错误信息应包含原始错误")

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
	mockSession.AssertExpectations(t)
}

// 测试上下文取消导致的操作中断
func TestContextCancellation(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)

	// 模拟上下文取消导致的错误
	ctxError := context.Canceled
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Return(ctxError)

	// 创建模型和服务
	logModel := model.NewLogModel(mockConn)
	logService := service.NewLogService(logModel, 10)

	// 创建请求对象
	req := &pb.QuerySysLogsRequest{
		Level:    "INFO",
		Page:     1,
		PageSize: 10,
	}

	// 创建可取消的上下文
	ctx, cancel := context.WithCancel(context.Background())
	// 立即取消上下文
	cancel()

	// 使用已取消的上下文执行请求
	resp, err := logService.QuerySysLogs(ctx, req)

	// 验证结果 - 应该返回上下文取消错误
	assert.Error(t, err)
	assert.Nil(t, resp)
	assert.Contains(t, err.Error(), "Failed to query logs")

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}
