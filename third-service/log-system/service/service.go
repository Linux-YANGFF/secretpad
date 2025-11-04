package service

import (
	"context"
	"fmt"
	"runtime"
	"sync"
	"sync/atomic"
	"time"

	"third-service/log-system/model"
	pb "third-service/log-system/proto/pb"
	"third-service/log-system/utils"
	"third-service/log-system/utils/errcode"

	"github.com/zeromicro/go-zero/core/logx"
	"google.golang.org/grpc/metadata"
)

// 服务配置常量
const (
	// 批处理配置
	adminBatchSize = 500             // 管理日志批处理大小
	adminTimeout   = 3 * time.Second // 管理日志超时时间
	sysBatchSize   = 500             // 系统日志批处理大小
	sysTimeout     = 2 * time.Second // 系统日志超时时间
	maxBatchBytes  = 5 * 1024 * 1024 // 5MB批量写入上限

	// 重试与并发
	defaultRetries  = 3  // 默认重试次数
	minWorkers      = 4  // 最小工作协程数
	maxWorkersLimit = 32 // 最大工作协程数上限
	workerMultiple  = 2  // CPU核心倍数

	// 性能监控相关
	metricsBatchSize      = 1000                   // 性能指标批次大小
	highLatencyThreshold  = 200 * time.Millisecond // 高延迟阈值
	metricsReportInterval = 10 * time.Minute       // 性能报告间隔

	defaultPageSize    = 20
	defaultPage        = 1
	defaultMaxPageSize = 1000
)

// LogService GRPC服务实现
type LogService struct {
	pb.UnimplementedLogServiceServer
	logModel     *model.LogModel
	adminLogChan chan *pb.AdminLog
	sysLogChan   chan *pb.SysLog
	maxWorkers   int
	isRunning    atomic.Bool
	waitGroup    sync.WaitGroup
	metrics      *serviceMetrics
}

// NewLogService 创建日志服务
func NewLogService(logModel *model.LogModel, maxWorkers int) *LogService {
	// 根据CPU核心数自动调整工作协程数
	if maxWorkers <= 0 {
		maxWorkers = runtime.NumCPU() * workerMultiple
		if maxWorkers < minWorkers {
			maxWorkers = minWorkers
		} else if maxWorkers > maxWorkersLimit {
			maxWorkers = maxWorkersLimit
		}
	}

	bufferSize := sysBatchSize * 3 // 设置缓冲区大小为批处理大小的3倍

	srv := &LogService{
		logModel:     logModel,
		adminLogChan: make(chan *pb.AdminLog, bufferSize),
		sysLogChan:   make(chan *pb.SysLog, bufferSize),
		maxWorkers:   maxWorkers,
		metrics: &serviceMetrics{
			sysLogLatencies:   make([]time.Duration, 0, metricsBatchSize),
			adminLogLatencies: make([]time.Duration, 0, metricsBatchSize),
			mutex:             &sync.Mutex{},
		},
	}

	srv.isRunning.Store(true)
	srv.startWorkers()

	// 启动定期性能指标报告
	go srv.reportMetrics()

	return srv
}

// 从上下文中获取语言设置
func getLanguageFromContext(ctx context.Context) errcode.Language {
	md, ok := metadata.FromIncomingContext(ctx)
	if !ok {
		return errcode.LangEN
	}

	values := md.Get("accept-language")
	if len(values) == 0 {
		return errcode.LangEN
	}

	switch values[0] {
	case string(errcode.LangZH):
		return errcode.LangZH
	default:
		return errcode.LangEN
	}
}

// startWorkers 启动工作协程处理日志
func (s *LogService) startWorkers() {
	for i := 0; i < s.maxWorkers; i++ {
		s.waitGroup.Add(1)
		go s.processSysLogs()
	}

	for i := 0; i < s.maxWorkers; i++ {
		s.waitGroup.Add(1)
		go s.processAdminLogs()
	}

	logx.Infof("已启动 %d 个系统日志处理协程和 %d 个管理日志处理协程", s.maxWorkers, s.maxWorkers)
}

// processSysLogs 处理系统日志的工作协程
func (s *LogService) processSysLogs() {
	defer s.waitGroup.Done()

	// 预分配一个固定大小的缓冲区，避免频繁重新分配
	buffer := make([]*pb.SysLog, 0, sysBatchSize)
	timeoutTimer := time.NewTimer(sysTimeout)
	defer timeoutTimer.Stop() // 确保在函数退出时停止定时器

	for s.isRunning.Load() || len(s.sysLogChan) > 0 {
		timeoutTimer.Reset(sysTimeout)

		select {
		case log, ok := <-s.sysLogChan:
			if !ok {
				if len(buffer) > 0 {
					s.flushSysLogs(buffer)
					// 清空切片，但保留底层数组以减少内存分配
					buffer = buffer[:0]
				}
				return
			}

			buffer = append(buffer, log)

			// 当缓冲区满或者估计大小超过限制时刷新
			if len(buffer) >= sysBatchSize || estimateLogSize(buffer) > maxBatchBytes {
				s.flushSysLogs(buffer)
				// 清空切片，但保留底层数组以减少内存分配
				buffer = buffer[:0]
			}

		case <-timeoutTimer.C:
			if len(buffer) > 0 {
				s.flushSysLogs(buffer)
				// 清空切片，但保留底层数组以减少内存分配
				buffer = buffer[:0]
			}
		}
	}

	// 确保在退出前刷新所有剩余日志
	if len(buffer) > 0 {
		s.flushSysLogs(buffer)
	}
}

func (s *LogService) processAdminLogs() {
	defer s.waitGroup.Done()

	// 预分配一个固定大小的缓冲区，避免频繁重新分配
	buffer := make([]*pb.AdminLog, 0, adminBatchSize)
	timeoutTimer := time.NewTimer(adminTimeout)
	defer timeoutTimer.Stop() // 确保在函数退出时停止定时器

	for s.isRunning.Load() || len(s.adminLogChan) > 0 {
		timeoutTimer.Reset(adminTimeout)

		select {
		case log, ok := <-s.adminLogChan:
			if !ok {
				if len(buffer) > 0 {
					s.flushAdminLogs(buffer)
					// 清空切片，但保留底层数组以减少内存分配
					buffer = buffer[:0]
				}
				return
			}

			buffer = append(buffer, log)

			if len(buffer) >= adminBatchSize || estimateAdminLogSize(buffer) > maxBatchBytes {
				s.flushAdminLogs(buffer)
				// 清空切片，但保留底层数组以减少内存分配
				buffer = buffer[:0]
			}

		case <-timeoutTimer.C:
			if len(buffer) > 0 {
				s.flushAdminLogs(buffer)
				// 清空切片，但保留底层数组以减少内存分配
				buffer = buffer[:0]
			}
		}
	}

	// 确保在退出前刷新所有剩余日志
	if len(buffer) > 0 {
		s.flushAdminLogs(buffer)
	}
}

func (s *LogService) flushSysLogs(logs []*pb.SysLog) {
	if len(logs) == 0 {
		return
	}

	startTime := time.Now()

	params := make([]model.WriteSysLogParams, len(logs))
	for i, log := range logs {
		params[i] = model.WriteSysLogParams{
			Thread:      log.Thread,
			Level:       log.Level,
			Logger:      log.Logger,
			Message:     log.Message,
			UserId:      log.UserId,
			EventType:   log.EventType,
			ErrorCode:   log.ErrorCode,
			ServiceName: log.ServiceName,
			ClientIp:    log.ClientIp,
			RequestPath: log.RequestPath,
			HostInfo:    log.HostInfo,
			TenantID:    log.TenantId,
		}

		if log.TraceId != "" {
			params[i].TraceId = &log.TraceId
		}
		if log.StackTrace != "" {
			params[i].StackTrace = &log.StackTrace
		}
		if log.ResourceUsage != "" {
			params[i].ResourceUsage = &log.ResourceUsage
		}
	}

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	// 获取租户ID（从context或使用默认值）
	tenantID := tenantFromContext(ctx)
	if tenantID == "" {
		tenantID = "default"
	}

	err := utils.WithRetry(ctx, func() error {
		return s.logModel.BatchWriteSysLogs(ctx, tenantID, params)
	}, utils.WithMaxRetries(3), utils.WithDelay(100*time.Millisecond))

	elapsed := time.Since(startTime)

	// 记录性能指标
	s.metrics.mutex.Lock()
	s.metrics.sysLogLatencies = append(s.metrics.sysLogLatencies, elapsed)
	s.metrics.sysLogBatches++
	if len(s.metrics.sysLogLatencies) >= metricsBatchSize {
		go s.calculateAndReportMetrics() // 达到一定数量时报告
	}
	s.metrics.mutex.Unlock()

	if err != nil {
		logx.Errorf("批量写入系统日志失败 (%d 条记录): %v, 耗时: %v", len(logs), err, elapsed)
	} else if elapsed > highLatencyThreshold {
		logx.Errorf("批量写入系统日志延迟较高 (%d 条记录), 耗时: %v", len(logs), elapsed)
	}
}

func (s *LogService) flushAdminLogs(logs []*pb.AdminLog) {
	if len(logs) == 0 {
		return
	}

	params := make([]model.WriteAdminLogParams, len(logs))
	for i, log := range logs {
		params[i] = model.WriteAdminLogParams{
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
			TenantID:      log.TenantId,
		}

		if log.RequestParams != "" {
			params[i].RequestParams = &log.RequestParams
		}
		if log.ResponseData != "" {
			params[i].ResponseData = &log.ResponseData
		}
		if log.SessionId != "" {
			params[i].SessionId = &log.SessionId
		}
	}

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	// 获取租户ID（从context或使用默认值）
	tenantID := tenantFromContext(ctx)
	if tenantID == "" {
		tenantID = "default"
	}

	err := utils.WithRetry(ctx, func() error {
		return s.logModel.BatchWriteAdminLogs(ctx, tenantID, params)
	}, utils.WithMaxRetries(3), utils.WithDelay(100*time.Millisecond))

	if err != nil {
		logx.Errorf("批量写入管理日志失败 (%d 条记录): %v", len(logs), err)
	}
}

// WriteSysLog 写入系统日志
func (s *LogService) WriteSysLog(ctx context.Context, req *pb.WriteSysLogRequest) (*pb.WriteSysLogResponse, error) {
	if req == nil || req.Log == nil {
		lang := getLanguageFromContext(ctx)
		errorMsg := "日志对象为空"
		return nil, errcode.WithMessage(errcode.ErrMissingParam, errorMsg).
			SetLanguage(lang).
			AddDetail("reason", errorMsg).
			ToGRPCError()
	}

	tenantID, err := resolveTenantID(ctx, req.Log.GetTenantId())
	if err != nil {
		return nil, err
	}
	req.Log.TenantId = tenantID

	if s.isRunning.Load() {
		select {
		case s.sysLogChan <- req.Log:
			return &pb.WriteSysLogResponse{Success: true}, nil
		case <-ctx.Done():
			lang := getLanguageFromContext(ctx)
			return nil, errcode.New(errcode.ErrTimeout).SetLanguage(lang).ToGRPCError()
		default:
			return s.writeSysLogSync(ctx, req.Log)
		}
	} else {
		return s.writeSysLogSync(ctx, req.Log)
	}
}

func (s *LogService) writeSysLogSync(ctx context.Context, log *pb.SysLog) (*pb.WriteSysLogResponse, error) {
	tenantID, err := resolveTenantID(ctx, log.GetTenantId())
	if err != nil {
		return nil, err
	}
	log.TenantId = tenantID
	params := model.WriteSysLogParams{
		Thread:      log.Thread,
		Level:       log.Level,
		Logger:      log.Logger,
		Message:     log.Message,
		UserId:      log.UserId,
		EventType:   log.EventType,
		ErrorCode:   log.ErrorCode,
		ServiceName: log.ServiceName,
		ClientIp:    log.ClientIp,
		RequestPath: log.RequestPath,
		HostInfo:    log.HostInfo,
		TenantID:    tenantID,
	}

	if log.TraceId != "" {
		params.TraceId = &log.TraceId
	}
	if log.StackTrace != "" {
		params.StackTrace = &log.StackTrace
	}
	if log.ResourceUsage != "" {
		params.ResourceUsage = &log.ResourceUsage
	}

	// 获取租户ID
	tenantID, err = resolveTenantID(ctx, log.TenantId)
	if err != nil {
		logx.Errorf("解析租户ID失败: %v", err)
		return &pb.WriteSysLogResponse{
			Success: false,
			Error:   "租户ID解析失败",
		}, err
	}

	err = utils.WithRetry(ctx, func() error {
		return s.logModel.BatchWriteSysLogs(ctx, tenantID, []model.WriteSysLogParams{params})
	}, utils.WithMaxRetries(defaultRetries))

	if err != nil {
		logx.Errorf("批量写入系统日志失败: %v", err)
		lang := getLanguageFromContext(ctx)
		// 创建详细的错误信息
		errDetails := map[string]string{
			"logger":         log.Logger,
			"event_type":     log.EventType,
			"service":        log.ServiceName,
			"original_error": err.Error(), // 添加原始错误信息
		}
		errInfo := errcode.New(errcode.ErrLogWrite).
			SetLanguage(lang).
			WithDetails(errDetails).
			WithError(err)
		return &pb.WriteSysLogResponse{Success: false, Error: errInfo.Error()}, nil
	}

	return &pb.WriteSysLogResponse{Success: true}, nil
}

// WriteAdminLog 写入管理日志
func (s *LogService) WriteAdminLog(ctx context.Context, req *pb.WriteAdminLogRequest) (*pb.WriteAdminLogResponse, error) {
	if req == nil || req.Log == nil {
		lang := getLanguageFromContext(ctx)
		errorMsg := "日志对象为空"
		return nil, errcode.WithMessage(errcode.ErrMissingParam, errorMsg).
			SetLanguage(lang).
			AddDetail("reason", errorMsg).
			ToGRPCError()
	}

	tenantID, err := resolveTenantID(ctx, req.Log.GetTenantId())
	if err != nil {
		return nil, err
	}
	req.Log.TenantId = tenantID

	if s.isRunning.Load() {
		select {
		case s.adminLogChan <- req.Log:
			return &pb.WriteAdminLogResponse{Success: true}, nil
		case <-ctx.Done():
			lang := getLanguageFromContext(ctx)
			return nil, errcode.New(errcode.ErrTimeout).SetLanguage(lang).ToGRPCError()
		default:
			return s.writeAdminLogSync(ctx, req.Log)
		}
	} else {
		return s.writeAdminLogSync(ctx, req.Log)
	}
}

func (s *LogService) writeAdminLogSync(ctx context.Context, log *pb.AdminLog) (*pb.WriteAdminLogResponse, error) {
	tenantID, err := resolveTenantID(ctx, log.GetTenantId())
	if err != nil {
		return nil, err
	}
	log.TenantId = tenantID
	params := model.WriteAdminLogParams{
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
		TenantID:      tenantID,
	}

	if log.RequestParams != "" {
		params.RequestParams = &log.RequestParams
	}
	if log.ResponseData != "" {
		params.ResponseData = &log.ResponseData
	}
	if log.SessionId != "" {
		params.SessionId = &log.SessionId
	}

	// 获取租户ID
	tenantID, err = resolveTenantID(ctx, log.TenantId)
	if err != nil {
		logx.Errorf("解析租户ID失败: %v", err)
		return &pb.WriteAdminLogResponse{
			Success: false,
			Error:   "租户ID解析失败",
		}, err
	}

	err = utils.WithRetry(ctx, func() error {
		return s.logModel.BatchWriteAdminLogs(ctx, tenantID, []model.WriteAdminLogParams{params})
	}, utils.WithMaxRetries(defaultRetries))

	if err != nil {
		logx.Errorf("批量写入管理日志失败: %v", err)
		lang := getLanguageFromContext(ctx)
		errInfo := errcode.New(errcode.ErrLogWrite).
			SetLanguage(lang).
			AddDetail("operation", log.OperationType).
			AddDetail("module", log.Module).
			AddDetail("original_error", err.Error()). // 添加原始错误信息
			WithError(err)

		return &pb.WriteAdminLogResponse{Success: false, Error: errInfo.Error()}, nil
	}

	return &pb.WriteAdminLogResponse{Success: true}, nil
}

// QuerySysLogs 查询系统日志
func (s *LogService) QuerySysLogs(ctx context.Context, req *pb.QuerySysLogsRequest) (*pb.QuerySysLogsResponse, error) {
	if req == nil {
		lang := getLanguageFromContext(ctx)
		return nil, errcode.New(errcode.ErrInvalidParam).SetLanguage(lang).ToGRPCError()
	}

	tenantID, err := resolveTenantID(ctx, req.GetTenantId())
	if err != nil {
		return nil, err
	}
	req.TenantId = tenantID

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
		TenantID:    tenantID,
	}

	if params.Page <= 0 {
		params.Page = defaultPage
	}
	if params.PageSize <= 0 {
		params.PageSize = defaultPageSize
	} else if params.PageSize > defaultMaxPageSize {
		params.PageSize = defaultMaxPageSize
	}

	// 获取租户ID
	tenantID, tenantErr := resolveTenantID(ctx, req.TenantId)
	if tenantErr != nil {
		logx.Errorf("解析租户ID失败: %v", tenantErr)
		return &pb.QuerySysLogsResponse{
			Logs:  []*pb.SysLog{},
			Total: 0,
		}, tenantErr
	}

	logs, total, err := s.logModel.GetFilteredSysLogsWithCount(ctx, tenantID, params)
	if err != nil {
		logx.Errorf("查询系统日志失败: %v", err)
		lang := getLanguageFromContext(ctx)

		// 生成包含原始错误信息的错误消息
		errorMsg := fmt.Sprintf("Failed to query logs: %s", err.Error())

		errDetails := map[string]string{
			"date_range":     req.DateRange,
			"original_error": err.Error(),
		}

		// 使用WithMessage直接替换错误消息
		errInfo := errcode.WithMessage(errcode.ErrLogQuery, errorMsg).
			SetLanguage(lang).
			WithDetails(errDetails).
			WithError(err)

		return nil, errInfo.ToGRPCError()
	}

	response := &pb.QuerySysLogsResponse{
		Total: int64(total),
		Logs:  make([]*pb.SysLog, 0, len(logs)),
	}

	for _, log := range logs {
		sysLog := &pb.SysLog{
			Id:        log.Id, // 设置日志ID
			Thread:    log.Thread,
			Level:     log.Level,
			Logger:    log.Logger,
			Message:   log.Message,
			UserId:    log.UserId,
			EventType: log.EventType,
			Timestamp: log.LogTime.UnixMilli(),
		}

		if log.ErrorCode.Valid {
			sysLog.ErrorCode = log.ErrorCode.String
		}
		if log.ServiceName.Valid {
			sysLog.ServiceName = log.ServiceName.String
		}
		if log.TraceId.Valid {
			sysLog.TraceId = log.TraceId.String
		}
		if log.ClientIp.Valid {
			sysLog.ClientIp = log.ClientIp.String
		}
		if log.RequestPath.Valid {
			sysLog.RequestPath = log.RequestPath.String
		}
		if log.StackTrace.Valid {
			sysLog.StackTrace = log.StackTrace.String
		}
		if log.HostInfo.Valid {
			sysLog.HostInfo = log.HostInfo.String
		}
		if log.ResourceUsage.Valid {
			sysLog.ResourceUsage = log.ResourceUsage.String
		}
		sysLog.TenantId = log.TenantId

		response.Logs = append(response.Logs, sysLog)
	}

	return response, nil
}

// QueryAdminLogs 查询管理日志
func (s *LogService) QueryAdminLogs(ctx context.Context, req *pb.QueryAdminLogsRequest) (*pb.QueryAdminLogsResponse, error) {
	if req == nil {
		lang := getLanguageFromContext(ctx)
		return nil, errcode.New(errcode.ErrInvalidParam).SetLanguage(lang).ToGRPCError()
	}

	tenantID, err := resolveTenantID(ctx, req.GetTenantId())
	if err != nil {
		return nil, err
	}
	req.TenantId = tenantID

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
		TenantID:      tenantID,
	}

	if params.Page <= 0 {
		params.Page = 1
	}
	if params.PageSize <= 0 {
		params.PageSize = 20
	} else if params.PageSize > 1000 {
		params.PageSize = 1000
	}

	// 获取租户ID
	tenantID, tenantErr := resolveTenantID(ctx, req.TenantId)
	if tenantErr != nil {
		logx.Errorf("解析租户ID失败: %v", tenantErr)
		return &pb.QueryAdminLogsResponse{
			Logs:  []*pb.AdminLog{},
			Total: 0,
		}, tenantErr
	}

	logs, total, err := s.logModel.GetFilteredAdminLogsWithCount(ctx, tenantID, params)
	if err != nil {
		logx.Errorf("查询管理日志失败: %v", err)
		lang := getLanguageFromContext(ctx)

		// 生成包含原始错误信息的错误消息
		errorMsg := fmt.Sprintf("Failed to query logs: %s", err.Error())

		errDetails := map[string]string{
			"module":         params.Module,
			"date_range":     params.DateRange,
			"original_error": err.Error(),
		}

		// 使用WithMessage直接替换错误消息
		errInfo := errcode.WithMessage(errcode.ErrLogQuery, errorMsg).
			SetLanguage(lang).
			WithDetails(errDetails).
			WithError(err)

		return nil, errInfo.ToGRPCError()
	}

	response := &pb.QueryAdminLogsResponse{
		Total: int64(total),
		Logs:  make([]*pb.AdminLog, 0, len(logs)),
	}

	for _, log := range logs {
		adminLog := &pb.AdminLog{
			Id:            log.Id, // 设置日志ID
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
			Timestamp:     log.LogTime.UnixMilli(),
		}

		if log.RequestParams.Valid {
			adminLog.RequestParams = log.RequestParams.String
		}
		if log.ResponseData.Valid {
			adminLog.ResponseData = log.ResponseData.String
		}
		if log.SessionId.Valid {
			adminLog.SessionId = log.SessionId.String
		}
		adminLog.TenantId = log.TenantId

		response.Logs = append(response.Logs, adminLog)
	}

	return response, nil
}

// GracefulStop 优雅停止日志服务
func (s *LogService) GracefulStop() {
	logx.Info("正在停止日志服务...")

	s.isRunning.Store(false)

	// 设置超时上下文，防止无限等待
	shutdownCtx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	doneCh := make(chan struct{})
	go func() {
		s.waitGroup.Wait()
		close(doneCh)
	}()

	// 等待所有工作协程完成或超时
	select {
	case <-doneCh:
		logx.Info("所有日志写入任务已完成")
	case <-shutdownCtx.Done():
		logx.Errorf("等待日志写入任务完成超时，强制退出")
	}

	// 关闭通道，防止资源泄漏
	close(s.sysLogChan)
	close(s.adminLogChan)

	logx.Info("日志服务已停止")
}

func estimateLogSize(logs []*pb.SysLog) int {
	size := 0
	for _, log := range logs {
		size += len(log.Thread) + len(log.Level) + len(log.Logger) +
			len(log.Message) + len(log.UserId) + len(log.EventType) +
			len(log.ErrorCode) + len(log.ServiceName) + len(log.TraceId) +
			len(log.ClientIp) + len(log.RequestPath) + len(log.StackTrace) +
			len(log.HostInfo) + len(log.ResourceUsage) + 100
	}
	return size
}

func estimateAdminLogSize(logs []*pb.AdminLog) int {
	size := 0
	for _, log := range logs {
		size += len(log.Thread) + len(log.Level) + len(log.Logger) +
			len(log.Message) + len(log.UserId) + len(log.OperationType) +
			len(log.ResultStatus) + len(log.ClientIp) + len(log.Module) +
			len(log.RequestPath) + len(log.RequestParams) +
			len(log.ResponseData) + len(log.SessionId) + 100
	}
	return size
}

// 添加性能指标结构
type serviceMetrics struct {
	sysLogLatencies   []time.Duration
	adminLogLatencies []time.Duration
	sysLogBatches     int64
	adminLogBatches   int64
	mutex             *sync.Mutex
}

// 报告性能指标
func (s *LogService) reportMetrics() {
	ticker := time.NewTicker(metricsReportInterval)
	defer ticker.Stop()

	for s.isRunning.Load() {
		select {
		case <-ticker.C:
			s.calculateAndReportMetrics()
		}
	}
}

// 计算并报告性能指标
func (s *LogService) calculateAndReportMetrics() {
	s.metrics.mutex.Lock()
	defer s.metrics.mutex.Unlock()

	// 只有在有数据时才计算
	if len(s.metrics.sysLogLatencies) > 0 {
		var total time.Duration
		var max time.Duration
		highLatencyCount := 0

		for _, lat := range s.metrics.sysLogLatencies {
			total += lat
			if lat > max {
				max = lat
			}
			if lat > highLatencyThreshold {
				highLatencyCount++
			}
		}

		batchCount := s.metrics.sysLogBatches
		avg := total / time.Duration(len(s.metrics.sysLogLatencies))
		logx.Infof("系统日志性能指标 - 批次数: %d, 平均延迟: %v, 最大延迟: %v, 高延迟批次: %d (>%v)",
			batchCount, avg, max, highLatencyCount, highLatencyThreshold)

		// 重置指标集合和计数器 - 关键修复：定期重置而不是只清空切片
		s.metrics.sysLogLatencies = make([]time.Duration, 0, metricsBatchSize)
		s.metrics.sysLogBatches = 0
	}

	if len(s.metrics.adminLogLatencies) > 0 {
		var total time.Duration
		var max time.Duration
		highLatencyCount := 0

		for _, lat := range s.metrics.adminLogLatencies {
			total += lat
			if lat > max {
				max = lat
			}
			if lat > highLatencyThreshold {
				highLatencyCount++
			}
		}

		batchCount := s.metrics.adminLogBatches
		avg := total / time.Duration(len(s.metrics.adminLogLatencies))
		logx.Infof("管理日志性能指标 - 批次数: %d, 平均延迟: %v, 最大延迟: %v, 高延迟批次: %d (>%v)",
			batchCount, avg, max, highLatencyCount, highLatencyThreshold)

		// 重置指标集合和计数器 - 关键修复：定期重置而不是只清空切片
		s.metrics.adminLogLatencies = make([]time.Duration, 0, metricsBatchSize)
		s.metrics.adminLogBatches = 0
	}
}
