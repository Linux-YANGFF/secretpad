package config

import (
	"fmt"
	"log"
	"os"
	"regexp"
	"third-service/common/util"
	"time"

	"github.com/zeromicro/go-zero/rest"
	"gopkg.in/yaml.v2"
)

type MySQLConfig struct {
	Host            string        `yaml:"host"`
	Port            string        `yaml:"port"`
	User            string        `yaml:"user"`
	Password        string        `yaml:"password"`
	Database        string        `yaml:"database"`
	Charset         string        `yaml:"charset"`
	ParseTime       bool          `yaml:"parseTime"`
	Loc             string        `yaml:"loc"`
	MaxOpenConns    int           `yaml:"maxOpenConns"`
	MaxIdleConns    int           `yaml:"maxIdleConns"`
	ConnMaxLifetime time.Duration `yaml:"connMaxLifetime"`
}

// TenantDBConfig 多租户数据库配置
type TenantDBConfig struct {
	Enabled           bool        `yaml:"enabled"`           // 是否启用多租户模式
	ControlDB         MySQLConfig `yaml:"controlDB"`         // 主控数据库
	TenantTemplate    MySQLConfig `yaml:"tenantTemplate"`    // 租户数据库模板
	DatabasePrefix    string      `yaml:"databasePrefix"`    // 数据库名前缀，默认 "logs_tenant_"
	AutoCreateDB      bool        `yaml:"autoCreateDB"`      // 自动创建租户数据库
	SyslogRetention   int         `yaml:"syslogRetention"`   // 系统日志保留天数，默认90天
	AdminlogRetention int         `yaml:"adminlogRetention"` // 管理日志保留天数，默认180天
}

// Config 配置结构体
type Config struct {
	MySQL         MySQLConfig    `yaml:"mysql"`              // 保留向后兼容单库模式
	TenantDB      TenantDBConfig `yaml:"tenantDB,omitempty"` // 新增多租户配置
	EncryptionKey string         `yaml:"encryptionKey"`
	Rest          rest.RestConf  `yaml:"rest"` // 将 RestConf 集成到 Config 结构中
	LogLevel      string         `yaml:"logLevel"`
	ListenOn      string         `yaml:"ListenOn"`
}

// LoadConfig 加载并解密配置
func LoadConfig(filePath string) (*Config, error) {
	var cfg Config

	data, err := os.ReadFile(filePath)
	if err != nil {
		log.Printf("Failed to read config file: %v", err)
		return nil, err
	}

	// 处理环境变量
	processedData := ProcessEnvVars(data)

	// 避免打印完整内容，屏蔽敏感信息
	log.Println("Loading configuration from file:", filePath)

	err = yaml.Unmarshal(processedData, &cfg)
	if err != nil {
		log.Printf("Failed to parse YAML: %v", err)
		return nil, err
	}

	// 配置校验
	if cfg.Rest.Port <= 0 || cfg.Rest.Port > 65535 {
		return nil, fmt.Errorf("invalid port number: %d", cfg.Rest.Port)
	}
	if cfg.EncryptionKey == "" {
		return nil, fmt.Errorf("encryptionKey cannot be empty")
	}

	// 解密 MySQL 密码
	log.Printf("Configuration loaded pwd:%s   %s.", cfg.EncryptionKey, cfg.MySQL.Password)
	decryptedPassword, err := util.Decrypt(cfg.EncryptionKey, cfg.MySQL.Password)
	if err != nil {
		return nil, fmt.Errorf("failed to decrypt password: %w", err)
	}
	cfg.MySQL.Password = decryptedPassword

	// 解密多租户数据库密码（如果启用）
	if cfg.TenantDB.Enabled {
		// 解密主控数据库密码
		if cfg.TenantDB.ControlDB.Password != "" {
			controlPassword, err := util.Decrypt(cfg.EncryptionKey, cfg.TenantDB.ControlDB.Password)
			if err != nil {
				return nil, fmt.Errorf("failed to decrypt control DB password: %w", err)
			}
			cfg.TenantDB.ControlDB.Password = controlPassword
		}

		// 解密租户模板数据库密码
		if cfg.TenantDB.TenantTemplate.Password != "" {
			tenantPassword, err := util.Decrypt(cfg.EncryptionKey, cfg.TenantDB.TenantTemplate.Password)
			if err != nil {
				return nil, fmt.Errorf("failed to decrypt tenant template DB password: %w", err)
			}
			cfg.TenantDB.TenantTemplate.Password = tenantPassword
		}

		// 设置默认值
		if cfg.TenantDB.DatabasePrefix == "" {
			cfg.TenantDB.DatabasePrefix = "logs_tenant_"
		}
		if cfg.TenantDB.SyslogRetention == 0 {
			cfg.TenantDB.SyslogRetention = 90
		}
		if cfg.TenantDB.AdminlogRetention == 0 {
			cfg.TenantDB.AdminlogRetention = 180
		}

		log.Printf("Multi-tenant mode enabled with prefix: %s", cfg.TenantDB.DatabasePrefix)
	}

	log.Printf("Configuration loaded successfully.")
	return &cfg, nil
}

// ProcessEnvVars 替换配置中的环境变量占位符
func ProcessEnvVars(content []byte) []byte {
	re := regexp.MustCompile(`\${([^}:]+)(?::-([^}]*))?}`)
	return re.ReplaceAllFunc(content, func(match []byte) []byte {
		parts := re.FindSubmatch(match)

		// 提取变量名和默认值
		envName := string(parts[1])
		var defaultValue string
		if len(parts) > 2 {
			defaultValue = string(parts[2])
		}

		// 获取环境变量值，如果不存在则使用默认值
		value := os.Getenv(envName)
		if value == "" {
			value = defaultValue
		}

		return []byte(value)
	})
}
