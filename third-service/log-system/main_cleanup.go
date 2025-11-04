package main

import (
	"context"
	"fmt"
	"time"

	"third-service/log-system/utils"

	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/core/stores/sqlx"
)

// startLogCleanup 启动日志清理服务
func startLogCleanup(dbConn sqlx.SqlConn) {
	// 获取配置
	syslogRetentionDays := getIntEnv("LOG_SYSTEM_SYSLOG_RETENTION_DAYS", 90)       // 系统日志保留90天
	adminlogRetentionDays := getIntEnv("LOG_SYSTEM_ADMINLOG_RETENTION_DAYS", 180)  // 管理日志保留180天
	cleanupInterval := getDurationEnv("LOG_SYSTEM_CLEANUP_INTERVAL", 24*time.Hour) // 默认每天清理一次

	// 获取首次清理的延迟时间（默认在凌晨2点执行）
	firstCleanupDelay := calculateFirstCleanupDelay()

	logx.Infof("日志清理服务配置:")
	logx.Infof("  系统日志保留期: %d 天", syslogRetentionDays)
	logx.Infof("  管理日志保留期: %d 天", adminlogRetentionDays)
	logx.Infof("  清理间隔: %v", cleanupInterval)
	logx.Infof("  首次清理延迟: %v (将在 %s 执行)",
		firstCleanupDelay,
		time.Now().Add(firstCleanupDelay).Format("2006-01-02 15:04:05"))

	// 创建系统日志清理器
	syslogCleaner := utils.NewLogCleaner(dbConn, "syslog", syslogRetentionDays)

	// 创建管理日志清理器
	adminlogCleaner := utils.NewLogCleaner(dbConn, "adminlog", adminlogRetentionDays)

	// 启动清理服务
	ctx := context.Background()

	// 在后台goroutine中启动清理服务
	go func() {
		// 等待到首次清理时间
		logx.Infof("等待首次清理时间...")
		time.Sleep(firstCleanupDelay)

		// 启动系统日志清理
		logx.Info("启动系统日志自动清理服务")
		syslogCleaner.StartAutoCleanup(ctx, cleanupInterval)
	}()

	go func() {
		// 等待到首次清理时间
		time.Sleep(firstCleanupDelay)

		// 启动管理日志清理
		logx.Info("启动管理日志自动清理服务")
		adminlogCleaner.StartAutoCleanup(ctx, cleanupInterval)
	}()

	logx.Info("日志清理服务已启动")
}

// calculateFirstCleanupDelay 计算首次清理的延迟时间
// 默认在每天凌晨2点执行清理
func calculateFirstCleanupDelay() time.Duration {
	now := time.Now()

	// 获取配置的清理时间（小时）
	cleanupHour := getIntEnv("LOG_SYSTEM_CLEANUP_HOUR", 2) // 默认凌晨2点

	// 计算下一个清理时间点
	nextCleanup := time.Date(now.Year(), now.Month(), now.Day(), cleanupHour, 0, 0, 0, now.Location())

	// 如果今天的清理时间已经过了，则安排到明天
	if nextCleanup.Before(now) {
		nextCleanup = nextCleanup.Add(24 * time.Hour)
	}

	delay := nextCleanup.Sub(now)
	return delay
}

// getIntEnv 获取整数型环境变量
func getIntEnv(key string, defaultValue int) int {
	value := getEnv(key, "")
	if value == "" {
		return defaultValue
	}

	var intValue int
	if _, err := fmt.Sscanf(value, "%d", &intValue); err != nil {
		logx.Infof("无法解析环境变量 %s 的值: %s, 使用默认值: %d", key, value, defaultValue)
		return defaultValue
	}

	return intValue
}


