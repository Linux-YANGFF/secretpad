package utils

import (
	"context"
	"errors"
	"math"
	"math/rand"
	"time"

	"github.com/zeromicro/go-zero/core/logx"
)

// 重试默认参数常量
const (
	defaultMaxRetries   = 3                      // 默认最大重试次数
	defaultInitialDelay = 100 * time.Millisecond // 默认初始延迟
	defaultMaxDelay     = 2 * time.Second        // 默认最大延迟
	minJitterPercent    = 5                      // 最小抖动百分比
	maxJitterPercent    = 25                     // 最大抖动百分比
)

// RetryOption 重试选项函数类型
type RetryOption func(*retryOptions)

// retryOptions 重试选项结构体
type retryOptions struct {
	maxRetries  int              // 最大重试次数
	delay       time.Duration    // 初始延迟
	maxDelay    time.Duration    // 最大延迟
	shouldRetry func(error) bool // 重试条件函数
}

// WithMaxRetries 设置最大重试次数
func WithMaxRetries(maxRetries int) RetryOption {
	return func(o *retryOptions) {
		o.maxRetries = maxRetries
	}
}

// WithDelay 设置初始延迟时间
func WithDelay(delay time.Duration) RetryOption {
	return func(o *retryOptions) {
		o.delay = delay
	}
}

// WithMaxDelay 设置最大延迟时间
func WithMaxDelay(maxDelay time.Duration) RetryOption {
	return func(o *retryOptions) {
		o.maxDelay = maxDelay
	}
}

// WithShouldRetry 设置是否应该重试的函数
func WithShouldRetry(shouldRetry func(error) bool) RetryOption {
	return func(o *retryOptions) {
		o.shouldRetry = shouldRetry
	}
}

// WithRetry 执行带重试的操作
// 参数：
//
//	ctx: 上下文，可用于取消操作
//	fn: 要执行的操作函数
//	opts: 重试选项
//
// 返回值：
//
//	error: 重试后的最终错误或nil表示成功
func WithRetry(ctx context.Context, fn func() error, opts ...RetryOption) error {
	// 默认选项
	options := &retryOptions{
		maxRetries:  defaultMaxRetries,
		delay:       defaultInitialDelay,
		maxDelay:    defaultMaxDelay,
		shouldRetry: func(err error) bool { return err != nil },
	}

	// 应用自定义选项
	for _, opt := range opts {
		opt(options)
	}

	var lastErr error
	for attempt := 0; attempt <= options.maxRetries; attempt++ {
		// 首次尝试
		if attempt == 0 {
			// 执行函数
			if err := fn(); err == nil {
				return nil // 成功执行
			} else {
				lastErr = err

				// 检查是否应该重试
				if !options.shouldRetry(err) {
					logx.Errorf("不满足重试条件，停止重试: %v", err)
					return err
				}
			}
			continue
		}

		// 计算重试退避延迟
		delay := calculateBackoff(attempt-1, options.delay, options.maxDelay)

		// 添加5-25%的抖动
		jitter := float64(delay) * (minJitterPercent + (maxJitterPercent-minJitterPercent)*rand.Float64()) / 100.0
		delay = delay + time.Duration(jitter)

		// 记录重试信息
		logx.Infof("重试操作 (尝试 %d/%d) 将在 %v 后进行", attempt, options.maxRetries, delay)

		// 检查上下文是否已取消
		select {
		case <-ctx.Done():
			return errors.Join(ctx.Err(), lastErr)
		case <-time.After(delay):
			// 继续下一次尝试
		}

		// 执行重试
		if err := fn(); err == nil {
			return nil // 成功执行
		} else {
			lastErr = err

			// 检查是否应该继续重试
			if !options.shouldRetry(err) {
				logx.Errorf("不满足重试条件，停止重试: %v", err)
				return err
			}
		}
	}

	return lastErr
}

// calculateBackoff 计算指数退避延迟
// 使用指数退避策略: baseDelay * 2^attempt
func calculateBackoff(attempt int, baseDelay, maxDelay time.Duration) time.Duration {
	// 指数退避: baseDelay * 2^attempt
	delay := baseDelay * time.Duration(math.Pow(2, float64(attempt)))

	// 确保不超过最大延迟
	if delay > maxDelay {
		return maxDelay
	}

	return delay
}
