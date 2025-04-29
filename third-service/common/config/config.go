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

// Config 配置结构体
type Config struct {
	MySQL         MySQLConfig   `yaml:"mysql"`
	EncryptionKey string        `yaml:"encryptionKey"`
	Rest          rest.RestConf `yaml:"rest"` // 将 RestConf 集成到 Config 结构中
	LogLevel      string        `yaml:"logLevel"`
	ListenOn      string        `yaml:"ListenOn"`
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
