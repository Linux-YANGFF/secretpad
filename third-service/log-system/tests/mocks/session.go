package mocks

import (
	"context"
	"database/sql"

	"github.com/stretchr/testify/mock"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

// MockSession 实现sqlx.Session接口的mock
type MockSession struct {
	mock.Mock
}

// ExecCtx 实现sqlx.Session接口的ExecCtx方法
func (m *MockSession) ExecCtx(ctx context.Context, query string, args ...interface{}) (sql.Result, error) {
	called := m.Called(ctx, query, args)
	return called.Get(0).(sql.Result), called.Error(1)
}

// Exec 实现sqlx.Session接口的Exec方法
func (m *MockSession) Exec(query string, args ...interface{}) (sql.Result, error) {
	called := m.Called(query, args)
	return called.Get(0).(sql.Result), called.Error(1)
}

// QueryRowCtx 实现sqlx.Session接口的QueryRowCtx方法
func (m *MockSession) QueryRowCtx(ctx context.Context, v interface{}, query string, args ...interface{}) error {
	called := m.Called(ctx, v, query, args)
	return called.Error(0)
}

// QueryRowPartialCtx 实现sqlx.Session接口的QueryRowPartialCtx方法
func (m *MockSession) QueryRowPartialCtx(ctx context.Context, v interface{}, query string, args ...interface{}) error {
	called := m.Called(ctx, v, query, args)
	return called.Error(0)
}

// QueryRowsCtx 实现sqlx.Session接口的QueryRowsCtx方法
func (m *MockSession) QueryRowsCtx(ctx context.Context, v interface{}, query string, args ...interface{}) error {
	called := m.Called(ctx, v, query, args)
	return called.Error(0)
}

// QueryRowsPartialCtx 实现sqlx.Session接口的QueryRowsPartialCtx方法
func (m *MockSession) QueryRowsPartialCtx(ctx context.Context, v interface{}, query string, args ...interface{}) error {
	called := m.Called(ctx, v, query, args)
	return called.Error(0)
}

// QueryRow 实现sqlx.Session接口的QueryRow方法
func (m *MockSession) QueryRow(v interface{}, query string, args ...interface{}) error {
	called := m.Called(v, query, args)
	return called.Error(0)
}

// QueryRowPartial 实现sqlx.Session接口的QueryRowPartial方法
func (m *MockSession) QueryRowPartial(v interface{}, query string, args ...interface{}) error {
	called := m.Called(v, query, args)
	return called.Error(0)
}

// QueryRows 实现sqlx.Session接口的QueryRows方法
func (m *MockSession) QueryRows(v interface{}, query string, args ...interface{}) error {
	called := m.Called(v, query, args)
	return called.Error(0)
}

// QueryRowsPartial 实现sqlx.Session接口的QueryRowsPartial方法
func (m *MockSession) QueryRowsPartial(v interface{}, query string, args ...interface{}) error {
	called := m.Called(v, query, args)
	return called.Error(0)
}

// Prepare 实现sqlx.Session接口的Prepare方法
func (m *MockSession) Prepare(query string) (sqlx.StmtSession, error) {
	args := m.Called(query)
	if args.Get(0) == nil {
		return nil, args.Error(1)
	}
	return args.Get(0).(sqlx.StmtSession), args.Error(1)
}

// PrepareCtx 实现sqlx.Session接口的PrepareCtx方法
func (m *MockSession) PrepareCtx(ctx context.Context, query string) (sqlx.StmtSession, error) {
	args := m.Called(ctx, query)
	if args.Get(0) == nil {
		return nil, args.Error(1)
	}
	return args.Get(0).(sqlx.StmtSession), args.Error(1)
}
