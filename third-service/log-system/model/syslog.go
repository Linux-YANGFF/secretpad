package model

import (
	"context"
	"database/sql"
	"fmt"
	"log"
	"strings"
	"time"

	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

const (
	adminLogBaseTable = "adminlog"
	sysLogBaseTable   = "syslog"
)

// --- AdminLog ---

// AdminLogEntry 对应 adminlog 表结构
type AdminLogEntry struct {
	Id            int            `db:"id"`
	Timestamp     time.Time      `db:"timestamp"` // 使用 time.Time 对应 TIMESTAMP(3)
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
	RequestParams sql.NullString `db:"request_params"` // TEXT 可以为 NULL
	ResponseData  sql.NullString `db:"response_data"`  // TEXT 可以为 NULL
	SessionId     sql.NullString `db:"session_id"`     // VARCHAR 可以为 NULL
}

// WriteAdminLogParams 写入 AdminLog 的参数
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
	RequestParams *string // 使用指针表示可选
	ResponseData  *string // 使用指针表示可选
	SessionId     *string // 使用指针表示可选
}

// QueryAdminLogParams 查询 AdminLog 的参数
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
}

// --- SysLog ---

// SysLogEntry 对应 syslog 表结构
type SysLogEntry struct {
	Id            int            `db:"id"`
	Timestamp     time.Time      `db:"timestamp"` // 使用 time.Time 对应 TIMESTAMP(6)
	Thread        string         `db:"thread"`
	Level         string         `db:"level"` // ENUM 在 Go 中通常映射为 string
	Logger        string         `db:"logger"`
	Message       string         `db:"message"`
	UserId        string         `db:"userId"`
	EventType     string         `db:"event_type"`
	ErrorCode     sql.NullString `db:"error_code"`
	ClientIp      sql.NullString `db:"client_ip"`
	RequestPath   sql.NullString `db:"request_path"`
	StackTrace    sql.NullString `db:"stack_trace"` // TEXT 可以为 NULL
	ServiceName   sql.NullString `db:"service_name"`
	HostInfo      sql.NullString `db:"host_info"`
	TraceId       sql.NullString `db:"trace_id"`       // VARCHAR 可以为 NULL
	ResourceUsage sql.NullString `db:"resource_usage"` // JSON 可以为 NULL
}

// WriteSysLogParams 写入 SysLog 的参数
type WriteSysLogParams struct {
	Thread        string
	Level         string
	Logger        string
	Message       string
	UserId        string
	EventType     string
	ErrorCode     string
	ClientIp      string
	RequestPath   string
	StackTrace    *string // 使用指针表示可选
	ServiceName   string
	HostInfo      string
	TraceId       *string // 使用指针表示可选
	ResourceUsage *string // 使用指针表示可选
}

// QuerySysLogParams 查询 SysLog 的参数
type QuerySysLogParams struct {
	Level       string
	Thread      string
	Logger      string
	Message     string
	DateRange   string
	Page        int
	PageSize    int
	UserId      string
	EventType   string
	ErrorCode   string
	ClientIp    string
	RequestPath string
	ServiceName string
	HostInfo    string
	TraceId     string
}

// --- LogModel ---

type LogModel struct {
	conn sqlx.SqlConn
}

func NewLogModel(conn sqlx.SqlConn) *LogModel {
	return &LogModel{
		conn: conn,
	}
}

// --- AdminLog Methods ---

func (m *LogModel) BatchWriteAdminLogs(ctx context.Context, logs []WriteAdminLogParams) error {
	if len(logs) == 0 {
		return nil
	}
	// adminlog 通常不需要按日分表，直接写入基表
	tableName := adminLogBaseTable

	// 构建批量插入SQL
	var builder strings.Builder
	// 注意字段列表要与 WriteAdminLogParams 和 adminlog 表结构对应
	builder.WriteString(fmt.Sprintf("INSERT INTO %s (timestamp, thread, level, logger, message, userId, operation_type, result_status, client_ip, module, request_path, request_params, response_data, session_id) VALUES ", tableName))

	vals := make([]interface{}, 0, len(logs)*14) // 14 个字段
	currentTime := time.Now()                    // 统一批次时间戳

	for i, logEntry := range logs {
		if i > 0 {
			builder.WriteString(",")
		}
		builder.WriteString("(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")

		// 处理可选字段的 NULL 值
		reqParams := sql.NullString{String: "", Valid: false}
		if logEntry.RequestParams != nil {
			reqParams = sql.NullString{String: *logEntry.RequestParams, Valid: true}
		}
		respData := sql.NullString{String: "", Valid: false}
		if logEntry.ResponseData != nil {
			respData = sql.NullString{String: *logEntry.ResponseData, Valid: true}
		}
		sessId := sql.NullString{String: "", Valid: false}
		if logEntry.SessionId != nil {
			sessId = sql.NullString{String: *logEntry.SessionId, Valid: true}
		}

		vals = append(vals,
			currentTime, // 使用统一时间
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
			reqParams,
			respData,
			sessId,
		)
	}

	query := builder.String()
	_, err := m.conn.ExecCtx(ctx, query, vals...)
	if err != nil {
		log.Printf("Failed to execute batch query for table %s: %v", tableName, err)
		return fmt.Errorf("failed to batch write admin logs to table %s: %w", tableName, err)
	}

	return nil
}

func (m *LogModel) GetFilteredAdminLogsWithCount(ctx context.Context, params QueryAdminLogParams) ([]AdminLogEntry, int, error) {
	var totalCount int
	var logs []AdminLogEntry

	// adminlog 不再需要按日期分表查询，直接查基表
	tableName := adminLogBaseTable

	if params.Page <= 0 {
		params.Page = 1
	}
	if params.PageSize <= 0 {
		params.PageSize = 10
	}

	conditions, args := m.buildAdminQueryConditions(params)

	// 构建总数查询
	countQuery := fmt.Sprintf("SELECT COUNT(id) FROM %s WHERE %s", tableName, strings.Join(conditions, " AND "))
	if err := m.conn.QueryRowCtx(ctx, &totalCount, countQuery, args...); err != nil {
		log.Printf("Error executing count query for adminlog: %v\nQuery: %s\nArgs: %v", err, countQuery, args)
		return nil, 0, fmt.Errorf("failed to count admin logs: %w", err)
	}

	if totalCount == 0 {
		return []AdminLogEntry{}, 0, nil
	}

	// 构建分页数据查询
	// 注意 SELECT 的字段列表要与 AdminLogEntry 结构体和数据库表匹配
	dataQuery := fmt.Sprintf("SELECT id, timestamp, thread, level, logger, message, userId, operation_type, result_status, client_ip, module, request_path, request_params, response_data, session_id FROM %s WHERE %s ORDER BY timestamp DESC LIMIT ?, ?", tableName, strings.Join(conditions, " AND "))
	args = append(args, (params.Page-1)*params.PageSize, params.PageSize)

	log.Printf("Executing admin log query: %s with args: %v", dataQuery, args)

	if err := m.conn.QueryRowsCtx(ctx, &logs, dataQuery, args...); err != nil {
		log.Printf("Error executing query for adminlog: %v\nQuery: %s\nArgs: %v", err, dataQuery, args)
		return nil, 0, fmt.Errorf("failed to query admin logs: %w", err)
	}

	return logs, totalCount, nil
}

func (m *LogModel) buildAdminQueryConditions(params QueryAdminLogParams) ([]string, []interface{}) {
	var conditions []string
	var args []interface{}

	// 处理日期范围
	if params.DateRange != "" {
		dateParts := strings.Split(params.DateRange, ",")
		if len(dateParts) == 2 {
			startDate := strings.TrimSpace(dateParts[0]) + " 00:00:00"
			endDate := strings.TrimSpace(dateParts[1]) + " 23:59:59.999" // 包含当天
			conditions = append(conditions, "timestamp BETWEEN ? AND ?")
			args = append(args, startDate, endDate)
		} else {
			log.Printf("Invalid DateRange format: %s", params.DateRange)
		}
	}

	if params.Level != "" {
		conditions = append(conditions, "level LIKE ?")
		args = append(args, "%"+params.Level+"%")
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

	if len(conditions) == 0 {
		conditions = append(conditions, "1=1")
	}

	return conditions, args
}

// --- SysLog Methods ---

func (m *LogModel) BatchWriteSysLogs(ctx context.Context, logs []WriteSysLogParams) error {
	if len(logs) == 0 {
		return nil
	}

	// SysLog 需要按日期分表，因此查找当前日期对应的表名
	tableName := m.getCurrentSysLogTableName(ctx)

	// 构建批量插入SQL
	var builder strings.Builder
	// 注意字段列表要与 WriteSysLogParams 和 syslog 表结构对应
	builder.WriteString(fmt.Sprintf("INSERT INTO %s (timestamp, thread, level, logger, message, userId, event_type, error_code, client_ip, request_path, stack_trace, service_name, host_info, trace_id, resource_usage) VALUES ", tableName))

	vals := make([]interface{}, 0, len(logs)*15) // 15 个字段
	currentTime := time.Now()                    // 统一批次时间

	for i, logEntry := range logs {
		if i > 0 {
			builder.WriteString(",")
		}
		builder.WriteString("(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")

		// 处理可选字段
		stackTrace := sql.NullString{String: "", Valid: false}
		if logEntry.StackTrace != nil {
			stackTrace = sql.NullString{String: *logEntry.StackTrace, Valid: true}
		}
		traceId := sql.NullString{String: "", Valid: false}
		if logEntry.TraceId != nil {
			traceId = sql.NullString{String: *logEntry.TraceId, Valid: true}
		}
		resourceUsage := sql.NullString{String: "", Valid: false}
		if logEntry.ResourceUsage != nil {
			resourceUsage = sql.NullString{String: *logEntry.ResourceUsage, Valid: true}
		}

		// 确保 UserId 有默认值
		userId := logEntry.UserId
		if userId == "" {
			userId = "SYSTEM"
		}

		vals = append(vals,
			currentTime, // 使用统一时间戳
			logEntry.Thread,
			logEntry.Level,
			logEntry.Logger,
			logEntry.Message,
			userId,
			logEntry.EventType,
			logEntry.ErrorCode,
			logEntry.ClientIp,
			logEntry.RequestPath,
			stackTrace,
			logEntry.ServiceName,
			logEntry.HostInfo,
			traceId,
			resourceUsage,
		)
	}

	query := builder.String()
	_, err := m.conn.ExecCtx(ctx, query, vals...)
	if err != nil {
		log.Printf("Failed to execute batch query for table %s: %v", tableName, err)
		return fmt.Errorf("failed to batch write sys logs to table %s: %w", tableName, err)
	}

	return nil
}

func (m *LogModel) GetFilteredSysLogsWithCount(ctx context.Context, params QuerySysLogParams) ([]SysLogEntry, int, error) {
	var totalCount int
	var logs []SysLogEntry

	if params.Page <= 0 {
		params.Page = 1
	}
	if params.PageSize <= 0 {
		params.PageSize = 10
	}

	conditions, argsTmp := m.buildSysQueryConditions(params)

	// 解析日期范围，获取需要查询的 syslog 表列表
	tables, err := m.constructSysLogTableList(ctx, params.DateRange)
	if err != nil {
		return nil, 0, fmt.Errorf("failed to construct syslog table list: %w", err)
	}

	if len(tables) == 0 {
		log.Printf("No syslog tables found for the date range: %s", params.DateRange)
		// 即使没有历史表，也应该尝试查询当前表
		tables = append(tables, sysLogBaseTable)
		// return []SysLogEntry{}, 0, nil
	}

	// 构建 UNION ALL 查询
	var unionQueryBuilder, unionQueryCountBuilder strings.Builder
	var finalArgs []interface{}

	for _, table := range tables {
		// 检查表是否存在，避免查询不存在的表导致错误
		if !m.tableExists(ctx, table) {
			log.Printf("Syslog table %s does not exist, skipping.", table)
			continue
		}

		// 每个子查询需要独立的参数副本
		subArgs := append([]interface{}{}, argsTmp...)
		whereClause := strings.Join(conditions, " AND ")

		if unionQueryBuilder.Len() > 0 {
			unionQueryBuilder.WriteString(" UNION ALL ")
			unionQueryCountBuilder.WriteString(" UNION ALL ")
		}
		// 注意 SELECT 字段列表
		unionQueryBuilder.WriteString(fmt.Sprintf("SELECT id, timestamp, thread, level, logger, message, userId, event_type, error_code, client_ip, request_path, stack_trace, service_name, host_info, trace_id, resource_usage FROM %s WHERE %s", table, whereClause))
		unionQueryCountBuilder.WriteString(fmt.Sprintf("SELECT COUNT(id) as count FROM %s WHERE %s", table, whereClause))
		finalArgs = append(finalArgs, subArgs...)
	}

	// 如果过滤后没有可查询的表
	if unionQueryBuilder.Len() == 0 {
		log.Printf("No existing syslog tables to query after filtering for date range: %s", params.DateRange)
		return []SysLogEntry{}, 0, nil
	}

	// 查询总数
	countQuery := fmt.Sprintf("SELECT SUM(count) FROM (%s) AS total", unionQueryCountBuilder.String())
	log.Printf("Executing syslog count query: %s with args: %v", countQuery, finalArgs)
	if err := m.conn.QueryRowCtx(ctx, &totalCount, countQuery, finalArgs...); err != nil {
		// 如果 UNION 查询的表都不存在，这里可能会出错，但上面已经处理了
		log.Printf("Error executing count query for syslog: %v\nQuery: %s\nArgs: %v", err, countQuery, finalArgs)
		return nil, 0, fmt.Errorf("failed to count sys logs: %w", err)
	}

	if totalCount == 0 {
		return []SysLogEntry{}, 0, nil
	}

	// 构建最终的分页查询
	finalQuery := fmt.Sprintf("%s ORDER BY timestamp DESC LIMIT ?, ?", unionQueryBuilder.String())
	finalArgs = append(finalArgs, (params.Page-1)*params.PageSize, params.PageSize)

	log.Printf("Executing syslog data query: %s with args: %v", finalQuery, finalArgs)

	if err := m.conn.QueryRowsCtx(ctx, &logs, finalQuery, finalArgs...); err != nil {
		log.Printf("Error executing query for syslog: %v\nQuery: %s\nArgs: %v", err, finalQuery, finalArgs)
		return nil, 0, fmt.Errorf("failed to query sys logs: %w", err)
	}

	return logs, totalCount, nil
}

func (m *LogModel) buildSysQueryConditions(params QuerySysLogParams) ([]string, []interface{}) {
	var conditions []string
	var args []interface{}

	// 过滤条件
	if params.Level != "" {
		conditions = append(conditions, "level = ?") // 使用精确匹配 ENUM
		args = append(args, params.Level)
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
	if params.ClientIp != "" {
		conditions = append(conditions, "client_ip = ?")
		args = append(args, params.ClientIp)
	}
	if params.RequestPath != "" {
		conditions = append(conditions, "request_path LIKE ?")
		args = append(args, "%"+params.RequestPath+"%")
	}
	if params.ServiceName != "" {
		conditions = append(conditions, "service_name = ?")
		args = append(args, params.ServiceName)
	}
	if params.HostInfo != "" {
		conditions = append(conditions, "host_info = ?")
		args = append(args, params.HostInfo)
	}
	if params.TraceId != "" {
		conditions = append(conditions, "trace_id = ?")
		args = append(args, params.TraceId)
	}

	// 注意：DateRange 条件不在这里添加，由 constructSysLogTableList 处理

	if len(conditions) == 0 {
		conditions = append(conditions, "1=1")
	}

	return conditions, args
}

// constructSysLogTableList 构造 SysLog 查询表列表 (保持日期分表逻辑)
func (m *LogModel) constructSysLogTableList(ctx context.Context, dateRange string) ([]string, error) {
	var tables []string
	var start, end time.Time
	var err error
	tableName := sysLogBaseTable // SysLog 基表名

	// 默认查询最近三天
	if dateRange == "" {
		end = time.Now()
		start = end.AddDate(0, 0, -3)
		log.Printf("Date range is empty, defaulting to last 3 days: %s to %s", start.Format("2006-01-02"), end.Format("2006-01-02"))
	} else {
		dateParts := strings.Split(dateRange, ",")
		if len(dateParts) != 2 {
			return nil, fmt.Errorf("invalid date range format: %s", dateRange)
		}
		startDateStr := strings.TrimSpace(dateParts[0])
		endDateStr := strings.TrimSpace(dateParts[1])
		start, err = time.Parse("2006-01-02", startDateStr)
		if err != nil {
			return nil, fmt.Errorf("invalid start date '%s': %w", startDateStr, err)
		}
		end, err = time.Parse("2006-01-02", endDateStr)
		if err != nil {
			return nil, fmt.Errorf("invalid end date '%s': %w", endDateStr, err)
		}
		// 确保结束日期在开始日期之后
		if end.Before(start) {
			return nil, fmt.Errorf("end date '%s' cannot be before start date '%s'", endDateStr, startDateStr)
		}
		log.Printf("Parsed date range: %s to %s", start.Format("2006-01-02"), end.Format("2006-01-02"))
	}

	// 总是包含当前日期的基表
	tables = append(tables, tableName)

	// 遍历日期范围（从结束日期到开始日期），生成可能的历史表名
	// 将结束日期增加一天，以便循环条件正确包含结束日期当天
	loopEnd := start // 循环条件是 After loopEnd

	for currentDate := end; currentDate.After(loopEnd.Add(-24 * time.Hour)); currentDate = currentDate.Add(-24 * time.Hour) {
		formattedDate := currentDate.Format("20060102") // yyyyMMdd 格式
		historicalTable := fmt.Sprintf("%s_%s", tableName, formattedDate)

		// 如果生成的历史表名不是当前基表名，则添加到列表
		if historicalTable != tableName {
			tables = append(tables, historicalTable)
			// 考虑备份表，例如 syslog_yyyyMMdd_1，如果需要的话
			// backupTable := fmt.Sprintf("%s_1", historicalTable)
			// tables = append(tables, backupTable)
		}
	}

	log.Printf("Constructed syslog tables to query: %v", tables)
	return tables, nil
}

// getCurrentSysLogTableName 获取当前 SysLog 应写入的表名（通常是基表）
func (m *LogModel) getCurrentSysLogTableName(ctx context.Context) string {
	// 简单的实现，总是返回基表名。
	// 如果需要实现按日自动创建表，逻辑会更复杂，
	// 需要检查当天表是否存在，不存在则创建。
	// CREATE TABLE IF NOT EXISTS syslog_yyyymmdd LIKE syslog;
	return sysLogBaseTable
}

// tableExists 检查表是否存在
func (m *LogModel) tableExists(ctx context.Context, tableName string) bool {
	// 从配置或上下文中获取数据库名
	// 这里假设数据库名是固定的 "logs"，实际应用中可能需要更灵活的方式
	dbName := "logs" // TODO: Make this configurable or get from context/config
	query := `SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ? AND table_name = ? LIMIT 1`
	var count int
	err := m.conn.QueryRowCtx(ctx, &count, query, dbName, tableName)
	if err != nil {
		log.Printf("Error checking if table exists '%s': %v", tableName, err)
		return false // 出错时假设不存在
	}
	return count > 0
}
