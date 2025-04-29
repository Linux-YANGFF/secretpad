package db

import (
	"fmt"
	"third-service/common/config"

	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

// NewMysqlConnFromConfig 使用配置建立 MySQL 连接
// func NewMysqlConnFromConfig(cfg *config.MySQLConfig) sqlx.SqlConn {
// 	dsn := fmt.Sprintf("%s:%s@tcp(%s:%s)/%s?charset=%s&parseTime=%t&loc=%s",
// 		cfg.User, cfg.Password, cfg.Host, cfg.Port, cfg.Database, cfg.Charset, cfg.ParseTime, cfg.Loc)

// 	return sqlx.NewMysql(dsn)
// }

func NewMysqlConnFromConfig(cfg *config.MySQLConfig) (sqlx.SqlConn, error) {
	// 校验配置字段是否为空
	if cfg.Host == "" || cfg.Port == "" {
		return nil, fmt.Errorf("mysql configuration error: host or port is missing")
	}

	// 增加更多配置验证
	if cfg.Database == "" {
		return nil, fmt.Errorf("mysql configuration error: database name is missing")
	}
	if cfg.User == "" {
		return nil, fmt.Errorf("mysql configuration error: user is missing")
	}

	dsn := fmt.Sprintf("%s:%s@tcp(%s:%s)/%s?charset=utf8mb4&parseTime=True&loc=Local",
		cfg.User,
		cfg.Password,
		cfg.Host,
		cfg.Port,
		cfg.Database,
	)

	conn := sqlx.NewMysql(dsn)
	// Get the underlying *sql.DB
	db, err := conn.RawDB()
	if err != nil {
		return nil, fmt.Errorf("failed to get raw DB connection: %v", err)
	}

	// Set connection pool configurations
	db.SetMaxOpenConns(cfg.MaxOpenConns)
	db.SetMaxIdleConns(cfg.MaxIdleConns)
	db.SetConnMaxLifetime(cfg.ConnMaxLifetime)

	return conn, nil
}
