package response

// 通用返回结构
type ApiResponse struct {
	Data   interface{} `json:"data"` // 动态的 data 字段，可以是任何类型
	Status struct {
		Code int    `json:"code"`
		Msg  string `json:"msg"`
	} `json:"status"`
}

// 成功返回数据的函数
func SuccessResponse(data interface{}) ApiResponse {
	return ApiResponse{
		Data: data,
		Status: struct {
			Code int    `json:"code"`
			Msg  string `json:"msg"`
		}{
			Code: 0,
			Msg:  "success",
		},
	}
}

// 错误返回数据的函数
func ErrorResponse(code int, msg string) ApiResponse {
	return ApiResponse{
		Data: nil,
		Status: struct {
			Code int    `json:"code"`
			Msg  string `json:"msg"`
		}{
			Code: code,
			Msg:  msg,
		},
	}
}
