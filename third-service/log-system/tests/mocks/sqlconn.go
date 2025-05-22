package mocks

import (
	"context"
	"database/sql"

	"github.com/stretchr/testify/mock"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

// MockSqlConn 模拟数据库连接
type MockSqlConn struct {
	mock.Mock
}

// ExecCtx 实现sqlx.SqlConn接口的ExecCtx方法
func (m *MockSqlConn) ExecCtx(ctx context.Context, query string, args ...interface{}) (sql.Result, error) {
	called := m.Called(ctx, query, args)
	if called.Get(0) == nil {
		return nil, called.Error(1)
	}
	return called.Get(0).(sql.Result), called.Error(1)
}

// Exec 实现sqlx.SqlConn接口的Exec方法
func (m *MockSqlConn) Exec(query string, args ...interface{}) (sql.Result, error) {
	called := m.Called(query, args)
	if called.Get(0) == nil {
		return nil, called.Error(1)
	}
	return called.Get(0).(sql.Result), called.Error(1)
}

// QueryRowCtx 实现sqlx.SqlConn接口的QueryRowCtx方法
func (m *MockSqlConn) QueryRowCtx(ctx context.Context, v interface{}, query string, args ...interface{}) error {
	called := m.Called(ctx, v, query, args)
	return called.Error(0)
}

// QueryRowsCtx 实现sqlx.SqlConn接口的QueryRowsCtx方法
func (m *MockSqlConn) QueryRowsCtx(ctx context.Context, v interface{}, query string, args ...interface{}) error {
	called := m.Called(ctx, v, query, args)
	return called.Error(0)
}

// TransactCtx 实现sqlx.SqlConn接口的TransactCtx方法
func (m *MockSqlConn) TransactCtx(ctx context.Context, fn func(context.Context, sqlx.Session) error) error {
	called := m.Called(ctx, fn)
	return called.Error(0)
}

// QueryRow 实现sqlx.SqlConn接口的QueryRow方法
func (m *MockSqlConn) QueryRow(v interface{}, query string, args ...interface{}) error {
	called := m.Called(v, query, args)
	return called.Error(0)
}

// QueryRows 实现sqlx.SqlConn接口的QueryRows方法
func (m *MockSqlConn) QueryRows(v interface{}, query string, args ...interface{}) error {
	called := m.Called(v, query, args)
	return called.Error(0)
}

// 修改Prepare方法返回类型为sqlx.StmtSession
func (m *MockSqlConn) Prepare(query string) (sqlx.StmtSession, error) {
	args := m.Called(query)
	if args.Get(0) == nil {
		return nil, args.Error(1)
	}
	return args.Get(0).(sqlx.StmtSession), args.Error(1)
}

// 添加PrepareCtx方法以实现完整的sqlx.SqlConn接口
func (m *MockSqlConn) PrepareCtx(ctx context.Context, query string) (sqlx.StmtSession, error) {
	args := m.Called(ctx, query)
	if args.Get(0) == nil {
		return nil, args.Error(1)
	}
	return args.Get(0).(sqlx.StmtSession), args.Error(1)
}

// QueryRowPartial 实现sqlx.SqlConn接口的QueryRowPartial方法
func (m *MockSqlConn) QueryRowPartial(v interface{}, query string, args ...interface{}) error {
	called := m.Called(v, query, args)
	return called.Error(0)
}

// QueryRowPartialCtx 实现sqlx.SqlConn接口的QueryRowPartialCtx方法
func (m *MockSqlConn) QueryRowPartialCtx(ctx context.Context, v interface{}, query string, args ...interface{}) error {
	called := m.Called(ctx, v, query, args)
	return called.Error(0)
}

// QueryRowsPartial 实现sqlx.SqlConn接口的QueryRowsPartial方法
func (m *MockSqlConn) QueryRowsPartial(v interface{}, query string, args ...interface{}) error {
	called := m.Called(v, query, args)
	return called.Error(0)
}

// QueryRowsPartialCtx 实现sqlx.SqlConn接口的QueryRowsPartialCtx方法
func (m *MockSqlConn) QueryRowsPartialCtx(ctx context.Context, v interface{}, query string, args ...interface{}) error {
	called := m.Called(ctx, v, query, args)
	return called.Error(0)
}

// RawDB 实现sqlx.SqlConn接口的RawDB方法
func (m *MockSqlConn) RawDB() (*sql.DB, error) {
	args := m.Called()
	if args.Get(0) == nil {
		return nil, args.Error(1)
	}
	return args.Get(0).(*sql.DB), args.Error(1)
}

// MockStmtSession 添加MockStmtSession实现sqlx.StmtSession接口
type MockStmtSession struct {
	mock.Mock
}

// Close 实现sqlx.StmtSession接口的Close方法
func (m *MockStmtSession) Close() error {
	args := m.Called()
	return args.Error(0)
}

// Exec 实现sqlx.StmtSession接口的Exec方法
func (m *MockStmtSession) Exec(args ...interface{}) (sql.Result, error) {
	called := m.Called(args)
	return called.Get(0).(sql.Result), called.Error(1)
}

// ExecCtx 实现sqlx.StmtSession接口的ExecCtx方法
func (m *MockStmtSession) ExecCtx(ctx context.Context, args ...interface{}) (sql.Result, error) {
	called := m.Called(ctx, args)
	return called.Get(0).(sql.Result), called.Error(1)
}

// QueryRow 实现sqlx.StmtSession接口的QueryRow方法
func (m *MockStmtSession) QueryRow(args ...interface{}) *sql.Row {
	called := m.Called(args)
	return called.Get(0).(*sql.Row)
}

// QueryRowCtx 实现sqlx.StmtSession接口的QueryRowCtx方法
func (m *MockStmtSession) QueryRowCtx(ctx context.Context, args ...interface{}) *sql.Row {
	called := m.Called(ctx, args)
	return called.Get(0).(*sql.Row)
}

// QueryRows 实现sqlx.StmtSession接口的QueryRows方法
func (m *MockStmtSession) QueryRows(v interface{}, args ...interface{}) error {
	called := m.Called(v, args)
	return called.Error(0)
}

// QueryRowsCtx 实现sqlx.StmtSession接口的QueryRowsCtx方法
func (m *MockStmtSession) QueryRowsCtx(ctx context.Context, v interface{}, args ...interface{}) error {
	called := m.Called(ctx, v, args)
	return called.Error(0)
}

// QueryRowPartial 实现sqlx.StmtSession接口的QueryRowPartial方法
func (m *MockStmtSession) QueryRowPartial(v interface{}, args ...interface{}) error {
	called := m.Called(v, args)
	return called.Error(0)
}

// QueryRowPartialCtx 实现sqlx.StmtSession接口的QueryRowPartialCtx方法
func (m *MockStmtSession) QueryRowPartialCtx(ctx context.Context, v interface{}, args ...interface{}) error {
	called := m.Called(ctx, v, args)
	return called.Error(0)
}

// QueryRowsPartial 实现sqlx.StmtSession接口的QueryRowsPartial方法
func (m *MockStmtSession) QueryRowsPartial(v interface{}, args ...interface{}) error {
	called := m.Called(v, args)
	return called.Error(0)
}

// QueryRowsPartialCtx 实现sqlx.StmtSession接口的QueryRowsPartialCtx方法
func (m *MockStmtSession) QueryRowsPartialCtx(ctx context.Context, v interface{}, args ...interface{}) error {
	called := m.Called(ctx, v, args)
	return called.Error(0)
}

// 模拟SQL结果
type MockResult struct {
	mock.Mock
}

func (m *MockResult) LastInsertId() (int64, error) {
	args := m.Called()
	return args.Get(0).(int64), args.Error(1)
}

func (m *MockResult) RowsAffected() (int64, error) {
	args := m.Called()
	return args.Get(0).(int64), args.Error(1)
}

// Transact 实现sqlx.SqlConn接口的Transact方法
func (m *MockSqlConn) Transact(fn func(session sqlx.Session) error) error {
	args := m.Called(fn)
	return args.Error(0)
}
