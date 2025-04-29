package rest

import (
	"log"
	"net/http"
	"sync"

	"github.com/zeromicro/go-zero/rest"
)

// Route 定义通用路由结构
type Route struct {
	Method  string
	Path    string
	Handler http.HandlerFunc
}

// ServerManager 用于统一管理所有服务和路由
type ServerManager struct {
	server *rest.Server
	conf   rest.RestConf
	routes []Route
	mu     sync.Mutex // 确保线程安全
}

// NewServerManager 创建新的 ServerManager 实例
func NewServerManager(host string, port int) *ServerManager {
	conf := rest.RestConf{
		Host: host,
		Port: port,
	}
	server := rest.MustNewServer(conf)
	return &ServerManager{
		server: server,
		conf:   conf,
		routes: []Route{},
	}
}

// AddRoute 添加路由
func (sm *ServerManager) AddRoute(method, path string, handler http.HandlerFunc) {
	sm.mu.Lock()
	defer sm.mu.Unlock()

	route := Route{
		Method:  method,
		Path:    path,
		Handler: handler,
	}
	sm.routes = append(sm.routes, route)
	sm.server.AddRoute(rest.Route{
		Method:  method,
		Path:    path,
		Handler: handler,
	})
	log.Printf("Added route: %s %s", method, path)
}

// AddDynamicRoute 添加动态路由
// method: HTTP 方法 ("GET", "POST", etc.)
// path: 路径，支持动态的表名和日期
// handlerFunc: 处理请求的函数
func (sm *ServerManager) AddDynamicRoute(method, path string, handlerFunc func(w http.ResponseWriter, r *http.Request)) {
	sm.mu.Lock()
	defer sm.mu.Unlock()

	// 动态路由，支持传递表名和日期
	sm.server.AddRoute(rest.Route{
		Method:  method,
		Path:    path,
		Handler: handlerFunc,
	})

	log.Printf("Added dynamic route: %s %s", method, path)
}

// RemoveRoute 移除路由（未来扩展，可根据实际需要实现）
func (sm *ServerManager) RemoveRoute(path string) {
	sm.mu.Lock()
	defer sm.mu.Unlock()

	// 动态路由移除逻辑
	for i, route := range sm.routes {
		if route.Path == path {
			sm.routes = append(sm.routes[:i], sm.routes[i+1:]...)
			break
		}
	}
	log.Printf("Removed route: %s", path)
}

// AddMiddleware 添加中间件
func (sm *ServerManager) AddMiddleware(middleware rest.Middleware) {
	sm.server.Use(middleware)
}

// Start 启动服务
func (sm *ServerManager) Start() {
	log.Printf("Starting server on %s:%d...", sm.conf.Host, sm.conf.Port)
	sm.server.Start()
}

// Stop 停止服务
func (sm *ServerManager) Stop() {
	sm.server.Stop()
}
