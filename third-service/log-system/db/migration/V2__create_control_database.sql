-- V2: 创建主控数据库和租户注册表
-- 用于多租户数据库隔离方案

-- 创建主控数据库（如果不存在）
CREATE DATABASE IF NOT EXISTS logs_control 
CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE logs_control;

-- 租户注册表
CREATE TABLE IF NOT EXISTS tenant_registry (
    tenant_id VARCHAR(100) PRIMARY KEY COMMENT '租户ID，全局唯一',
    database_name VARCHAR(100) NOT NULL UNIQUE COMMENT '租户专属数据库名',
    status ENUM('active', 'suspended', 'deleted') NOT NULL DEFAULT 'active' COMMENT '租户状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    syslog_retention_days INT NOT NULL DEFAULT 90 COMMENT '系统日志保留天数',
    adminlog_retention_days INT NOT NULL DEFAULT 180 COMMENT '管理日志保留天数',
    max_storage_gb INT NOT NULL DEFAULT 100 COMMENT '最大存储配额(GB)',
    current_storage_mb BIGINT DEFAULT 0 COMMENT '当前存储使用量(MB)',
    description VARCHAR(255) DEFAULT NULL COMMENT '租户描述',
    
    INDEX idx_status (status),
    INDEX idx_created (created_at),
    INDEX idx_database_name (database_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
COMMENT='租户注册表，管理所有租户的数据库映射关系';

-- 租户操作日志表（用于审计）
CREATE TABLE IF NOT EXISTS tenant_operation_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(100) NOT NULL COMMENT '租户ID',
    operation ENUM('create', 'suspend', 'resume', 'delete', 'update_config') NOT NULL COMMENT '操作类型',
    operator VARCHAR(100) NOT NULL COMMENT '操作人',
    details TEXT COMMENT '操作详情（JSON格式）',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
    
    INDEX idx_tenant (tenant_id, created_at),
    INDEX idx_operation (operation, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
COMMENT='租户操作审计日志';

-- 示例：插入默认租户（用于测试）
INSERT INTO tenant_registry (tenant_id, database_name, description) 
VALUES ('default', 'logs_tenant_default', '默认租户，用于未指定租户的日志')
ON DUPLICATE KEY UPDATE updated_at = CURRENT_TIMESTAMP;



