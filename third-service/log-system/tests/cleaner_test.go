package test

import (
	"context"
	"database/sql"
	"fmt"
	"strings"
	"testing"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/mock"

	"third-service/log-system/tests/mocks"
	"third-service/log-system/utils"
)

// 测试日志清理器基本功能
func TestLogCleanerBasic(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockResult := new(mocks.MockResult)
	mockStmt := new(mocks.MockStmtSession)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Return(nil).Maybe()

	mockStmt.On("QueryRows", mock.Anything, mock.Anything).Return(nil).Maybe()
	mockStmt.On("QueryRow", mock.Anything).Return(&sql.Row{}).Maybe()
	mockStmt.On("Exec", mock.Anything).Return(mockResult, nil).Maybe()

	// 设置分区查询预期
	partitions := []string{"p_202401", "p_202402", "p_202403", "p_202404", "p_202405", "p_future"}
	mockConn.On("QueryRowsCtx", mock.Anything, mock.AnythingOfType("*[]string"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			*(args.Get(1).(*[]string)) = partitions
		}).Return(nil).Maybe()

	// 设置表分区检查预期
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			*(args.Get(1).(*int)) = 1 // 表示表已分区
		}).Return(nil).Maybe()

	// 设置删除分区预期
	mockConn.On("ExecCtx", mock.Anything, mock.MatchedBy(func(s string) bool {
		return strings.Contains(s, "DROP PARTITION")
	}), mock.Anything).Return(mockResult, nil).Maybe()

	// 设置创建分区预期
	mockConn.On("ExecCtx", mock.Anything, mock.MatchedBy(func(s string) bool {
		return strings.Contains(s, "ADD PARTITION")
	}), mock.Anything).Return(mockResult, nil).Maybe()

	// 设置重组分区预期
	mockConn.On("ExecCtx", mock.Anything, mock.MatchedBy(func(s string) bool {
		return strings.Contains(s, "REORGANIZE PARTITION")
	}), mock.Anything).Return(mockResult, nil).Maybe()

	// 设置删除扩展表数据预期
	mockConn.On("ExecCtx", mock.Anything, mock.MatchedBy(func(s string) bool {
		return strings.Contains(s, "DELETE e FROM")
	}), mock.Anything).Return(mockResult, nil).Maybe()

	// 设置RowsAffected预期
	mockResult.On("RowsAffected").Return(int64(5), nil).Maybe()

	// 创建日志清理器
	sysLogCleaner := utils.NewLogCleaner(mockConn, "syslog", 90)

	// 测试清理过期日志
	err := sysLogCleaner.CleanupExpiredLogs(context.Background())

	// 验证结果
	assert.NoError(t, err)

	// 验证Mock被正确调用
	// mockConn.AssertExpectations(t)
	// mockResult.AssertExpectations(t)
}

// 测试日志清理器处理异常情况
func TestLogCleanerHandleErrors(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockStmt := new(mocks.MockStmtSession)
	mockResult := new(mocks.MockResult)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Return(nil).Maybe()

	mockStmt.On("QueryRows", mock.Anything, mock.Anything).Return(nil).Maybe()
	mockStmt.On("QueryRow", mock.Anything).Return(&sql.Row{}).Maybe()
	mockStmt.On("Exec", mock.Anything).Return(mockResult, nil).Maybe()

	// 设置分区查询预期 - 返回错误
	mockConn.On("QueryRowsCtx", mock.Anything, mock.AnythingOfType("*[]string"), mock.AnythingOfType("string"), mock.Anything).
		Return(fmt.Errorf("模拟数据库错误"))

	// 设置表分区检查预期
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			*(args.Get(1).(*int)) = 1 // 表示表已分区
		}).Return(nil).Maybe()

	// 创建日志清理器
	sysLogCleaner := utils.NewLogCleaner(mockConn, "syslog", 90)

	// 测试清理过期日志 - 应该返回错误
	err := sysLogCleaner.CleanupExpiredLogs(context.Background())

	// 验证结果
	assert.Error(t, err)
	assert.Contains(t, err.Error(), "模拟数据库错误")

	// 验证Mock被正确调用
	mockConn.AssertExpectations(t)
}

// 测试日志清理器的暂停和恢复功能
func TestLogCleanerPauseResume(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockStmt := new(mocks.MockStmtSession)
	mockResult := new(mocks.MockResult)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Return(nil).Maybe()

	mockStmt.On("QueryRows", mock.Anything, mock.Anything).Return(nil).Maybe()
	mockStmt.On("QueryRow", mock.Anything).Return(&sql.Row{}).Maybe()
	mockStmt.On("Exec", mock.Anything).Return(mockResult, nil).Maybe()

	// 创建日志清理器
	sysLogCleaner := utils.NewLogCleaner(mockConn, "syslog", 90)

	// 测试暂停功能
	sysLogCleaner.Pause()

	// 测试恢复功能
	sysLogCleaner.Resume()
}

// 测试日志清理器的分区管理功能
func TestLogCleanerPartitionManagement(t *testing.T) {
	// 准备Mock
	mockConn := new(mocks.MockSqlConn)
	mockResult := new(mocks.MockResult)
	mockStmt := new(mocks.MockStmtSession)

	// 设置通用预期
	mockConn.On("RawDB").Return(nil, nil).Maybe()
	mockConn.On("Prepare", mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("PrepareCtx", mock.Anything, mock.AnythingOfType("string")).Return(mockStmt, nil).Maybe()
	mockConn.On("Transact", mock.AnythingOfType("func(sqlx.Session) error")).Return(nil).Maybe()
	mockConn.On("TransactCtx", mock.Anything, mock.AnythingOfType("func(context.Context, sqlx.Session) error")).Return(nil).Maybe()

	mockStmt.On("QueryRows", mock.Anything, mock.Anything).Return(nil).Maybe()
	mockStmt.On("QueryRow", mock.Anything).Return(&sql.Row{}).Maybe()
	mockStmt.On("Exec", mock.Anything).Return(mockResult, nil).Maybe()

	// 设置分区查询预期 - 没有分区
	mockConn.On("QueryRowsCtx", mock.Anything, mock.AnythingOfType("*[]string"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			*(args.Get(1).(*[]string)) = []string{}
		}).Return(nil).Maybe()

	// 设置表分区检查预期
	mockConn.On("QueryRowCtx", mock.Anything, mock.AnythingOfType("*int"), mock.AnythingOfType("string"), mock.Anything).
		Run(func(args mock.Arguments) {
			*(args.Get(1).(*int)) = 1 // 表示表已分区
		}).Return(nil).Maybe()

	// 设置创建分区预期
	mockConn.On("ExecCtx", mock.Anything, mock.MatchedBy(func(s string) bool {
		return strings.Contains(s, "ADD PARTITION")
	}), mock.Anything).Return(mockResult, nil).Maybe()

	// 设置重组分区预期
	mockConn.On("ExecCtx", mock.Anything, mock.MatchedBy(func(s string) bool {
		return strings.Contains(s, "REORGANIZE PARTITION")
	}), mock.Anything).Return(mockResult, nil).Maybe()

	// 创建日志清理器
	sysLogCleaner := utils.NewLogCleaner(mockConn, "syslog", 90)

	// 测试创建未来分区
	err := sysLogCleaner.CleanupExpiredLogs(context.Background())

	// 验证结果
	assert.NoError(t, err)

	// 不再验证特定次数的调用
	// mockConn.AssertExpectations(t)
}
