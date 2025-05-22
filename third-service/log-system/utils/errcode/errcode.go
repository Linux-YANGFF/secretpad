package errcode

import (
	"context"
	"encoding/json"
	"fmt"
	"sync"

	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/metadata"
	"google.golang.org/grpc/status"
)

// Language 语言类型
type Language string

const (
	// 支持的语言
	LangEN Language = "en"
	LangZH Language = "zh"
)

var (
	// 默认语言
	defaultLang = LangEN
	// 语言设置全局锁
	langMutex sync.RWMutex
)

// 错误码格式: 【服务】【模块】【具体错误】
// 100      - 系统通用错误 (100xxx)
// 200      - 参数相关错误 (200xxx)
// 300      - 数据库相关错误 (300xxx)
// 400      - 日志读写错误 (400xxx)
// 500      - 文件系统错误 (500xxx)
// 600      - 网络相关错误 (600xxx)

// 系统通用错误 (100xxx)
const (
	ErrSystem         = 100001 // 系统内部错误
	ErrServiceUnavail = 100002 // 服务不可用
	ErrTimeout        = 100003 // 服务超时
	ErrUnknown        = 100999 // 未知错误
)

// 参数相关错误 (200xxx)
const (
	ErrInvalidParam   = 200001 // 无效参数
	ErrMissingParam   = 200002 // 缺少参数
	ErrInvalidRequest = 200003 // 无效请求
)

// 数据库相关错误 (300xxx)
const (
	ErrDatabase        = 300001 // 数据库操作失败
	ErrNoRecords       = 300002 // 记录不存在
	ErrDuplicateRecord = 300003 // 记录已存在
	ErrDatabaseConnect = 300004 // 数据库连接失败
	ErrTransaction     = 300005 // 事务操作失败
	ErrPartition       = 300006 // 分区操作失败
)

// 日志系统错误 (400xxx)
const (
	ErrLogWrite        = 400001 // 写入日志失败
	ErrLogQuery        = 400002 // 查询日志失败
	ErrLogBatchProcess = 400003 // 批量处理日志失败
	ErrLogPartition    = 400004 // 日志分区操作失败
	ErrLogRetention    = 400005 // 日志保留策略错误
	ErrLogExport       = 400006 // 日志导出失败
)

// 服务错误映射到GRPC状态码
var codeToStatus = map[int]codes.Code{
	// 系统通用错误
	ErrSystem:         codes.Internal,
	ErrServiceUnavail: codes.Unavailable,
	ErrTimeout:        codes.DeadlineExceeded,
	ErrUnknown:        codes.Unknown,

	// 参数相关错误
	ErrInvalidParam:   codes.InvalidArgument,
	ErrMissingParam:   codes.InvalidArgument,
	ErrInvalidRequest: codes.InvalidArgument,

	// 数据库相关错误
	ErrDatabase:        codes.Internal,
	ErrNoRecords:       codes.NotFound,
	ErrDuplicateRecord: codes.AlreadyExists,
	ErrDatabaseConnect: codes.Unavailable,
	ErrTransaction:     codes.Aborted,
	ErrPartition:       codes.Internal,

	// 日志系统错误
	ErrLogWrite:        codes.Internal,
	ErrLogQuery:        codes.Internal,
	ErrLogBatchProcess: codes.Internal,
	ErrLogPartition:    codes.Internal,
	ErrLogRetention:    codes.Internal,
	ErrLogExport:       codes.Internal,
}

// 错误码消息 - 英文
var codeToMessageEN = map[int]string{
	// 系统通用错误
	ErrSystem:         "Internal system error",
	ErrServiceUnavail: "Service unavailable",
	ErrTimeout:        "Service timeout",
	ErrUnknown:        "Unknown error",

	// 参数相关错误
	ErrInvalidParam:   "Invalid parameters",
	ErrMissingParam:   "Missing parameters",
	ErrInvalidRequest: "Invalid request",

	// 数据库相关错误
	ErrDatabase:        "Database operation failed",
	ErrNoRecords:       "Records not found",
	ErrDuplicateRecord: "Record already exists",
	ErrDatabaseConnect: "Failed to connect to database",
	ErrTransaction:     "Transaction operation failed",
	ErrPartition:       "Partition operation failed",

	// 日志系统错误
	ErrLogWrite:        "Failed to write log",
	ErrLogQuery:        "Failed to query logs",
	ErrLogBatchProcess: "Failed to process log batch",
	ErrLogPartition:    "Log partition operation failed",
	ErrLogRetention:    "Log retention policy error",
	ErrLogExport:       "Failed to export logs",
}

// 错误码消息 - 中文
var codeToMessageZH = map[int]string{
	// 系统通用错误
	ErrSystem:         "系统内部错误",
	ErrServiceUnavail: "服务不可用",
	ErrTimeout:        "服务超时",
	ErrUnknown:        "未知错误",

	// 参数相关错误
	ErrInvalidParam:   "无效参数",
	ErrMissingParam:   "缺少参数",
	ErrInvalidRequest: "无效请求",

	// 数据库相关错误
	ErrDatabase:        "数据库操作失败",
	ErrNoRecords:       "记录不存在",
	ErrDuplicateRecord: "记录已存在",
	ErrDatabaseConnect: "数据库连接失败",
	ErrTransaction:     "事务操作失败",
	ErrPartition:       "分区操作失败",

	// 日志系统错误
	ErrLogWrite:        "写入日志失败",
	ErrLogQuery:        "查询日志失败",
	ErrLogBatchProcess: "批量处理日志失败",
	ErrLogPartition:    "日志分区操作失败",
	ErrLogRetention:    "日志保留策略错误",
	ErrLogExport:       "日志导出失败",
}

// Error 错误结构体
type Error struct {
	Code        int               `json:"code"`    // 错误码
	Message     string            `json:"message"` // 错误消息
	Details     map[string]string `json:"details"` // 详细错误信息
	InternalErr error             `json:"-"`       // 内部错误，不序列化
	lang        Language          // 错误语言
}

// Error 实现error接口
func (e *Error) Error() string {
	if e.Details != nil && len(e.Details) > 0 {
		detailsJSON, _ := json.Marshal(e.Details)
		return fmt.Sprintf("error code: %d, message: %s, details: %s", e.Code, e.Message, detailsJSON)
	}
	return fmt.Sprintf("error code: %d, message: %s", e.Code, e.Message)
}

// SetLanguage 设置错误消息语言
func (e *Error) SetLanguage(lang Language) *Error {
	e.lang = lang
	e.translateMessage()
	return e
}

// translateMessage 根据语言翻译错误消息
func (e *Error) translateMessage() {
	var msg string
	switch e.lang {
	case LangZH:
		msg = codeToMessageZH[e.Code]
	default:
		msg = codeToMessageEN[e.Code]
	}

	if msg != "" {
		e.Message = msg
	}
}

// WithDetails 添加错误详情
func (e *Error) WithDetails(details map[string]string) *Error {
	if e.Details == nil {
		e.Details = make(map[string]string)
	}

	for k, v := range details {
		e.Details[k] = v
	}
	return e
}

// AddDetail 添加单个错误详情
func (e *Error) AddDetail(key, value string) *Error {
	if e.Details == nil {
		e.Details = make(map[string]string)
	}
	e.Details[key] = value
	return e
}

// WithError 设置内部错误
func (e *Error) WithError(err error) *Error {
	e.InternalErr = err
	return e
}

// ToGRPCStatus 转换为GRPC状态
func (e *Error) ToGRPCStatus() *status.Status {
	// 获取状态码，默认为Unknown
	code := codeToStatus[e.Code]
	if code == 0 {
		code = codes.Unknown
	}

	// 创建gRPC状态
	st := status.New(code, e.Message)

	// 如果有详情，添加到状态的详情中
	if e.Details != nil && len(e.Details) > 0 {
		detailsJSON, _ := json.Marshal(e.Details)
		detailsStr := string(detailsJSON)

		// 添加状态详情
		st, _ = st.WithDetails(&ErrorDetail{
			Code:    int32(e.Code),
			Message: e.Message,
			Details: detailsStr,
		})
	}

	return st
}

// ToGRPCError 转换为GRPC错误
func (e *Error) ToGRPCError() error {
	return e.ToGRPCStatus().Err()
}

// ErrorDetail 用于gRPC状态详情
type ErrorDetail struct {
	Code    int32  `json:"code"`
	Message string `json:"message"`
	Details string `json:"details,omitempty"`
}

// ProtoMessage 实现proto.Message接口
func (d *ErrorDetail) Reset()         {}
func (d *ErrorDetail) String() string { return fmt.Sprintf("{Code:%d, Message:%s}", d.Code, d.Message) }
func (d *ErrorDetail) ProtoMessage()  {}

// SetDefaultLanguage 设置全局默认语言
func SetDefaultLanguage(lang Language) {
	langMutex.Lock()
	defer langMutex.Unlock()
	defaultLang = lang
}

// GetDefaultLanguage 获取全局默认语言
func GetDefaultLanguage() Language {
	langMutex.RLock()
	defer langMutex.RUnlock()
	return defaultLang
}

// New 创建新的错误
func New(code int) *Error {
	lang := GetDefaultLanguage()

	err := &Error{
		Code: code,
		lang: lang,
	}

	err.translateMessage()
	return err
}

// WithMessage 带自定义消息的错误
func WithMessage(code int, message string) *Error {
	return &Error{
		Code:    code,
		Message: message,
		lang:    GetDefaultLanguage(),
	}
}

// Wrap 包装错误，添加额外信息
func Wrap(code int, err error) *Error {
	lang := GetDefaultLanguage()
	var msg string

	switch lang {
	case LangZH:
		msg = codeToMessageZH[code]
	default:
		msg = codeToMessageEN[code]
	}

	if err != nil {
		msg = fmt.Sprintf("%s: %s", msg, err.Error())
	}

	return &Error{
		Code:        code,
		Message:     msg,
		InternalErr: err,
		lang:        lang,
	}
}

// FromGRPCError 从gRPC错误转换为自定义错误
func FromGRPCError(err error) *Error {
	if err == nil {
		return nil
	}

	// 获取gRPC状态
	st, ok := status.FromError(err)
	if !ok {
		return &Error{
			Code:    ErrUnknown,
			Message: err.Error(),
			lang:    GetDefaultLanguage(),
		}
	}

	// 尝试从状态详情解析自定义错误
	for _, detail := range st.Details() {
		if d, ok := detail.(*ErrorDetail); ok {
			// 恢复错误详情
			var details map[string]string
			if d.Details != "" {
				_ = json.Unmarshal([]byte(d.Details), &details)
			}

			return &Error{
				Code:    int(d.Code),
				Message: d.Message,
				Details: details,
				lang:    GetDefaultLanguage(),
			}
		}
	}

	// 无法获取自定义错误详情，返回基于gRPC状态的错误
	code := ErrUnknown
	for c, s := range codeToStatus {
		if s == st.Code() {
			code = c
			break
		}
	}

	return &Error{
		Code:    code,
		Message: st.Message(),
		lang:    GetDefaultLanguage(),
	}
}

// FromContext 从上下文中获取语言设置并创建错误
func FromContext(ctx context.Context, code int) *Error {
	lang := languageFromContext(ctx)
	err := &Error{
		Code: code,
		lang: lang,
	}
	err.translateMessage()
	return err
}

// 从上下文中获取语言设置
func languageFromContext(ctx context.Context) Language {
	md, ok := metadata.FromIncomingContext(ctx)
	if !ok {
		return GetDefaultLanguage()
	}

	values := md.Get("accept-language")
	if len(values) == 0 {
		return GetDefaultLanguage()
	}

	switch values[0] {
	case string(LangZH):
		return LangZH
	case string(LangEN):
		return LangEN
	default:
		return GetDefaultLanguage()
	}
}

// SetLanguageToContext 向上下文中设置语言
func SetLanguageToContext(ctx context.Context, lang Language) context.Context {
	return metadata.AppendToOutgoingContext(ctx, "accept-language", string(lang))
}
