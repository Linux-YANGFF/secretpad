package model

import (
	"context"
	"database/sql"
	"fmt"
	"os"
	"sync"
	"time"

	"third-service/common/config"
	"third-service/common/db"

	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

// TenantInfo 租户信息
type TenantInfo struct {
	TenantID              string
	DatabaseName          string
	Status                string
	CreatedAt             time.Time
	UpdatedAt             time.Time
	SyslogRetentionDays   int
	AdminlogRetentionDays int
	MaxStorageGB          int
	CurrentStorageMB      int64
	Description           sql.NullString
}

// TenantDBConfig 租户数据库管理器配置
type TenantDBConfig struct {
	// 主控数据库配置
	ControlDBConfig config.MySQLConfig

	// 租户数据库配置模板
	TenantDBTemplate config.MySQLConfig
	DatabasePrefix   string // 租户数据库名前缀，默认 "logs_tenant_"

	// 自动创建配置
	AutoCreateDB             bool // 首次访问时自动创建租户数据库
	DefaultSyslogRetention   int  // 默认系统日志保留天数
	DefaultAdminlogRetention int  // 默认管理日志保留天数
}

// TenantDBManager 租户数据库管理器
type TenantDBManager struct {
	controlDB   sqlx.SqlConn            // 主控数据库连接
	tenantDBs   map[string]sqlx.SqlConn // 租户数据库连接池 (tenant_id -> connection)
	tenantInfos map[string]*TenantInfo  // 租户信息缓存
	config      *TenantDBConfig
	mu          sync.RWMutex

	// 初始化SQL模板路径
	initSQLPath string
}

// NewTenantDBManager 创建租户数据库管理器
func NewTenantDBManager(config *TenantDBConfig) (*TenantDBManager, error) {
	if config == nil {
		return nil, fmt.Errorf("tenant db config is nil")
	}

	// 设置默认值
	if config.DatabasePrefix == "" {
		config.DatabasePrefix = "logs_tenant_"
	}
	if config.DefaultSyslogRetention == 0 {
		config.DefaultSyslogRetention = 90
	}
	if config.DefaultAdminlogRetention == 0 {
		config.DefaultAdminlogRetention = 180
	}

	// 创建主控数据库连接
	controlDB, err := db.NewMysqlConnFromConfig(&config.ControlDBConfig)
	if err != nil {
		return nil, fmt.Errorf("failed to connect to control database: %w", err)
	}

	manager := &TenantDBManager{
		controlDB:   controlDB,
		tenantDBs:   make(map[string]sqlx.SqlConn),
		tenantInfos: make(map[string]*TenantInfo),
		config:      config,
		initSQLPath: "db/migration/V1__create_partition_log_tables.sql",
	}

	// 加载已注册的租户
	if err := manager.LoadTenants(context.Background()); err != nil {
		logx.Errorf("Failed to load tenants: %v", err)
		// 不返回错误，允许后续动态加载
	}

	logx.Infof("TenantDBManager initialized, loaded %d tenants", len(manager.tenantInfos))
	return manager, nil
}

// LoadTenants 从主控数据库加载所有活跃租户
func (m *TenantDBManager) LoadTenants(ctx context.Context) error {
	query := `SELECT tenant_id, database_name, status, created_at, updated_at, 
	          syslog_retention_days, adminlog_retention_days, max_storage_gb, 
	          current_storage_mb, description 
	          FROM tenant_registry WHERE status = 'active'`

	var tenants []TenantInfo
	err := m.controlDB.QueryRowsCtx(ctx, &tenants, query)
	if err != nil {
		return fmt.Errorf("failed to load tenants: %w", err)
	}

	m.mu.Lock()
	defer m.mu.Unlock()

	for i := range tenants {
		tenant := &tenants[i]
		m.tenantInfos[tenant.TenantID] = tenant
		logx.Infof("Loaded tenant: %s -> %s", tenant.TenantID, tenant.DatabaseName)
	}

	return nil
}

// GetTenantDB 获取租户数据库连接（核心方法）
func (m *TenantDBManager) GetTenantDB(tenantID string) (sqlx.SqlConn, error) {
	if tenantID == "" {
		tenantID = "default"
	}

	// 先尝试从缓存获取
	m.mu.RLock()
	conn, exists := m.tenantDBs[tenantID]
	m.mu.RUnlock()

	if exists {
		return conn, nil
	}

	// 未找到连接，尝试创建
	m.mu.Lock()
	defer m.mu.Unlock()

	// 双重检查
	if conn, exists := m.tenantDBs[tenantID]; exists {
		return conn, nil
	}

	// 获取租户信息
	tenantInfo, exists := m.tenantInfos[tenantID]
	if !exists {
		// 如果启用自动创建，尝试创建新租户
		if m.config.AutoCreateDB {
			logx.Infof("Auto-creating tenant database for: %s", tenantID)
			if err := m.createTenantUnlocked(context.Background(), tenantID); err != nil {
				return nil, fmt.Errorf("failed to auto-create tenant %s: %w", tenantID, err)
			}
			tenantInfo = m.tenantInfos[tenantID]
		} else {
			return nil, fmt.Errorf("tenant %s not found", tenantID)
		}
	}

	// 检查租户状态
	if tenantInfo.Status != "active" {
		return nil, fmt.Errorf("tenant %s is not active (status: %s)", tenantID, tenantInfo.Status)
	}

	// 创建租户数据库连接
	tenantDBConfig := m.config.TenantDBTemplate
	tenantDBConfig.Database = tenantInfo.DatabaseName

	conn, err := db.NewMysqlConnFromConfig(&tenantDBConfig)
	if err != nil {
		return nil, fmt.Errorf("failed to connect to tenant database %s: %w", tenantInfo.DatabaseName, err)
	}

	m.tenantDBs[tenantID] = conn
	logx.Infof("Created database connection for tenant: %s", tenantID)

	return conn, nil
}

// CreateTenant 创建新租户（公开方法，加锁）
func (m *TenantDBManager) CreateTenant(ctx context.Context, tenantID string) error {
	m.mu.Lock()
	defer m.mu.Unlock()

	return m.createTenantUnlocked(ctx, tenantID)
}

// createTenantUnlocked 创建新租户（内部方法，不加锁）
func (m *TenantDBManager) createTenantUnlocked(ctx context.Context, tenantID string) error {
	// 检查租户是否已存在
	if _, exists := m.tenantInfos[tenantID]; exists {
		return fmt.Errorf("tenant %s already exists", tenantID)
	}

	databaseName := m.config.DatabasePrefix + tenantID

	// 1. 在主控数据库注册租户
	insertQuery := `INSERT INTO tenant_registry 
	                (tenant_id, database_name, syslog_retention_days, adminlog_retention_days) 
	                VALUES (?, ?, ?, ?)`

	_, err := m.controlDB.ExecCtx(ctx, insertQuery,
		tenantID, databaseName,
		m.config.DefaultSyslogRetention,
		m.config.DefaultAdminlogRetention)
	if err != nil {
		return fmt.Errorf("failed to register tenant in control DB: %w", err)
	}

	// 2. 创建租户专属数据库
	createDBQuery := fmt.Sprintf("CREATE DATABASE IF NOT EXISTS `%s` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci", databaseName)

	// 需要使用临时连接（连接到MySQL服务器而不是特定数据库）
	tempConfig := m.config.TenantDBTemplate
	tempConfig.Database = "" // 不指定数据库
	tempConn, err := db.NewMysqlConnFromConfig(&tempConfig)
	if err != nil {
		return fmt.Errorf("failed to create temp connection: %w", err)
	}

	_, err = tempConn.ExecCtx(ctx, createDBQuery)
	if err != nil {
		return fmt.Errorf("failed to create database %s: %w", databaseName, err)
	}

	// 3. 在租户数据库中创建表结构
	if err := m.initTenantDatabase(ctx, databaseName); err != nil {
		return fmt.Errorf("failed to initialize tenant database: %w", err)
	}

	// 4. 更新缓存
	tenantInfo := &TenantInfo{
		TenantID:              tenantID,
		DatabaseName:          databaseName,
		Status:                "active",
		CreatedAt:             time.Now(),
		UpdatedAt:             time.Now(),
		SyslogRetentionDays:   m.config.DefaultSyslogRetention,
		AdminlogRetentionDays: m.config.DefaultAdminlogRetention,
		MaxStorageGB:          100,
	}
	m.tenantInfos[tenantID] = tenantInfo

	// 5. 记录操作日志
	m.logTenantOperation(ctx, tenantID, "create", "system", fmt.Sprintf("Created database: %s", databaseName))

	logx.Infof("Successfully created tenant: %s with database: %s", tenantID, databaseName)
	return nil
}

// initTenantDatabase 初始化租户数据库表结构
func (m *TenantDBManager) initTenantDatabase(ctx context.Context, databaseName string) error {
	// 读取初始化SQL文件
	sqlContent, err := os.ReadFile(m.initSQLPath)
	if err != nil {
		return fmt.Errorf("failed to read init SQL file: %w", err)
	}

	// 创建连接到租户数据库
	tenantDBConfig := m.config.TenantDBTemplate
	tenantDBConfig.Database = databaseName
	tenantConn, err := db.NewMysqlConnFromConfig(&tenantDBConfig)
	if err != nil {
		return fmt.Errorf("failed to connect to tenant database: %w", err)
	}

	// 执行初始化SQL
	_, err = tenantConn.ExecCtx(ctx, string(sqlContent))
	if err != nil {
		return fmt.Errorf("failed to execute init SQL: %w", err)
	}

	logx.Infof("Initialized database structure for: %s", databaseName)
	return nil
}

// DeleteTenant 删除租户（标记为deleted，不实际删除数据库）
func (m *TenantDBManager) DeleteTenant(ctx context.Context, tenantID string) error {
	m.mu.Lock()
	defer m.mu.Unlock()

	tenantInfo, exists := m.tenantInfos[tenantID]
	if !exists {
		return fmt.Errorf("tenant %s not found", tenantID)
	}

	// 更新状态为deleted
	updateQuery := `UPDATE tenant_registry SET status = 'deleted', updated_at = CURRENT_TIMESTAMP WHERE tenant_id = ?`
	_, err := m.controlDB.ExecCtx(ctx, updateQuery, tenantID)
	if err != nil {
		return fmt.Errorf("failed to mark tenant as deleted: %w", err)
	}

	// 关闭连接
	if conn, exists := m.tenantDBs[tenantID]; exists {
		if closer, ok := conn.(interface{ Close() error }); ok {
			closer.Close()
		}
		delete(m.tenantDBs, tenantID)
	}

	// 从缓存移除
	delete(m.tenantInfos, tenantID)

	// 记录操作日志
	m.logTenantOperation(ctx, tenantID, "delete", "system",
		fmt.Sprintf("Marked tenant as deleted, database: %s", tenantInfo.DatabaseName))

	logx.Infof("Deleted tenant: %s", tenantID)
	return nil
}

// SuspendTenant 暂停租户
func (m *TenantDBManager) SuspendTenant(ctx context.Context, tenantID string) error {
	m.mu.Lock()
	defer m.mu.Unlock()

	if _, exists := m.tenantInfos[tenantID]; !exists {
		return fmt.Errorf("tenant %s not found", tenantID)
	}

	updateQuery := `UPDATE tenant_registry SET status = 'suspended', updated_at = CURRENT_TIMESTAMP WHERE tenant_id = ?`
	_, err := m.controlDB.ExecCtx(ctx, updateQuery, tenantID)
	if err != nil {
		return fmt.Errorf("failed to suspend tenant: %w", err)
	}

	// 更新缓存
	m.tenantInfos[tenantID].Status = "suspended"

	// 记录操作日志
	m.logTenantOperation(ctx, tenantID, "suspend", "system", "Suspended tenant")

	logx.Infof("Suspended tenant: %s", tenantID)
	return nil
}

// ResumeTenant 恢复租户
func (m *TenantDBManager) ResumeTenant(ctx context.Context, tenantID string) error {
	m.mu.Lock()
	defer m.mu.Unlock()

	if _, exists := m.tenantInfos[tenantID]; !exists {
		return fmt.Errorf("tenant %s not found", tenantID)
	}

	updateQuery := `UPDATE tenant_registry SET status = 'active', updated_at = CURRENT_TIMESTAMP WHERE tenant_id = ?`
	_, err := m.controlDB.ExecCtx(ctx, updateQuery, tenantID)
	if err != nil {
		return fmt.Errorf("failed to resume tenant: %w", err)
	}

	// 更新缓存
	m.tenantInfos[tenantID].Status = "active"

	// 记录操作日志
	m.logTenantOperation(ctx, tenantID, "resume", "system", "Resumed tenant")

	logx.Infof("Resumed tenant: %s", tenantID)
	return nil
}

// GetTenantInfo 获取租户信息
func (m *TenantDBManager) GetTenantInfo(tenantID string) (*TenantInfo, error) {
	m.mu.RLock()
	defer m.mu.RUnlock()

	info, exists := m.tenantInfos[tenantID]
	if !exists {
		return nil, fmt.Errorf("tenant %s not found", tenantID)
	}

	return info, nil
}

// ListTenants 列出所有租户
func (m *TenantDBManager) ListTenants() []*TenantInfo {
	m.mu.RLock()
	defer m.mu.RUnlock()

	tenants := make([]*TenantInfo, 0, len(m.tenantInfos))
	for _, info := range m.tenantInfos {
		tenants = append(tenants, info)
	}

	return tenants
}

// RefreshConnections 刷新连接池（重新加载租户并关闭旧连接）
func (m *TenantDBManager) RefreshConnections(ctx context.Context) error {
	m.mu.Lock()
	defer m.mu.Unlock()

	// 关闭所有现有连接
	for tenantID, conn := range m.tenantDBs {
		if closer, ok := conn.(interface{ Close() error }); ok {
			closer.Close()
		}
		delete(m.tenantDBs, tenantID)
	}

	// 清空缓存
	m.tenantInfos = make(map[string]*TenantInfo)

	// 重新加载
	m.mu.Unlock() // 临时解锁，因为LoadTenants会获取锁
	err := m.LoadTenants(ctx)
	m.mu.Lock()

	if err != nil {
		return fmt.Errorf("failed to refresh connections: %w", err)
	}

	logx.Info("Refreshed all tenant connections")
	return nil
}

// logTenantOperation 记录租户操作到审计日志
func (m *TenantDBManager) logTenantOperation(ctx context.Context, tenantID, operation, operator, details string) {
	insertQuery := `INSERT INTO tenant_operation_log (tenant_id, operation, operator, details) VALUES (?, ?, ?, ?)`
	_, err := m.controlDB.ExecCtx(ctx, insertQuery, tenantID, operation, operator, details)
	if err != nil {
		logx.Errorf("Failed to log tenant operation: %v", err)
	}
}

// Close 关闭所有连接
func (m *TenantDBManager) Close() error {
	m.mu.Lock()
	defer m.mu.Unlock()

	// 关闭租户数据库连接
	for tenantID, conn := range m.tenantDBs {
		if closer, ok := conn.(interface{ Close() error }); ok {
			if err := closer.Close(); err != nil {
				logx.Errorf("Failed to close connection for tenant %s: %v", tenantID, err)
			}
		}
	}

	// 关闭主控数据库连接
	if closer, ok := m.controlDB.(interface{ Close() error }); ok {
		if err := closer.Close(); err != nil {
			logx.Errorf("Failed to close control DB connection: %v", err)
		}
	}

	logx.Info("TenantDBManager closed all connections")
	return nil
}
