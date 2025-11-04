-- 为现有日志表增加租户字段并补充索引

ALTER TABLE syslog
	ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(100) NOT NULL DEFAULT 'default' COMMENT '租户标识' AFTER resource_usage,
	ADD INDEX IF NOT EXISTS idx_tenant_time (tenant_id, log_time),
	ADD INDEX IF NOT EXISTS idx_tenant_service (tenant_id, service_name);

ALTER TABLE adminlog
	ADD COLUMN IF NOT EXISTS tenant_id VARCHAR(100) NOT NULL DEFAULT 'default' COMMENT '租户标识' AFTER session_id,
	ADD INDEX IF NOT EXISTS idx_admin_tenant_time (tenant_id, log_time);

UPDATE syslog SET tenant_id = 'default' WHERE tenant_id IS NULL OR tenant_id = '';
UPDATE adminlog SET tenant_id = 'default' WHERE tenant_id IS NULL OR tenant_id = '';

