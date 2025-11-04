package model

import (
	"context"
	"database/sql"
	"fmt"
	"log"
	"strconv"
	"strings"
	"time"

	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

// SQL常量定义
const (
	// 查询模板
	sqlCountTable  = "SELECT COUNT(id) FROM %s FORCE INDEX (PRIMARY) WHERE %s"
	sqlQuerySysLog = `
		SELECT 
			id, log_time, thread, level, logger, message, userId, 
			event_type, error_code, service_name, trace_id,
			client_ip, request_path, stack_trace, host_info, resource_usage, tenant_id
		FROM syslog %s
		WHERE %s
		ORDER BY log_time DESC
		LIMIT ?, ?`
	sqlQueryAdminLog = `
		SELECT 
			id, log_time, thread, level, logger, message, userId, 
			operation_type, result_status, client_ip, module, request_path,
			request_params, response_data, session_id, tenant_id
		FROM adminlog %s
		WHERE %s
		ORDER BY log_time DESC
		LIMIT ?, ?`

	// 日期格式
	dateRangeFormat = "YYYY-MM-DD,YYYY-MM-DD"
	dateTimeFormat  = "2006-01-02 15:04:05"

	// 参数默认值
	defaultPageSize = 20
	maxPageSize     = 1000
	partitionPrefix = "p"
	defaultTenantID = "default"
)

// LogModel 封装所有日志相关数据库操作
// 支持多租户数据库路由
type LogModel struct {
	// 使用租户数据库管理器进行动态路由
	dbManager *TenantDBManager
	// 保留单一连接用于向后兼容（deprecated）
	conn sqlx.SqlConn
}

// NewLogModel 创建日志模型实例
func NewLogModel(conn sqlx.SqlConn) *LogModel {
	return &LogModel{
		conn: conn,
	}
}

// NewLogModelWithTenantDB 创建支持多租户的日志模型实例
func NewLogModelWithTenantDB(dbManager *TenantDBManager) *LogModel {
	return &LogModel{
		dbManager: dbManager,
	}
}

// getTenantConn 获取租户数据库连接
func (m *LogModel) getTenantConn(tenantID string) (sqlx.SqlConn, error) {
	if m.dbManager != nil {
		return m.dbManager.GetTenantDB(tenantID)
	}
	// 向后兼容：如果没有dbManager，使用单一连接
	if m.conn != nil {
		return m.conn, nil
	}
	return nil, fmt.Errorf("no database connection available")
}

// --- 系统日志模型 ---

// SysLogEntry 完整系统日志记录（查询结果）
type SysLogEntry struct {
	Id            int64          `db:"id"`             // 唯一标识
	LogTime       time.Time      `db:"log_time"`       // 日志时间
	Thread        string         `db:"thread"`         // 线程名称
	Level         string         `db:"level"`          // 日志级别
	Logger        string         `db:"logger"`         // 日志记录器
	Message       string         `db:"message"`        // 日志消息
	UserId        string         `db:"userId"`         // 用户ID
	EventType     string         `db:"event_type"`     // 事件类型
	ErrorCode     sql.NullString `db:"error_code"`     // 错误代码
	ServiceName   sql.NullString `db:"service_name"`   // 服务名称
	TraceId       sql.NullString `db:"trace_id"`       // 链路追踪ID
	ClientIp      sql.NullString `db:"client_ip"`      // 客户端IP
	RequestPath   sql.NullString `db:"request_path"`   // 请求路径
	StackTrace    sql.NullString `db:"stack_trace"`    // 堆栈信息
	HostInfo      sql.NullString `db:"host_info"`      // 主机信息
	ResourceUsage sql.NullString `db:"resource_usage"` // 资源使用情况
	TenantId      string         `db:"tenant_id"`      // 租户标识
}

// WriteSysLogParams 系统日志写入参数
type WriteSysLogParams struct {
	Thread        string  // 线程名称
	Level         string  // 日志级别
	Logger        string  // 日志记录器
	Message       string  // 日志消息
	UserId        string  // 用户ID
	EventType     string  // 事件类型
	ErrorCode     string  // 错误代码
	ServiceName   string  // 服务名称
	TraceId       *string // 链路追踪ID，可选
	ClientIp      string  // 客户端IP
	RequestPath   string  // 请求路径
	StackTrace    *string // 堆栈信息，可选
	HostInfo      string  // 主机信息
	ResourceUsage *string // 资源使用情况，可选
	TenantID      string  // 租户标识
}

// QuerySysLogParams 系统日志查询参数
type QuerySysLogParams struct {
	Level       string // 日志级别过滤
	Thread      string // 线程名称过滤
	Logger      string // 日志记录器过滤
	Message     string // 消息内容过滤
	DateRange   string // 日期范围，格式: YYYY-MM-DD,YYYY-MM-DD
	Page        int    // 页码，从1开始
	PageSize    int    // 每页大小
	UserId      string // 用户ID过滤
	EventType   string // 事件类型过滤
	ErrorCode   string // 错误代码过滤
	ClientIp    string // 客户端IP过滤
	RequestPath string // 请求路径过滤
	ServiceName string // 服务名称过滤
	HostInfo    string // 主机信息过滤
	TraceId     string // 链路追踪ID过滤
	TenantID    string // 租户过滤
}

// BatchWriteSysLogs 批量写入系统日志（支持多租户）
func (m *LogModel) BatchWriteSysLogs(ctx context.Context, tenantID string, logs []WriteSysLogParams) error {
	if len(logs) == 0 {
		return nil
	}

	// 获取租户数据库连接
	tenantConn, err := m.getTenantConn(tenantID)
	if err != nil {
		return fmt.Errorf("failed to get tenant database connection: %w", err)
	}

	// 使用TransactCtx事务处理
	err = tenantConn.TransactCtx(ctx, func(ctx context.Context, session sqlx.Session) error {
		// 准备插入系统日志表的SQL
		var builder strings.Builder
		builder.WriteString("INSERT INTO syslog (log_time, thread, level, logger, message, userId, event_type, " +
			"error_code, service_name, trace_id, client_ip, request_path, stack_trace, host_info, resource_usage, tenant_id) VALUES ")

		// 准备数据
		vals := make([]interface{}, 0, len(logs)*16) // 16个字段
		currentTime := time.Now()

		// 构建插入语句
		for i, logEntry := range logs {
			if i > 0 {
				builder.WriteString(",")
			}
			builder.WriteString("(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")

			// 确保 userId 有默认值
			userId := logEntry.UserId
			if userId == "" {
				userId = "SYSTEM"
			}

			// 添加字段值
			tenantID := logEntry.TenantID
			if tenantID == "" {
				tenantID = defaultTenantID
			}
			vals = append(vals,
				currentTime,
				logEntry.Thread,
				logEntry.Level,
				logEntry.Logger,
				logEntry.Message,
				userId,
				logEntry.EventType,
				logEntry.ErrorCode,
				logEntry.ServiceName,
				nullableString(logEntry.TraceId),
				logEntry.ClientIp,
				logEntry.RequestPath,
				nullableString(logEntry.StackTrace),
				logEntry.HostInfo,
				nullableJSONString(logEntry.ResourceUsage),
				tenantID,
			)
		}

		// 执行插入
		query := builder.String()
		_, err := session.ExecCtx(ctx, query, vals...)
		if err != nil {
			log.Printf("Failed to execute batch insert: %v\nQuery: %s", err, query)
			return fmt.Errorf("failed to batch write logs: %w", err)
		}

		return nil
	})

	if err != nil {
		log.Printf("Failed to execute transaction: %v", err)
		return fmt.Errorf("failed to execute transaction: %w", err)
	}

	return nil
}

// GetFilteredSysLogsWithCount 查询系统日志（支持多租户）
func (m *LogModel) GetFilteredSysLogsWithCount(ctx context.Context, tenantID string, params QuerySysLogParams) ([]SysLogEntry, int, error) {
	var totalCount int
	var logs []SysLogEntry

	// 获取租户数据库连接
	tenantConn, err := m.getTenantConn(tenantID)
	if err != nil {
		return nil, 0, fmt.Errorf("failed to get tenant database connection: %w", err)
	}

	// 分页参数默认值
	if params.Page <= 0 {
		params.Page = 1
	}
	if params.PageSize <= 0 {
		params.PageSize = defaultPageSize
	} else if params.PageSize > maxPageSize {
		params.PageSize = maxPageSize
	}

	// 构建查询条件
	conditions, args := m.buildSysQueryConditions(params)

	// 获取分区提示
	partitionHint, isHistorical := m.getPartitionHint(params.DateRange)

	// 对于历史查询（查询时间范围很早，分区可能已删除），使用不同的查询策略
	if isHistorical {
		log.Printf("检测到历史查询请求，使用特殊处理: %s", params.DateRange)

		// 构建带警告的响应
		return []SysLogEntry{}, 0, fmt.Errorf("查询的时间范围可能已超出日志保留期，无法查询完整数据")
	}

	// 构建总数查询
	countQuery := fmt.Sprintf(sqlCountTable, "syslog", strings.Join(conditions, " AND "))
	if err := tenantConn.QueryRowCtx(ctx, &totalCount, countQuery, args...); err != nil {
		log.Printf("Error executing count query for syslog: %v\nQuery: %s\nArgs: %v", err, countQuery, args)
		return nil, 0, fmt.Errorf("failed to count sys logs: %w", err)
	}

	if totalCount == 0 {
		return []SysLogEntry{}, 0, nil
	}

	// 构建数据查询 - 使用单表查询
	// 添加PARTITION分区剪枝提示，优化跨分区查询性能
	var dataQuery string
	if partitionHint == "" {
		dataQuery = fmt.Sprintf(sqlQuerySysLog,
			"",
			strings.Join(conditions, " AND "))
	} else {
		dataQuery = fmt.Sprintf(sqlQuerySysLog,
			partitionHint,
			strings.Join(conditions, " AND "))
	}

	args = append(args, (params.Page-1)*params.PageSize, params.PageSize)

	log.Printf("Executing syslog query: %s with args: %v", dataQuery, args)

	if err := tenantConn.QueryRowsCtx(ctx, &logs, dataQuery, args...); err != nil {
		log.Printf("Error executing query for syslog: %v\nQuery: %s\nArgs: %v", err, dataQuery, args)
		return nil, 0, fmt.Errorf("failed to query sys logs: %w", err)
	}

	return logs, totalCount, nil
}

// buildSysQueryConditions 构建系统日志查询条件
func (m *LogModel) buildSysQueryConditions(params QuerySysLogParams) ([]string, []interface{}) {
	var conditions []string
	var args []interface{}

	// 处理日期范围
	if params.DateRange != "" {
		dateParts := strings.Split(params.DateRange, ",")
		if len(dateParts) == 2 {
			startDate := strings.TrimSpace(dateParts[0]) + " 00:00:00"
			endDate := strings.TrimSpace(dateParts[1]) + " 23:59:59.999" // 包含当天
			conditions = append(conditions, "log_time BETWEEN ? AND ?")
			args = append(args, startDate, endDate)
		} else {
			log.Printf("Invalid DateRange format: %s", params.DateRange)
		}
	}

	// 各字段的精确/模糊查询条件
	if params.Level != "" {
		// 根据日志级别构建筛选条件
		switch strings.ToUpper(params.Level) {
		case "INFO":
			conditions = append(conditions, "level IN ('INFO', 'WARN', 'ERROR')")
		case "WARN":
			conditions = append(conditions, "level IN ('WARN', 'ERROR')")
		case "ERROR":
			conditions = append(conditions, "level = 'ERROR'")
		case "DEBUG":
			conditions = append(conditions, "level IN ('DEBUG', 'INFO', 'WARN', 'ERROR')")
		default:
			conditions = append(conditions, "level = ?")
			args = append(args, params.Level)
		}
	} else {
		// 不指定级别时不添加条件
	}
	if params.Thread != "" {
		conditions = append(conditions, "thread LIKE ?")
		args = append(args, "%"+params.Thread+"%")
	}
	if params.Logger != "" {
		conditions = append(conditions, "logger LIKE ?")
		args = append(args, "%"+params.Logger+"%")
	}
	if params.Message != "" {
		conditions = append(conditions, "message LIKE ?")
		args = append(args, "%"+params.Message+"%")
	}
	if params.UserId != "" {
		conditions = append(conditions, "userId = ?")
		args = append(args, params.UserId)
	}
	if params.EventType != "" {
		conditions = append(conditions, "event_type = ?")
		args = append(args, params.EventType)
	}
	if params.ErrorCode != "" {
		conditions = append(conditions, "error_code = ?")
		args = append(args, params.ErrorCode)
	}
	if params.ServiceName != "" {
		conditions = append(conditions, "service_name = ?")
		args = append(args, params.ServiceName)
	}
	if params.TraceId != "" {
		conditions = append(conditions, "trace_id = ?")
		args = append(args, params.TraceId)
	}
	if params.ClientIp != "" {
		conditions = append(conditions, "client_ip = ?")
		args = append(args, params.ClientIp)
	}
	if params.RequestPath != "" {
		conditions = append(conditions, "request_path LIKE ?")
		args = append(args, "%"+params.RequestPath+"%")
	}
	if params.HostInfo != "" {
		conditions = append(conditions, "host_info = ?")
		args = append(args, params.HostInfo)
	}
	if params.TenantID != "" {
		conditions = append(conditions, "tenant_id = ?")
		args = append(args, params.TenantID)
	}

	// 添加默认条件
	if len(conditions) == 0 {
		conditions = append(conditions, "1=1")
	}

	return conditions, args
}

// getPartitionHint 根据时间范围生成分区提示，并判断查询是否涉及历史分区
func (m *LogModel) getPartitionHint(dateRange string) (string, bool) {
	if dateRange == "" {
		return "", false // 如果没有日期范围，查询所有分区，不添加PARTITION语法
	}

	dateParts := strings.Split(dateRange, ",")
	if len(dateParts) != 2 {
		return "", false // 日期格式不正确，查询所有分区
	}

	// 解析开始和结束日期
	startDate := strings.TrimSpace(dateParts[0])
	endDate := strings.TrimSpace(dateParts[1])

	// 检查日期格式
	layout := "2006-01-02"
	startTime, err := time.Parse(layout, startDate)
	if err != nil {
		log.Printf("无法解析开始日期 %s: %v", startDate, err)
		return "", false
	}

	endTime, err := time.Parse(layout, endDate)
	if err != nil {
		log.Printf("无法解析结束日期 %s: %v", endDate, err)
		return "", false
	}

	// 计算当前时间和默认保留期
	now := time.Now()
	defaultRetentionPeriod := 90 * 24 * time.Hour // 默认90天
	oldestSafeDate := now.Add(-defaultRetentionPeriod)

	// 判断查询是否涉及可能已被清理的历史数据
	if startTime.Before(oldestSafeDate) {
		// 查询范围包含可能已被清理的数据
		log.Printf("查询范围 (%s 到 %s) 包含可能已超出保留期的数据", startDate, endDate)

		// 如果只有开始日期在保留期外，而结束日期在保留期内，则调整查询
		if endTime.After(oldestSafeDate) {
			// 调整查询范围至最早可用的分区开始
			log.Printf("调整查询范围至保留期内：%s 到 %s", oldestSafeDate.Format(layout), endDate)

			// 计算最早可用分区的年月
			oldestSafeYearMonth := oldestSafeDate.Format("200601")

			// 获取可能存在的分区列表（可能需要通过数据库查询）
			// 这里简化处理，构建一个安全的分区列表
			var partitions []string

			// 从最早安全月份到结束月份，添加所有可能的分区
			startYearMonth := oldestSafeDate.Format("200601")
			endYearMonth := endTime.Format("200601")

			// 检查是否需要包含历史分区
			includeHistory := false
			if startYearMonth <= oldestSafeYearMonth {
				includeHistory = true
			}

			// 构建分区列表
			if includeHistory {
				partitions = append(partitions, "p_history")
			}

			// 添加从安全月份到结束月份的所有月度分区
			currentYM := startYearMonth
			for currentYM <= endYearMonth {
				partitionName := fmt.Sprintf("%s%s", partitionPrefix, currentYM)
				partitions = append(partitions, partitionName)

				// 增加一个月
				y, _ := strconv.Atoi(currentYM[:4])
				m, _ := strconv.Atoi(currentYM[4:])
				m++
				if m > 12 {
					y++
					m = 1
				}
				currentYM = fmt.Sprintf("%04d%02d", y, m)
			}

			// 如果日期范围特别大，可能跨越很多分区，这时不使用分区提示
			if len(partitions) > 6 {
				return "", false
			}

			return "PARTITION(" + strings.Join(partitions, ",") + ")", false
		}

		// 如果整个查询范围都在保留期外，标记为历史查询
		return "p_history", true
	}

	// 提取年月，用于分区名称
	startYearMonth := startTime.Format("200601") // 格式如 "202406"
	endYearMonth := endTime.Format("200601")

	// 如果开始日期和结束日期在同一个月，只需要一个分区
	if startYearMonth == endYearMonth {
		return fmt.Sprintf("%s%s", partitionPrefix, startYearMonth), false
	}

	// 构建分区列表
	var partitions []string

	// 检查开始日期是否在当前保留期内
	if startTime.Before(oldestSafeDate) {
		// 如果开始日期在保留期外，添加历史分区
		partitions = append(partitions, "p_history")

		// 调整开始年月为最早可用分区
		startYearMonth = oldestSafeDate.Format("200601")
	}

	// 从开始年月到结束年月，逐月添加分区
	currentYM := startYearMonth
	for currentYM <= endYearMonth {
		partitionName := fmt.Sprintf("%s%s", partitionPrefix, currentYM)
		partitions = append(partitions, partitionName)

		// 增加一个月
		y, _ := strconv.Atoi(currentYM[:4])
		m, _ := strconv.Atoi(currentYM[4:])
		m++
		if m > 12 {
			y++
			m = 1
		}
		currentYM = fmt.Sprintf("%04d%02d", y, m)
	}

	// 如果日期范围特别大，可能跨越很多分区，这时不使用分区提示
	if len(partitions) > 6 {
		return "", false
	}

	if len(partitions) == 0 {
		return "", false
	}

	return "PARTITION(" + strings.Join(partitions, ",") + ")", false
}

// --- 管理日志结构和方法 ---

// AdminLogEntry 完整管理日志记录（查询结果）
type AdminLogEntry struct {
	Id            int64          `db:"id"`
	LogTime       time.Time      `db:"log_time"`
	Thread        string         `db:"thread"`
	Level         string         `db:"level"`
	Logger        string         `db:"logger"`
	Message       string         `db:"message"`
	UserId        string         `db:"userId"`
	OperationType string         `db:"operation_type"`
	ResultStatus  string         `db:"result_status"`
	ClientIp      string         `db:"client_ip"`
	Module        string         `db:"module"`
	RequestPath   string         `db:"request_path"`
	RequestParams sql.NullString `db:"request_params"`
	ResponseData  sql.NullString `db:"response_data"`
	SessionId     sql.NullString `db:"session_id"`
	TenantId      string         `db:"tenant_id"`
}

// WriteAdminLogParams 管理日志写入参数
type WriteAdminLogParams struct {
	Thread        string
	Level         string
	Logger        string
	Message       string
	UserId        string
	OperationType string
	ResultStatus  string
	ClientIp      string
	Module        string
	RequestPath   string
	RequestParams *string // 可选字段
	ResponseData  *string
	SessionId     *string
	TenantID      string
}

// QueryAdminLogParams 管理日志查询参数
type QueryAdminLogParams struct {
	Level         string
	Thread        string
	Logger        string
	Message       string
	DateRange     string
	Page          int
	PageSize      int
	UserId        string
	OperationType string
	ResultStatus  string
	ClientIp      string
	Module        string
	RequestPath   string
	SessionId     string
	TenantID      string
}

// BatchWriteAdminLogs 批量写入管理日志（支持多租户）
func (m *LogModel) BatchWriteAdminLogs(ctx context.Context, tenantID string, logs []WriteAdminLogParams) error {
	if len(logs) == 0 {
		return nil
	}

	// 获取租户数据库连接
	tenantConn, err := m.getTenantConn(tenantID)
	if err != nil {
		return fmt.Errorf("failed to get tenant database connection: %w", err)
	}

	// 使用TransactCtx替代BeginTx
	err = tenantConn.TransactCtx(ctx, func(ctx context.Context, session sqlx.Session) error {
		// 准备插入SQL
		var builder strings.Builder
		builder.WriteString("INSERT INTO adminlog (log_time, thread, level, logger, message, userId, " +
			"operation_type, result_status, client_ip, module, request_path, request_params, response_data, session_id, tenant_id) VALUES ")

		// 准备数据
		vals := make([]interface{}, 0, len(logs)*15) // 15个字段
		currentTime := time.Now()

		// 构建插入语句
		for i, logEntry := range logs {
			if i > 0 {
				builder.WriteString(",")
			}
			builder.WriteString("(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")

			// 添加字段值
			tenantID := logEntry.TenantID
			if tenantID == "" {
				tenantID = defaultTenantID
			}
			vals = append(vals,
				currentTime,
				logEntry.Thread,
				logEntry.Level,
				logEntry.Logger,
				logEntry.Message,
				logEntry.UserId,
				logEntry.OperationType,
				logEntry.ResultStatus,
				logEntry.ClientIp,
				logEntry.Module,
				logEntry.RequestPath,
				nullableString(logEntry.RequestParams),
				nullableString(logEntry.ResponseData),
				nullableString(logEntry.SessionId),
				tenantID,
			)
		}

		// 执行插入
		query := builder.String()
		_, err := session.ExecCtx(ctx, query, vals...)
		if err != nil {
			log.Printf("Failed to execute admin log batch insert: %v\nQuery: %s", err, query)
			return fmt.Errorf("failed to batch write admin logs: %w", err)
		}

		return nil
	})

	if err != nil {
		log.Printf("Failed to execute admin log transaction: %v", err)
		return fmt.Errorf("failed to execute admin log transaction: %w", err)
	}

	return nil
}

// GetFilteredAdminLogsWithCount 查询管理日志（支持多租户）
func (m *LogModel) GetFilteredAdminLogsWithCount(ctx context.Context, tenantID string, params QueryAdminLogParams) ([]AdminLogEntry, int, error) {
	var totalCount int
	var logs []AdminLogEntry

	// 获取租户数据库连接
	tenantConn, err := m.getTenantConn(tenantID)
	if err != nil {
		return nil, 0, fmt.Errorf("failed to get tenant database connection: %w", err)
	}

	if params.Page <= 0 {
		params.Page = 1
	}
	if params.PageSize <= 0 {
		params.PageSize = defaultPageSize
	} else if params.PageSize > maxPageSize {
		params.PageSize = maxPageSize
	}

	conditions, args := m.buildAdminQueryConditions(params)

	// 获取分区提示
	partitionHint, isHistorical := m.getPartitionHint(params.DateRange)

	// 对于历史查询（查询时间范围很早，分区可能已删除），使用不同的查询策略
	if isHistorical {
		log.Printf("检测到历史查询请求，使用特殊处理: %s", params.DateRange)

		// 构建带警告的响应
		return []AdminLogEntry{}, 0, fmt.Errorf("查询的时间范围可能已超出日志保留期，无法查询完整数据")
	}

	// 构建总数查询
	countQuery := fmt.Sprintf(sqlCountTable, "adminlog", strings.Join(conditions, " AND "))
	if err := tenantConn.QueryRowCtx(ctx, &totalCount, countQuery, args...); err != nil {
		log.Printf("Error executing count query for adminlog: %v\nQuery: %s\nArgs: %v", err, countQuery, args)
		return nil, 0, fmt.Errorf("failed to count admin logs: %w", err)
	}

	if totalCount == 0 {
		return []AdminLogEntry{}, 0, nil
	}

	// 构建查询 - 添加PARTITION分区剪枝提示
	var dataQuery string
	if partitionHint == "" {
		dataQuery = fmt.Sprintf(sqlQueryAdminLog,
			"",
			strings.Join(conditions, " AND "))
	} else {
		dataQuery = fmt.Sprintf(sqlQueryAdminLog,
			partitionHint,
			strings.Join(conditions, " AND "))
	}

	args = append(args, (params.Page-1)*params.PageSize, params.PageSize)

	log.Printf("Executing admin log query: %s with args: %v", dataQuery, args)

	if err := tenantConn.QueryRowsCtx(ctx, &logs, dataQuery, args...); err != nil {
		log.Printf("Error executing query for adminlog: %v\nQuery: %s\nArgs: %v", err, dataQuery, args)
		return nil, 0, fmt.Errorf("failed to query admin logs: %w", err)
	}

	return logs, totalCount, nil
}

// buildAdminQueryConditions 构建管理日志查询条件
func (m *LogModel) buildAdminQueryConditions(params QueryAdminLogParams) ([]string, []interface{}) {
	var conditions []string
	var args []interface{}

	// 处理日期范围
	if params.DateRange != "" {
		dateParts := strings.Split(params.DateRange, ",")
		if len(dateParts) == 2 {
			startDate := strings.TrimSpace(dateParts[0]) + " 00:00:00"
			endDate := strings.TrimSpace(dateParts[1]) + " 23:59:59.999" // 包含当天
			conditions = append(conditions, "log_time BETWEEN ? AND ?")
			args = append(args, startDate, endDate)
		} else {
			log.Printf("Invalid DateRange format: %s", params.DateRange)
		}
	}

	// 字段条件
	if params.Level != "" {
		// 根据日志级别构建筛选条件
		switch strings.ToUpper(params.Level) {
		case "INFO":
			conditions = append(conditions, "level IN ('INFO', 'WARN', 'ERROR')")
		case "WARN":
			conditions = append(conditions, "level IN ('WARN', 'ERROR')")
		case "ERROR":
			conditions = append(conditions, "level = 'ERROR')")
		case "DEBUG":
			conditions = append(conditions, "level IN ('DEBUG', 'INFO', 'WARN', 'ERROR')")
		default:
			conditions = append(conditions, "level = ?")
			args = append(args, params.Level)
		}
	}
	if params.Thread != "" {
		conditions = append(conditions, "thread LIKE ?")
		args = append(args, "%"+params.Thread+"%")
	}
	if params.Logger != "" {
		conditions = append(conditions, "logger LIKE ?")
		args = append(args, "%"+params.Logger+"%")
	}
	if params.Message != "" {
		conditions = append(conditions, "message LIKE ?")
		args = append(args, "%"+params.Message+"%")
	}
	if params.UserId != "" {
		conditions = append(conditions, "userId = ?")
		args = append(args, params.UserId)
	}
	if params.OperationType != "" {
		conditions = append(conditions, "operation_type = ?")
		args = append(args, params.OperationType)
	}
	if params.ResultStatus != "" {
		conditions = append(conditions, "result_status = ?")
		args = append(args, params.ResultStatus)
	}
	if params.ClientIp != "" {
		conditions = append(conditions, "client_ip = ?")
		args = append(args, params.ClientIp)
	}
	if params.Module != "" {
		conditions = append(conditions, "module = ?")
		args = append(args, params.Module)
	}
	if params.RequestPath != "" {
		conditions = append(conditions, "request_path LIKE ?")
		args = append(args, "%"+params.RequestPath+"%")
	}
	if params.SessionId != "" {
		conditions = append(conditions, "session_id = ?")
		args = append(args, params.SessionId)
	}
	if params.TenantID != "" {
		conditions = append(conditions, "tenant_id = ?")
		args = append(args, params.TenantID)
	}

	// 添加默认条件
	if len(conditions) == 0 {
		conditions = append(conditions, "1=1")
	}

	return conditions, args
}

// --- 辅助函数 ---

// nullableString 将指针转换为字符串，如果指针为 nil 则返回空字符串
func nullableString(s *string) string {
	if s == nil {
		return ""
	}
	return *s
}

func nullableJSONString(s *string) interface{} {
	if s == nil || *s == "" {
		return nil
	}
	return *s
}
