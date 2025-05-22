package initializer

import (
	"context"
	"fmt"
	"log"
	"strings"
	"time"

	"third-service/common/config"
	"third-service/common/db"
	"third-service/log-system/utils"
	"third-service/log-system/utils/errcode"

	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

const (
	// 初始化SQL文件路径
	createPartitionTablesSQL = "/etc/log-system/db/migration/V1__create_partition_log_tables.sql"
	addPartitionsSQL         = "/etc/log-system/db/migration/V3__add_partitions_to_existing_tables.sql"

	// 表名 - 单表设计
	syslogTable   = "syslog"
	adminlogTable = "adminlog"

	// 日志保留天数
	syslogRetentionDays   = 90  // 系统日志保留90天
	adminlogRetentionDays = 180 // 管理日志保留180天
)

// InitLogSystem 初始化日志系统
func InitLogSystem(configFile string) error {
	// 设置默认语言为中文
	errcode.SetDefaultLanguage(errcode.LangZH)

	// 加载配置
	c, err := config.LoadConfig(configFile)
	if err != nil {
		return errcode.Wrap(errcode.ErrSystem, fmt.Errorf("加载配置文件失败: %w", err))
	}

	// 创建数据库连接
	conn, err := db.NewMysqlConnFromConfig(&c.MySQL)
	if err != nil {
		return errcode.Wrap(errcode.ErrDatabaseConnect, fmt.Errorf("连接数据库失败: %w", err))
	}

	// 检查并创建日志表结构
	if err := initDatabaseSchema(conn); err != nil {
		return errcode.Wrap(errcode.ErrDatabase, fmt.Errorf("初始化表结构失败: %w", err))
	}

	// 检查并确保表已分区
	if err := ensureTablesPartitioned(conn); err != nil {
		logx.Errorf("检查和添加表分区失败: %v", err)
		// 不中断系统启动
	}

	// 初始化日志清理器
	ctx := context.Background()

	// 系统日志清理器 - 使用90天保留期
	sysLogCleaner := utils.NewLogCleaner(conn, syslogTable, syslogRetentionDays)
	sysLogCleaner.StartAutoCleanup(ctx, 24*time.Hour) // 每天清理一次

	// 管理日志清理器 - 使用180天保留期
	adminLogCleaner := utils.NewLogCleaner(conn, adminlogTable, adminlogRetentionDays)
	adminLogCleaner.StartAutoCleanup(ctx, 24*time.Hour)

	logx.Info("日志系统初始化完成")
	return nil
}

// initDatabaseSchema 初始化数据库表结构
func initDatabaseSchema(conn sqlx.SqlConn) error {
	// 检查表是否已存在
	var syslogExists, adminlogExists int
	query1 := fmt.Sprintf("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = '%s'", syslogTable)
	query2 := fmt.Sprintf("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = '%s'", adminlogTable)

	err := conn.QueryRow(&syslogExists, query1)
	if err != nil {
		return errcode.Wrap(errcode.ErrDatabase, fmt.Errorf("无法检查syslog表是否存在: %w", err))
	}

	err = conn.QueryRow(&adminlogExists, query2)
	if err != nil {
		return errcode.Wrap(errcode.ErrDatabase, fmt.Errorf("无法检查adminlog表是否存在: %w", err))
	}

	// 如果两个表都已存在，则跳过初始化
	if syslogExists > 0 && adminlogExists > 0 {
		log.Println("日志表已存在，跳过初始化")
		return nil
	}

	// 执行创建表的SQL脚本
	sql, err := utils.ReadFile(createPartitionTablesSQL)
	if err != nil {
		return errcode.Wrap(errcode.ErrSystem, fmt.Errorf("读取表结构SQL文件失败: %w", err))
	}

	// 按语句拆分执行
	statements := splitSQLStatements(sql)
	for _, stmt := range statements {
		if stmt = strings.TrimSpace(stmt); stmt == "" {
			continue
		}

		_, err := conn.Exec(stmt)
		if err != nil {
			// 处理表已存在的情况
			if strings.Contains(err.Error(), "already exists") {
				continue
			}
			return errcode.Wrap(errcode.ErrDatabase, fmt.Errorf("执行创建表SQL失败 [%s]: %w", truncateString(stmt, 100), err))
		}
	}

	log.Println("成功创建日志分区表结构")
	return nil
}

// ensureTablesPartitioned 确保表已正确分区
func ensureTablesPartitioned(conn sqlx.SqlConn) error {
	// 检查syslog表是否已经分区
	var syslogPartitionCount int
	syslogPartitionQuery := `
		SELECT COUNT(*) 
		FROM information_schema.partitions 
		WHERE table_schema = DATABASE() 
		AND table_name = 'syslog' 
		AND partition_name IS NOT NULL`
	err := conn.QueryRow(&syslogPartitionCount, syslogPartitionQuery)
	if err != nil {
		return errcode.Wrap(errcode.ErrDatabase, fmt.Errorf("无法检查syslog表分区: %w", err))
	}

	// 检查adminlog表是否已经分区
	var adminlogPartitionCount int
	adminlogPartitionQuery := `
		SELECT COUNT(*) 
		FROM information_schema.partitions 
		WHERE table_schema = DATABASE() 
		AND table_name = 'adminlog' 
		AND partition_name IS NOT NULL`
	err = conn.QueryRow(&adminlogPartitionCount, adminlogPartitionQuery)
	if err != nil {
		return errcode.Wrap(errcode.ErrDatabase, fmt.Errorf("无法检查adminlog表分区: %w", err))
	}

	// 如果任一表无分区，执行分区添加操作
	if syslogPartitionCount == 0 || adminlogPartitionCount == 0 {
		logx.Infof("发现非分区表: syslog分区数=%d, adminlog分区数=%d，执行分区添加",
			syslogPartitionCount, adminlogPartitionCount)

		// 检查是否存在分区表
		var partitionTableExists int
		query := `
			SELECT COUNT(*) FROM information_schema.tables 
			WHERE table_schema = DATABASE() 
			AND table_name = 'partition_operation_log'`
		err := conn.QueryRow(&partitionTableExists, query)
		if err != nil {
			logx.Errorf("检查partition_operation_log表是否存在失败: %v", err)
		}

		// 如果不存在分区操作日志表，先创建它
		if partitionTableExists == 0 {
			_, err := conn.Exec(`
				CREATE TABLE IF NOT EXISTS partition_operation_log (
					id INT AUTO_INCREMENT PRIMARY KEY,
					table_name VARCHAR(100) NOT NULL,
					operation_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
					status VARCHAR(20) NOT NULL,
					details TEXT
				)`)
			if err != nil {
				logx.Errorf("创建分区操作日志表失败: %v", err)
			}
		}

		// 直接向数据库添加分区（不使用复杂的SQL脚本）
		if syslogPartitionCount == 0 {
			if err := addTablePartition(conn, "syslog"); err != nil {
				logx.Errorf("为syslog表添加分区失败: %v", err)
			} else {
				logx.Info("成功为syslog表添加分区")
			}
		}

		if adminlogPartitionCount == 0 {
			if err := addTablePartition(conn, "adminlog"); err != nil {
				logx.Errorf("为adminlog表添加分区失败: %v", err)
			} else {
				logx.Info("成功为adminlog表添加分区")
			}
		}

		logx.Info("分区添加操作完成")
	} else {
		logx.Info("表已正确分区，跳过分区添加")
	}

	return nil
}

// addTablePartition 为指定表添加分区
func addTablePartition(conn sqlx.SqlConn, tableName string) error {
	// 记录操作日志
	logQuery := fmt.Sprintf(`
		INSERT INTO partition_operation_log (table_name, operation_time, status, details)
		VALUES ('%s', NOW(), '尝试中', '正在添加分区')`, tableName)

	_, err := conn.Exec(logQuery)
	if err != nil {
		logx.Errorf("记录分区操作日志失败: %v", err)
	}

	// 检查表结构是否正确，确保主键包含log_time
	var hasProperPrimaryKey bool
	checkPKQuery := fmt.Sprintf(`
		SELECT COUNT(*) > 0 
		FROM information_schema.key_column_usage 
		WHERE table_schema = DATABASE() 
		AND table_name = '%s' 
		AND constraint_name = 'PRIMARY' 
		AND column_name = 'log_time'`, tableName)

	err = conn.QueryRow(&hasProperPrimaryKey, checkPKQuery)
	if err != nil {
		logx.Errorf("检查主键是否包含log_time失败: %v", err)
	}

	if !hasProperPrimaryKey {
		logx.Infof("表 %s 的主键不包含log_time字段，分区可能会失败", tableName)
	}

	// 先检查表中是否已有数据和分区
	var rowCount int
	countQuery := fmt.Sprintf("SELECT COUNT(*) FROM %s LIMIT 1", tableName)
	err = conn.QueryRow(&rowCount, countQuery)
	if err != nil {
		logx.Errorf("检查表 %s 是否有数据失败: %v", tableName, err)
	}

	// 检查表是否已经分区
	var partitionCount int
	partitionQuery := fmt.Sprintf(`
		SELECT COUNT(*) 
		FROM information_schema.partitions 
		WHERE table_schema = DATABASE() 
		AND table_name = '%s' 
		AND partition_name IS NOT NULL`, tableName)

	err = conn.QueryRow(&partitionCount, partitionQuery)
	if err != nil {
		logx.Errorf("检查表 %s 是否已分区失败: %v", tableName, err)
		partitionCount = 0 // 假设未分区
	}

	// 对于已分区的表，记录并返回
	if partitionCount > 0 {
		logx.Infof("表 %s 已有 %d 个分区，无需添加初始分区", tableName, partitionCount)

		// 更新操作日志
		logQuery = fmt.Sprintf(`
			INSERT INTO partition_operation_log (table_name, operation_time, status, details)
			VALUES ('%s', NOW(), '跳过', '表已有分区，无需初始化分区')`, tableName)

		_, logErr := conn.Exec(logQuery)
		if logErr != nil {
			logx.Errorf("更新分区操作日志失败: %v", logErr)
		}

		return nil
	}

	// 对于有数据的表，分区前需要确保数据已被备份
	if rowCount > 0 {
		logx.Infof("表 %s 中已有数据 (%d 行)，添加分区前请确保数据已备份", tableName, rowCount)
	}

	// 基于当前时间动态创建分区
	now := time.Now()
	currentMonth := now.Month()
	currentYear := now.Year()

	// 构建分区SQL语句 - 创建一个历史分区和未来12个月的分区
	var partitionDefs strings.Builder

	// 添加历史分区 - 覆盖当前月之前的所有时间
	historyDate := time.Date(currentYear, currentMonth, 1, 0, 0, 0, 0, now.Location())
	partitionDefs.WriteString(fmt.Sprintf("PARTITION p_history VALUES LESS THAN (TO_DAYS('%s')),\n", historyDate.Format("2006-01-02")))

	// 添加当前月和未来11个月的分区
	for i := 0; i < 12; i++ {
		partitionMonth := time.Date(currentYear, currentMonth+time.Month(i), 1, 0, 0, 0, 0, now.Location())
		nextMonth := partitionMonth.AddDate(0, 1, 0)
		partitionName := fmt.Sprintf("p_%s", partitionMonth.Format("200601")) // 格式如 p_202405

		partitionDef := fmt.Sprintf("PARTITION %s VALUES LESS THAN (TO_DAYS('%s')),\n",
			partitionName, nextMonth.Format("2006-01-02"))
		partitionDefs.WriteString(partitionDef)
	}

	// 添加未来分区
	partitionDefs.WriteString("PARTITION p_future VALUES LESS THAN MAXVALUE")

	// 完整的分区SQL
	partitionSQL := fmt.Sprintf(`
		ALTER TABLE %s PARTITION BY RANGE (TO_DAYS(log_time)) (
			%s
		)`, tableName, partitionDefs.String())

	// 执行分区添加（加入重试逻辑）
	var success bool
	for retry := 0; retry < 3; retry++ {
		_, err = conn.Exec(partitionSQL)
		if err == nil {
			success = true
			break
		}

		logx.Errorf("尝试为表 %s 添加分区失败 (尝试 %d/3): %v", tableName, retry+1, err)
		// 等待一段时间后重试
		time.Sleep(time.Duration(500*(retry+1)) * time.Millisecond)
	}

	// 记录操作结果
	var status, details string
	if !success {
		status = "失败"
		details = fmt.Sprintf("添加分区失败: %v", err)
		logx.Errorf("为表 %s 添加分区失败: %v", tableName, err)
	} else {
		status = "成功"
		details = "分区添加成功"
		logx.Infof("为表 %s 添加分区成功", tableName)
	}

	// 更新操作日志
	logQuery = fmt.Sprintf(`
		INSERT INTO partition_operation_log (table_name, operation_time, status, details)
		VALUES ('%s', NOW(), '%s', '%s')`, tableName, status, details)

	_, logErr := conn.Exec(logQuery)
	if logErr != nil {
		logx.Errorf("更新分区操作日志失败: %v", logErr)
	}

	if !success {
		return err
	}
	return nil
}

// splitSQLStatements 拆分SQL语句
func splitSQLStatements(sql string) []string {
	// 将SQL脚本按分号分割，但注意存储过程中的分号
	statements := []string{}
	currentStmt := ""

	// 增强的DELIMITER处理
	ignoreDelimiter := false
	inProcedureOrFunction := false

	lines := strings.Split(sql, "\n")
	for _, line := range lines {
		// 跳过空行和注释
		trimmedLine := strings.TrimSpace(line)
		if trimmedLine == "" || strings.HasPrefix(trimmedLine, "--") {
			continue
		}

		// DELIMITER处理 - 增强识别逻辑
		if strings.HasPrefix(strings.ToUpper(trimmedLine), "DELIMITER") ||
			strings.Contains(strings.ToUpper(trimmedLine), "DELIMITER") {
			logx.Infof("跳过不支持的DELIMITER语法: %s", trimmedLine)
			ignoreDelimiter = true
			inProcedureOrFunction = true
			continue
		}

		// 检测存储过程或函数的结束
		if inProcedureOrFunction &&
			(strings.Contains(strings.ToUpper(trimmedLine), "END") ||
				strings.Contains(strings.ToUpper(trimmedLine), "END;")) {
			logx.Infof("检测到存储过程结束: %s", trimmedLine)
			inProcedureOrFunction = false
			ignoreDelimiter = false
			continue
		}

		// 跳过存储过程或函数内的代码
		if inProcedureOrFunction || ignoreDelimiter {
			continue
		}

		// 正常SQL语句处理
		currentStmt += line + " "
		if strings.HasSuffix(trimmedLine, ";") {
			statements = append(statements, currentStmt)
			currentStmt = ""
		}
	}

	// 处理最后一个可能不以分号结尾的语句
	if strings.TrimSpace(currentStmt) != "" {
		statements = append(statements, currentStmt)
	}

	// 记录过滤后的语句数量
	logx.Infof("SQL文件解析完成: 共处理 %d 条有效SQL语句", len(statements))
	return statements
}

// truncateString 截断长字符串
func truncateString(s string, maxLen int) string {
	if len(s) <= maxLen {
		return s
	}
	return s[:maxLen] + "..."
}
