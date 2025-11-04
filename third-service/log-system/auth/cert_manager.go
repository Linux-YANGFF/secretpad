package auth

import (
	"crypto/tls"
	"crypto/x509"
	"encoding/pem"
	"fmt"
	"os"
	"path/filepath"
	"sync"
	"time"

	"github.com/zeromicro/go-zero/core/logx"
)

// CertManager 证书管理器
type CertManager struct {
	// CA证书池
	caPool *x509.CertPool

	// 租户证书映射 (tenant_id -> certificate)
	tenantCerts map[string]*x509.Certificate

	// 证书目录路径
	certDir string

	// 自动刷新间隔
	refreshInterval time.Duration

	mu sync.RWMutex

	// 停止信号
	stopCh chan struct{}
}

// CertManagerConfig 证书管理器配置
type CertManagerConfig struct {
	// CA证书文件路径
	CACertFile string

	// 租户证书目录
	TenantCertsDir string

	// 自动刷新间隔（0表示不自动刷新）
	RefreshInterval time.Duration
}

// NewCertManager 创建证书管理器
func NewCertManager(config CertManagerConfig) (*CertManager, error) {
	cm := &CertManager{
		tenantCerts:     make(map[string]*x509.Certificate),
		certDir:         config.TenantCertsDir,
		refreshInterval: config.RefreshInterval,
		stopCh:          make(chan struct{}),
	}

	// 加载CA证书
	if config.CACertFile != "" {
		caPool, err := loadCACert(config.CACertFile)
		if err != nil {
			return nil, fmt.Errorf("failed to load CA certificate: %w", err)
		}
		cm.caPool = caPool
		logx.Infof("加载CA证书成功: %s", config.CACertFile)
	}

	// 加载租户证书
	if config.TenantCertsDir != "" {
		if err := cm.loadTenantCerts(); err != nil {
			return nil, fmt.Errorf("failed to load tenant certificates: %w", err)
		}
	}

	// 启动自动刷新
	if cm.refreshInterval > 0 {
		go cm.autoRefresh()
	}

	return cm, nil
}

// loadCACert 加载CA证书到证书池
func loadCACert(caCertFile string) (*x509.CertPool, error) {
	caCert, err := os.ReadFile(caCertFile)
	if err != nil {
		return nil, fmt.Errorf("failed to read CA certificate file: %w", err)
	}

	caPool := x509.NewCertPool()
	if !caPool.AppendCertsFromPEM(caCert) {
		return nil, fmt.Errorf("failed to append CA certificate to pool")
	}

	return caPool, nil
}

// loadTenantCerts 从目录加载所有租户证书
func (cm *CertManager) loadTenantCerts() error {
	if cm.certDir == "" {
		return nil
	}

	// 检查目录是否存在
	if _, err := os.Stat(cm.certDir); os.IsNotExist(err) {
		logx.Infof("租户证书目录不存在: %s", cm.certDir)
		return nil
	}

	// 遍历目录
	entries, err := os.ReadDir(cm.certDir)
	if err != nil {
		return fmt.Errorf("failed to read tenant certs directory: %w", err)
	}

	cm.mu.Lock()
	defer cm.mu.Unlock()

	loadedCount := 0
	for _, entry := range entries {
		if !entry.IsDir() {
			continue
		}

		tenantID := entry.Name()
		certFile := filepath.Join(cm.certDir, tenantID, "client.crt")

		// 尝试加载证书
		cert, err := cm.loadCertificateFile(certFile)
		if err != nil {
			logx.Infof("加载租户 %s 的证书失败: %v", tenantID, err)
			continue
		}

		// 验证证书中的CN是否匹配租户ID
		if cert.Subject.CommonName != tenantID {
			logx.Infof("租户 %s 的证书CN不匹配: %s", tenantID, cert.Subject.CommonName)
			continue
		}

		cm.tenantCerts[tenantID] = cert
		loadedCount++
		logx.Infof("加载租户 %s 的证书成功", tenantID)
	}

	logx.Infof("共加载 %d 个租户证书", loadedCount)
	return nil
}

// loadCertificateFile 从文件加载证书
func (cm *CertManager) loadCertificateFile(certFile string) (*x509.Certificate, error) {
	certPEM, err := os.ReadFile(certFile)
	if err != nil {
		return nil, fmt.Errorf("failed to read certificate file: %w", err)
	}

	// 解析PEM编码的证书
	block, _ := pem.Decode(certPEM)
	if block == nil {
		return nil, fmt.Errorf("failed to decode PEM block")
	}

	cert, err := x509.ParseCertificate(block.Bytes)
	if err != nil {
		return nil, fmt.Errorf("failed to parse certificate: %w", err)
	}

	return cert, nil
}

// VerifyCertificate 验证客户端证书并提取租户ID
func (cm *CertManager) VerifyCertificate(cert *x509.Certificate) (string, error) {
	if cert == nil {
		return "", fmt.Errorf("certificate is nil")
	}

	// 检查证书是否过期
	now := time.Now()
	if now.Before(cert.NotBefore) {
		return "", fmt.Errorf("certificate is not yet valid (NotBefore: %v)", cert.NotBefore)
	}
	if now.After(cert.NotAfter) {
		return "", fmt.Errorf("certificate has expired (NotAfter: %v)", cert.NotAfter)
	}

	// 使用CA证书池验证证书（如果配置了CA）
	if cm.caPool != nil {
		opts := x509.VerifyOptions{
			Roots:       cm.caPool,
			CurrentTime: now,
			KeyUsages:   []x509.ExtKeyUsage{x509.ExtKeyUsageClientAuth},
		}

		if _, err := cert.Verify(opts); err != nil {
			return "", fmt.Errorf("certificate verification failed: %w", err)
		}
	}

	// 从证书CN提取租户ID
	tenantID := cert.Subject.CommonName
	if tenantID == "" {
		return "", fmt.Errorf("tenant ID not found in certificate CN")
	}

	// 检查租户证书是否已注册（可选）
	cm.mu.RLock()
	registeredCert, exists := cm.tenantCerts[tenantID]
	cm.mu.RUnlock()

	if exists {
		// 验证证书指纹是否匹配
		if !cert.Equal(registeredCert) {
			logx.Infof("租户 %s 的证书指纹不匹配，但仍允许访问（可能是证书更新）", tenantID)
		}
	}

	return tenantID, nil
}

// RegisterTenantCert 注册租户证书
func (cm *CertManager) RegisterTenantCert(tenantID string, cert *x509.Certificate) error {
	if tenantID == "" {
		return fmt.Errorf("tenant ID is empty")
	}
	if cert == nil {
		return fmt.Errorf("certificate is nil")
	}

	// 验证证书CN是否匹配租户ID
	if cert.Subject.CommonName != tenantID {
		return fmt.Errorf("certificate CN (%s) does not match tenant ID (%s)",
			cert.Subject.CommonName, tenantID)
	}

	cm.mu.Lock()
	defer cm.mu.Unlock()

	cm.tenantCerts[tenantID] = cert
	logx.Infof("注册租户 %s 的证书", tenantID)

	return nil
}

// RemoveTenantCert 移除租户证书
func (cm *CertManager) RemoveTenantCert(tenantID string) {
	cm.mu.Lock()
	defer cm.mu.Unlock()

	delete(cm.tenantCerts, tenantID)
	logx.Infof("移除租户 %s 的证书", tenantID)
}

// GetTenantCert 获取租户证书
func (cm *CertManager) GetTenantCert(tenantID string) (*x509.Certificate, bool) {
	cm.mu.RLock()
	defer cm.mu.RUnlock()

	cert, exists := cm.tenantCerts[tenantID]
	return cert, exists
}

// GetCAPool 获取CA证书池
func (cm *CertManager) GetCAPool() *x509.CertPool {
	return cm.caPool
}

// Refresh 手动刷新证书
func (cm *CertManager) Refresh() error {
	return cm.loadTenantCerts()
}

// autoRefresh 自动刷新证书
func (cm *CertManager) autoRefresh() {
	ticker := time.NewTicker(cm.refreshInterval)
	defer ticker.Stop()

	for {
		select {
		case <-ticker.C:
			logx.Info("开始自动刷新租户证书")
			if err := cm.Refresh(); err != nil {
				logx.Errorf("自动刷新租户证书失败: %v", err)
			}
		case <-cm.stopCh:
			logx.Info("停止自动刷新租户证书")
			return
		}
	}
}

// Stop 停止证书管理器
func (cm *CertManager) Stop() {
	close(cm.stopCh)
}

// CreateTLSConfig 创建服务端TLS配置
func (cm *CertManager) CreateTLSConfig(serverCertFile, serverKeyFile string) (*tls.Config, error) {
	// 加载服务端证书和私钥
	serverCert, err := tls.LoadX509KeyPair(serverCertFile, serverKeyFile)
	if err != nil {
		return nil, fmt.Errorf("failed to load server certificate: %w", err)
	}

	tlsConfig := &tls.Config{
		Certificates: []tls.Certificate{serverCert},
		ClientAuth:   tls.RequireAndVerifyClientCert,
		ClientCAs:    cm.caPool,
		MinVersion:   tls.VersionTLS12,
		CipherSuites: []uint16{
			tls.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
			tls.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
			tls.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
			tls.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
		},
	}

	return tlsConfig, nil
}

// ListTenants 列出所有已注册证书的租户
func (cm *CertManager) ListTenants() []string {
	cm.mu.RLock()
	defer cm.mu.RUnlock()

	tenants := make([]string, 0, len(cm.tenantCerts))
	for tenantID := range cm.tenantCerts {
		tenants = append(tenants, tenantID)
	}
	return tenants
}
