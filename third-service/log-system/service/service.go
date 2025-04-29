package service

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"math/rand"
	"sync"
	"sync/atomic"
	"time"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"

	"github.com/zeromicro/go-zero/core/logx"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
)

const (
	adminBatchSize = 100
	adminTimeout   = 5 * time.Second
	sysBatchSize   = 200
	sysTimeout     = 3 * time.Second
	maxWorkers     = 10
	defaultRetries = 3
)

type LogService struct {
	pb.UnimplementedLogServiceServer
	logModel   *model.LogModel
	workerPool chan struct{}
	retries    int
	isShutdown atomic.Bool
	wg         sync.WaitGroup
}

func NewLogService(logModel *model.LogModel) *LogService {
	return &LogService{
		logModel:   logModel,
		workerPool: make(chan struct{}, maxWorkers),
		retries:    defaultRetries,
	}
}

func (s *LogService) WriteAdminLog(ctx context.Context, req *pb.WriteAdminLogRequest) (*pb.WriteLogResponse, error) {
	if s.isShutdown.Load() {
		return nil, status.Error(codes.Unavailable, "service is shutting down")
	}
	if len(req.LogEntries) == 0 {
		return &pb.WriteLogResponse{Status: "success", Message: "No admin logs to write"}, nil
	}

	logsToWrite := make([]model.WriteAdminLogParams, len(req.LogEntries))
	for i, entry := range req.LogEntries {
		logsToWrite[i] = model.WriteAdminLogParams{
			Thread:        entry.Thread,
			Level:         entry.Level,
			Logger:        entry.Logger,
			Message:       entry.Message,
			UserId:        entry.UserId,
			OperationType: entry.OperationType,
			ResultStatus:  entry.ResultStatus,
			ClientIp:      entry.ClientIp,
			Module:        entry.Module,
			RequestPath:   entry.RequestPath,
			RequestParams: safeGetStringPtr(entry.RequestParams),
			ResponseData:  safeGetStringPtr(entry.ResponseData),
			SessionId:     safeGetStringPtr(entry.SessionId),
		}
	}

	err := s.executeWrite(ctx, func(execCtx context.Context) error {
		return s.logModel.BatchWriteAdminLogs(execCtx, logsToWrite)
	})

	if err != nil {
		logx.WithContext(ctx).Errorf("Failed to write admin logs: %v", err)
		return nil, status.Errorf(codes.Internal, "Failed to write admin logs: %v", err)
	}

	return &pb.WriteLogResponse{Status: "success", Message: "Admin logs written successfully"}, nil
}

func (s *LogService) WriteSysLog(ctx context.Context, req *pb.WriteSysLogRequest) (*pb.WriteLogResponse, error) {
	if s.isShutdown.Load() {
		return nil, status.Error(codes.Unavailable, "service is shutting down")
	}
	if len(req.LogEntries) == 0 {
		return &pb.WriteLogResponse{Status: "success", Message: "No system logs to write"}, nil
	}

	logsToWrite := make([]model.WriteSysLogParams, len(req.LogEntries))
	for i, entry := range req.LogEntries {
		logsToWrite[i] = model.WriteSysLogParams{
			Thread:        entry.Thread,
			Level:         entry.Level,
			Logger:        entry.Logger,
			Message:       entry.Message,
			UserId:        entry.UserId,
			EventType:     entry.EventType,
			ErrorCode:     entry.ErrorCode,
			ClientIp:      entry.ClientIp,
			RequestPath:   entry.RequestPath,
			StackTrace:    safeGetStringPtr(entry.StackTrace),
			ServiceName:   entry.ServiceName,
			HostInfo:      entry.HostInfo,
			TraceId:       safeGetStringPtr(entry.TraceId),
			ResourceUsage: safeGetStringPtr(entry.ResourceUsage),
		}
	}

	err := s.executeWrite(ctx, func(execCtx context.Context) error {
		return s.logModel.BatchWriteSysLogs(execCtx, logsToWrite)
	})

	if err != nil {
		logx.WithContext(ctx).Errorf("Failed to write system logs: %v", err)
		return nil, status.Errorf(codes.Internal, "Failed to write system logs: %v", err)
	}

	return &pb.WriteLogResponse{Status: "success", Message: "System logs written successfully"}, nil
}

func (s *LogService) executeWrite(ctx context.Context, writeFunc func(execCtx context.Context) error) error {
	if s.isShutdown.Load() {
		return status.Error(codes.Unavailable, "service is shutting down, refusing new write task")
	}

	select {
	case s.workerPool <- struct{}{}:
		s.wg.Add(1)
		defer func() {
			<-s.workerPool
			s.wg.Done()
		}()
	case <-ctx.Done():
		logx.WithContext(ctx).Errorf("Context cancelled or deadline exceeded before acquiring worker slot: %v", ctx.Err())
		return ctx.Err()
	}

	var err error
	for i := 0; i < s.retries; i++ {
		if s.isShutdown.Load() {
			logx.WithContext(ctx).Info("Service shut down during write retry loop")
			return status.Error(codes.Unavailable, "service shut down during write retry")
		}

		attemptCtx, cancel := context.WithTimeout(ctx, 10*time.Second)
		err = writeFunc(attemptCtx)
		cancel()

		if err == nil {
			return nil
		}

		if errors.Is(err, context.DeadlineExceeded) || errors.Is(err, context.Canceled) {
			logx.WithContext(ctx).Errorf("Write operation context error (attempt %d/%d): %v", i+1, s.retries, err)
		} else {
			logx.WithContext(ctx).Errorf("Write operation failed (attempt %d/%d): %v. Retrying...", i+1, s.retries, err)
		}

		if i < s.retries-1 {
			select {
			case <-time.After(time.Duration(1<<i)*500*time.Millisecond + time.Duration(rand.Intn(100))*time.Millisecond):
			case <-ctx.Done():
				logx.WithContext(ctx).Infof("Context cancelled during retry backoff: %v", ctx.Err())
				return ctx.Err()
			}
		}
	}

	logx.WithContext(ctx).Errorf("Failed to write logs after %d attempts: %v", s.retries, err)
	return fmt.Errorf("failed after %d attempts: %w", s.retries, err)
}

func (s *LogService) QueryAdminLogs(ctx context.Context, req *pb.QueryAdminLogsRequest) (*pb.QueryAdminLogsResponse, error) {
	params := model.QueryAdminLogParams{
		Level:         req.Level,
		Thread:        req.Thread,
		Logger:        req.Logger,
		Message:       req.Message,
		DateRange:     req.DateRange,
		Page:          int(req.Page),
		PageSize:      int(req.PageSize),
		UserId:        req.UserId,
		OperationType: req.OperationType,
		ResultStatus:  req.ResultStatus,
		ClientIp:      req.ClientIp,
		Module:        req.Module,
		RequestPath:   req.RequestPath,
		SessionId:     req.SessionId,
	}

	logs, totalCount, err := s.logModel.GetFilteredAdminLogsWithCount(ctx, params)
	if err != nil {
		logx.WithContext(ctx).Errorf("Failed to query admin logs: %v", err)
		return nil, status.Errorf(codes.Internal, "Failed to query admin logs: %v", err)
	}

	pbLogs := make([]*pb.AdminLogEntry, len(logs))
	for i, log := range logs {
		pbLogs[i] = &pb.AdminLogEntry{
			Id:            int32(log.Id),
			Timestamp:     formatTime(log.Timestamp),
			Thread:        log.Thread,
			Level:         log.Level,
			Logger:        log.Logger,
			Message:       log.Message,
			UserId:        log.UserId,
			OperationType: log.OperationType,
			ResultStatus:  log.ResultStatus,
			ClientIp:      log.ClientIp,
			Module:        log.Module,
			RequestPath:   log.RequestPath,
			RequestParams: sqlNullStringToString(log.RequestParams),
			ResponseData:  sqlNullStringToString(log.ResponseData),
			SessionId:     sqlNullStringToString(log.SessionId),
		}
	}

	return &pb.QueryAdminLogsResponse{
		Logs:       pbLogs,
		TotalCount: int32(totalCount),
	}, nil
}

func (s *LogService) QuerySysLogs(ctx context.Context, req *pb.QuerySysLogsRequest) (*pb.QuerySysLogsResponse, error) {
	params := model.QuerySysLogParams{
		Level:       req.Level,
		Thread:      req.Thread,
		Logger:      req.Logger,
		Message:     req.Message,
		DateRange:   req.DateRange,
		Page:        int(req.Page),
		PageSize:    int(req.PageSize),
		UserId:      req.UserId,
		EventType:   req.EventType,
		ErrorCode:   req.ErrorCode,
		ClientIp:    req.ClientIp,
		RequestPath: req.RequestPath,
		ServiceName: req.ServiceName,
		HostInfo:    req.HostInfo,
		TraceId:     req.TraceId,
	}

	logs, totalCount, err := s.logModel.GetFilteredSysLogsWithCount(ctx, params)
	if err != nil {
		logx.WithContext(ctx).Errorf("Failed to query system logs: %v", err)
		return nil, status.Errorf(codes.Internal, "Failed to query system logs: %v", err)
	}

	pbLogs := make([]*pb.SysLogEntry, len(logs))
	for i, log := range logs {
		pbLogs[i] = &pb.SysLogEntry{
			Id:            int32(log.Id),
			Timestamp:     formatTime(log.Timestamp),
			Thread:        log.Thread,
			Level:         log.Level,
			Logger:        log.Logger,
			Message:       log.Message,
			UserId:        log.UserId,
			EventType:     log.EventType,
			ErrorCode:     sqlNullStringToString(log.ErrorCode),
			ClientIp:      sqlNullStringToString(log.ClientIp),
			RequestPath:   sqlNullStringToString(log.RequestPath),
			StackTrace:    sqlNullStringToString(log.StackTrace),
			ServiceName:   sqlNullStringToString(log.ServiceName),
			HostInfo:      sqlNullStringToString(log.HostInfo),
			TraceId:       sqlNullStringToString(log.TraceId),
			ResourceUsage: sqlNullStringToString(log.ResourceUsage),
		}
	}

	return &pb.QuerySysLogsResponse{
		Logs:       pbLogs,
		TotalCount: int32(totalCount),
	}, nil
}

func formatTime(t time.Time) string {
	return t.Format(time.RFC3339Nano)
}

func sqlNullStringToString(ns sql.NullString) string {
	if ns.Valid {
		return ns.String
	}
	return ""
}

func safeGetStringPtr(s string) *string {
	if s == "" {
		return nil
	}
	return &s
}

func (s *LogService) WaitForShutdown() {
	logx.Info("Log service shutting down, waiting for ongoing write tasks to complete...")
	s.isShutdown.Store(true)

	waitChan := make(chan struct{})
	go func() {
		s.wg.Wait()
		close(waitChan)
	}()

	shutdownTimeout := 30 * time.Second
	timeout := time.NewTimer(shutdownTimeout)
	defer timeout.Stop()

	select {
	case <-waitChan:
		logx.Info("All log write tasks finished gracefully.")
	case <-timeout.C:
		logx.Error("Log service shutdown timeout after %s, some tasks might not have completed.", shutdownTimeout)
	}

	// 关闭 workerPool 是可选的，如果不再有 goroutine 向其发送或接收，关闭是安全的
	// 但如果在超时后仍有任务在运行（虽然理论上 wg.Wait 已返回），关闭可能导致 panic
	// 在正常完成 `wg.Wait` 后关闭通常是安全的
	// close(s.workerPool)
	// logx.Info("Worker pool closed.")
}
