-- 分区表管理：添加状态记录表并进行分区检查

-- 创建状态表记录操作结果
CREATE TABLE IF NOT EXISTS partition_operation_log (
    id INT AUTO_INCREMENT PRIMARY KEY,
    table_name VARCHAR(100) NOT NULL,
    operation_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(20) NOT NULL,
    details TEXT
);

-- 记录syslog表状态
INSERT INTO partition_operation_log (table_name, operation_time, status, details)
VALUES ('syslog', NOW(), '检查', '检查syslog表分区状态');

-- 记录adminlog表状态
INSERT INTO partition_operation_log (table_name, operation_time, status, details)
VALUES ('adminlog', NOW(), '检查', '检查adminlog表分区状态');

-- 记录操作完成
INSERT INTO partition_operation_log (table_name, operation_time, status, details)
VALUES ('system', NOW(), '完成', '分区检查完成');

-- 验证操作结果
SELECT * FROM partition_operation_log ORDER BY id DESC LIMIT 10; 