package utils

import (
	"context"
	"database/sql"
	"fmt"
	"sort"
	"strconv"
	"time"

	"third-service/log-system/utils/errcode"

	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

// SQL语句常量
const (
	// 分区查询SQL
	sqlGetPartitions = `
		SELECT partition_name 
		FROM information_schema.partitions 
		WHERE table_schema = DATABASE() 
		AND table_name = ? 
		AND partition_name IS NOT NULL`

	// 分区操作SQL模板
	sqlDropPartition   = "ALTER TABLE %s DROP PARTITION %s"
	sqlAddPartition    = "ALTER TABLE %s ADD PARTITION (PARTITION %s VALUES LESS THAN (TO_DAYS('%s')))"
	sqlAddMaxPartition = "ALTER TABLE %s ADD PARTITION (PARTITION %s VALUES LESS THAN MAXVALUE)"
	sqlReorgPartition  = "ALTER TABLE %s REORGANIZE PARTITION %s INTO (PARTITION %s VALUES LESS THAN (TO_DAYS('%s')), PARTITION %s VALUES LESS THAN MAXVALUE)"

	// 分区检查SQL
	sqlCheckPartitioned = `
		SELECT COUNT(*) 
		FROM information_schema.partitions 
		WHERE table_schema = DATABASE() 
		AND table_name = ? 
		AND partition_name IS NOT NULL`
)

// 分区相关常量
const (
	partitionFuturePrefix = "p"          // 分区前缀
	partitionMaxValue     = "p_future"   // 最大值分区名
	dateOnlyFormat        = "2006-01-02" // 日期格式
	yearMonthFormat       = "200601"     // 年月格式
)

// LogCleaner 日志清理器结构
type LogCleaner struct {
	db              sqlx.SqlConn
	retentionDays   int
	partitionFormat string
	tableName       string
	isActive        bool
}

// NewLogCleaner 创建日志清理器
func NewLogCleaner(db sqlx.SqlConn, tableName string, retentionDays int) *LogCleaner {
	return &LogCleaner{
		db:              db,
		retentionDays:   retentionDays,
		partitionFormat: partitionFuturePrefix + "%s", // 分区命名格式 (p202406)
		tableName:       tableName,
		isActive:        true,
	}
}

// StartAutoCleanup 开始自动清理日志数据
func (c *LogCleaner) StartAutoCleanup(ctx context.Context, interval time.Duration) {
	logx.Infof("开始定期清理日志数据，表：%s，保留天数：%d, 间隔：%v", c.tableName, c.retentionDays, interval)

	// 首次立即执行一次清理
	err := c.CleanupExpiredLogs(ctx)
	if err != nil {
		logx.Errorf("清理日志数据失败：%v", err)
	}

	// 定时清理
	go func() {
		ticker := time.NewTicker(interval)
		defer ticker.Stop()

		for {
			select {
			case <-ctx.Done():
				logx.Info("日志清理服务停止")
				return
			case <-ticker.C:
				if !c.isActive {
					continue
				}

				logx.Infof("开始定期清理表 %s 的日志数据", c.tableName)
				err := c.CleanupExpiredLogs(ctx)
				if err != nil {
					logx.Errorf("清理日志数据失败：%v", err)
				}
			}
		}
	}()
}

// Pause 暂停清理服务
func (c *LogCleaner) Pause() {
	c.isActive = false
	logx.Info("日志清理服务已暂停")
}

// Resume 恢复清理服务
func (c *LogCleaner) Resume() {
	c.isActive = true
	logx.Info("日志清理服务已恢复")
}

// CleanupExpiredLogs 清理过期日志数据
func (c *LogCleaner) CleanupExpiredLogs(ctx context.Context) error {
	// 首先检查表是否支持分区
	isPartitioned, err := c.isTablePartitioned(ctx, c.tableName)
	if err != nil {
		return errcode.Wrap(errcode.ErrPartition, fmt.Errorf("检查表是否支持分区失败：%w", err))
	}

	if !isPartitioned {
		logx.Infof("表 %s 不支持分区，跳过分区管理操作", c.tableName)
		return nil
	}

	// 计算过期日期 - 保留期之前的日期被视为过期
	currentTime := time.Now()
	expirationDate := currentTime.AddDate(0, 0, -c.retentionDays)

	// 关键改变：为了安全起见，我们确保只删除完全过期的月份
	// 将过期日期调整为该月的第一天，这样只清理整月都已过期的分区
	safeExpirationDate := time.Date(expirationDate.Year(), expirationDate.Month(), 1, 0, 0, 0, 0, currentTime.Location())

	// 例如：如果今天是2025-05-20，保留期180天，那么过期日期是2024-11-21
	// 为了安全起见，我们调整为2024-11-01，这样只清理2024-10及之前的分区
	// 2024-11的分区会被保留，虽然其中1-20日的数据技术上已过期
	expirationYearMonth := safeExpirationDate.Format("200601") // 格式如 "202411"

	logx.Infof("清理表 %s 的过期数据，保留期：%d天，过期界限日期：%s，安全起见只清理 %s 月之前的分区",
		c.tableName, c.retentionDays, expirationDate.Format("2006-01-02"),
		safeExpirationDate.AddDate(0, -1, 0).Format("2006-01"))

	// 获取当前分区列表
	partitions, err := c.getTablePartitions(ctx, c.tableName)
	if err != nil {
		return errcode.Wrap(errcode.ErrPartition, fmt.Errorf("获取分区列表失败：%w", err))
	}

	// 保护性机制：确保至少保留两个最近的分区，即使它们已经过期
	// 这有助于防止意外删除所有数据分区
	monthlyPartitions := make([]string, 0)
	for _, partition := range partitions {
		// 跳过p_future和p_history分区
		if partition == "p_future" || partition == "p_history" {
			continue
		}

		// 尝试解析分区名称中的年月
		var yearMonth string
		_, err := fmt.Sscanf(partition, c.partitionFormat, &yearMonth)
		if err == nil {
			monthlyPartitions = append(monthlyPartitions, partition)
		}
	}

	// 按年月对分区进行排序，以便我们可以保留最近的N个分区
	sort.Slice(monthlyPartitions, func(i, j int) bool {
		var yearMonthI, yearMonthJ string
		fmt.Sscanf(monthlyPartitions[i], c.partitionFormat, &yearMonthI)
		fmt.Sscanf(monthlyPartitions[j], c.partitionFormat, &yearMonthJ)
		return yearMonthI > yearMonthJ // 降序排序，最新的在前面
	})

	// 至少保留的分区数量
	minPartitionsToKeep := 2

	// 清理过期分区
	cleaned := 0
	for _, partition := range partitions {
		// 跳过特殊分区
		if partition == "p_future" || partition == "p_history" {
			continue
		}

		// 检查分区是否是需要保护的最近分区
		isProtectedPartition := false
		for i := 0; i < minPartitionsToKeep && i < len(monthlyPartitions); i++ {
			if partition == monthlyPartitions[i] {
				isProtectedPartition = true
				break
			}
		}

		if isProtectedPartition {
			logx.Infof("保护最近分区 %s，跳过清理", partition)
			continue
		}

		// 检查分区格式是否符合 p202406 格式
		var yearMonth string
		_, err := fmt.Sscanf(partition, c.partitionFormat, &yearMonth)
		if err != nil {
			logx.Infof("分区 %s 不符合命名格式，跳过", partition)
			continue
		}

		// 检查是否过期 - 只删除完全早于安全过期月份的分区
		// 例如：如果安全过期月份是202411，则只删除202410及之前的分区
		if yearMonth < expirationYearMonth {
			logx.Infof("删除过期分区 %s (早于 %s)", partition, expirationYearMonth)

			// 使用drop分区语句删除分区
			err := c.dropPartition(ctx, c.tableName, partition)
			if err != nil {
				logErr := errcode.Wrap(errcode.ErrLogPartition,
					fmt.Errorf("删除表 %s 的分区 %s 失败：%w", c.tableName, partition, err))
				logx.Error(logErr.Error())
				continue
			}
			cleaned++
		}
	}

	if cleaned > 0 {
		logx.Infof("已清理 %d 个过期分区", cleaned)
	} else {
		logx.Infof("没有找到过期分区需要清理")
	}

	// 创建未来分区 (预创建最多3个月的分区)
	return c.createFuturePartitions(ctx, 3)
}

// createFuturePartitions 创建未来分区
func (c *LogCleaner) createFuturePartitions(ctx context.Context, monthsAhead int) error {
	// 首先检查表是否支持分区
	isPartitioned, err := c.isTablePartitioned(ctx, c.tableName)
	if err != nil {
		return errcode.Wrap(errcode.ErrPartition, fmt.Errorf("检查表是否支持分区失败：%w", err))
	}

	if !isPartitioned {
		logx.Infof("表 %s 不支持分区，跳过创建未来分区操作", c.tableName)
		return nil
	}

	// 获取当前分区列表
	existingPartitions, err := c.getTablePartitions(ctx, c.tableName)
	if err != nil {
		return errcode.Wrap(errcode.ErrPartition, fmt.Errorf("获取分区列表失败：%w", err))
	}

	// 检查是否存在MAXVALUE分区
	hasMaxValuePartition := false
	maxValuePartitionName := ""
	for _, p := range existingPartitions {
		// 检查是否为MAXVALUE分区（通常命名为p_future）
		if p == "p_future" {
			hasMaxValuePartition = true
			maxValuePartitionName = p
			break
		}
	}

	// 分析现有分区，找出最大的月份分区
	currentTime := time.Now()
	latestPartitionDate := time.Date(currentTime.Year()-10, 1, 1, 0, 0, 0, 0, currentTime.Location()) // 设置一个足够早的初始值

	// 分析当前分区结构
	for _, partition := range existingPartitions {
		// 跳过p_future和p_history分区
		if partition == "p_future" || partition == "p_history" {
			continue
		}

		// 尝试解析分区名称中的年月，例如从p_202405解析出202405
		var yearMonth string
		_, err := fmt.Sscanf(partition, c.partitionFormat, &yearMonth)
		if err != nil {
			continue // 跳过不符合格式的分区
		}

		// 尝试将yearMonth转换为时间
		year, err1 := strconv.Atoi(yearMonth[:4])
		month, err2 := strconv.Atoi(yearMonth[4:])

		if err1 == nil && err2 == nil && month >= 1 && month <= 12 {
			partitionDate := time.Date(year, time.Month(month), 1, 0, 0, 0, 0, currentTime.Location())
			if partitionDate.After(latestPartitionDate) {
				latestPartitionDate = partitionDate
			}
		}
	}

	// 确定需要创建的分区范围
	startDate := latestPartitionDate

	// 如果最新分区日期为初始值，说明没有有效的月份分区
	// 这种情况下从当前月开始创建分区
	if startDate.Year() < currentTime.Year()-5 {
		startDate = time.Date(currentTime.Year(), currentTime.Month(), 1, 0, 0, 0, 0, currentTime.Location())
	} else {
		// 从最新分区的下一个月开始
		startDate = startDate.AddDate(0, 1, 0)
	}

	// 计算结束日期（当前时间+monthsAhead个月）
	endDate := currentTime.AddDate(0, monthsAhead, 0)
	endDate = time.Date(endDate.Year(), endDate.Month(), 1, 0, 0, 0, 0, endDate.Location())

	// 如果没有需要创建的分区，直接返回
	if startDate.After(endDate) {
		logx.Infof("表 %s 的分区已经覆盖未来 %d 个月，无需创建新分区", c.tableName, monthsAhead)
		return nil
	}

	// 准备需要创建的分区
	partitionsToCreate := make(map[string]time.Time)

	// 从startDate到endDate，每月创建一个分区
	for d := startDate; !d.After(endDate); d = d.AddDate(0, 1, 0) {
		yearMonth := d.Format("200601") // 格式如 "202406"
		partitionName := fmt.Sprintf(c.partitionFormat, yearMonth)

		// 检查分区是否已存在
		exists := false
		for _, p := range existingPartitions {
			if p == partitionName {
				exists = true
				break
			}
		}

		if !exists {
			// 需要创建的分区
			partitionsToCreate[partitionName] = d
		}
	}

	// 如果没有需要创建的分区，直接返回
	if len(partitionsToCreate) == 0 {
		logx.Infof("表 %s 无需创建新分区", c.tableName)
		return nil
	}

	// 当表中有多个分区且其中一个是MAXVALUE分区时，才能删除MAXVALUE分区
	canRemoveMaxValuePartition := hasMaxValuePartition && len(existingPartitions) > 1

	// 如果表中只有MAXVALUE分区（p_future）
	if hasMaxValuePartition && len(existingPartitions) == 1 {
		logx.Info("表中只有MAXVALUE分区，使用REORGANIZE PARTITION重组分区")

		// 创建月度分区列表
		for partitionName, date := range partitionsToCreate {
			// 计算下一个月的第一天
			nextMonth := date.AddDate(0, 1, 0)
			firstDayNextMonth := time.Date(nextMonth.Year(), nextMonth.Month(), 1, 0, 0, 0, 0, nextMonth.Location())

			// 使用REORGANIZE重组p_future分区
			query := fmt.Sprintf(sqlReorgPartition, c.tableName, maxValuePartitionName, partitionName, firstDayNextMonth.Format(dateOnlyFormat), maxValuePartitionName)

			err := WithRetry(ctx, func() error {
				_, err := c.db.ExecCtx(ctx, query)
				return err
			}, WithMaxRetries(3), WithDelay(500*time.Millisecond))

			if err != nil {
				logErr := errcode.Wrap(errcode.ErrPartition,
					fmt.Errorf("重组表 %s 的分区失败：%w", c.tableName, err))
				logx.Error(logErr.Error())
				continue
			}

			// 创建一个月份的分区后，获取更新后的分区列表
			existingPartitions, err = c.getTablePartitions(ctx, c.tableName)
			if err != nil {
				logErr := errcode.Wrap(errcode.ErrPartition,
					fmt.Errorf("获取更新后的分区列表失败：%w", err))
				logx.Error(logErr.Error())
			}
		}

		return nil
	}

	// 如果存在MAXVALUE分区且可以安全删除它，需要先删除它
	if canRemoveMaxValuePartition {
		logx.Infof("发现MAXVALUE分区(%s)，在创建新分区前先移除它", maxValuePartitionName)
		err = c.dropPartition(ctx, c.tableName, maxValuePartitionName)
		if err != nil {
			return errcode.Wrap(errcode.ErrPartition, fmt.Errorf("移除MAXVALUE分区失败：%w", err))
		}
	}

	// 创建需要创建的分区 - 按照日期顺序排序创建
	// 先创建一个按日期排序的分区列表
	type partitionInfo struct {
		name string
		date time.Time
	}

	sortedPartitions := make([]partitionInfo, 0, len(partitionsToCreate))
	for name, date := range partitionsToCreate {
		sortedPartitions = append(sortedPartitions, partitionInfo{name: name, date: date})
	}

	// 按照日期升序排序
	sort.Slice(sortedPartitions, func(i, j int) bool {
		return sortedPartitions[i].date.Before(sortedPartitions[j].date)
	})

	// 按顺序创建分区
	for _, partInfo := range sortedPartitions {
		partitionName := partInfo.name
		date := partInfo.date

		// 计算下一个月的第一天
		nextMonth := date.AddDate(0, 1, 0)
		firstDayNextMonth := time.Date(nextMonth.Year(), nextMonth.Month(), 1, 0, 0, 0, 0, nextMonth.Location())

		// 生成分区范围
		startDateStr := date.Format("2006-01-02")
		endDateStr := firstDayNextMonth.Format("2006-01-02")

		// 创建分区
		err := c.createPartition(ctx, c.tableName, partitionName, startDateStr, endDateStr)
		if err != nil {
			logErr := errcode.Wrap(errcode.ErrPartition,
				fmt.Errorf("创建表 %s 的分区 %s 失败：%w", c.tableName, partitionName, err))
			logx.Error(logErr.Error())
			continue
		}
	}

	// 如果之前移除了MAXVALUE分区，需要重新创建它
	if canRemoveMaxValuePartition {
		logx.Info("重新创建MAXVALUE分区")
		query := fmt.Sprintf(sqlAddMaxPartition, c.tableName, maxValuePartitionName)
		err := WithRetry(ctx, func() error {
			_, err := c.db.ExecCtx(ctx, query)
			return err
		}, WithMaxRetries(3), WithDelay(500*time.Millisecond))

		if err != nil {
			return errcode.Wrap(errcode.ErrPartition, fmt.Errorf("重新创建MAXVALUE分区失败：%w", err))
		}
	}

	return nil
}

// getTablePartitions 获取表的分区列表
func (c *LogCleaner) getTablePartitions(ctx context.Context, tableName string) ([]string, error) {
	var partitions []string
	err := c.db.QueryRowsCtx(ctx, &partitions, sqlGetPartitions, tableName)
	if err != nil {
		if err == sql.ErrNoRows {
			return []string{}, nil // 返回空列表
		}
		return nil, errcode.Wrap(errcode.ErrDatabase, err)
	}

	return partitions, nil
}

// dropPartition 删除分区
func (c *LogCleaner) dropPartition(ctx context.Context, tableName, partitionName string) error {
	query := fmt.Sprintf(sqlDropPartition, tableName, partitionName)

	// 使用重试机制，防止偶尔失败
	err := WithRetry(ctx, func() error {
		_, err := c.db.ExecCtx(ctx, query)
		return err
	}, WithMaxRetries(3), WithDelay(500*time.Millisecond))

	if err != nil {
		return errcode.Wrap(errcode.ErrPartition, err)
	}

	return nil
}

// createPartition 创建分区
func (c *LogCleaner) createPartition(ctx context.Context, tableName, partitionName, startDate, endDate string) error {
	query := fmt.Sprintf(sqlAddPartition, tableName, partitionName, endDate)

	// 使用重试机制
	err := WithRetry(ctx, func() error {
		_, err := c.db.ExecCtx(ctx, query)
		return err
	}, WithMaxRetries(3), WithDelay(500*time.Millisecond))

	if err != nil {
		return errcode.Wrap(errcode.ErrPartition, err)
	}

	return nil
}

// isTablePartitioned 检查表是否支持分区
func (c *LogCleaner) isTablePartitioned(ctx context.Context, tableName string) (bool, error) {
	var count int
	err := c.db.QueryRowCtx(ctx, &count, sqlCheckPartitioned, tableName)
	if err != nil {
		return false, errcode.Wrap(errcode.ErrDatabase, err)
	}

	return count > 0, nil
}
