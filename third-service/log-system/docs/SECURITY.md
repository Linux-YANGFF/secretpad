# 日志系统安全机制文档

## 概述

本文档描述日志系统的安全机制，包括认证方式、证书管理、Token管理和安全最佳实践。

## 认证机制

日志系统支持三种认证模式：

### 1. 证书认证（Certificate Only）

使用mTLS（双向TLS）进行认证。客户端必须提供有效的客户端证书。

**配置:**
```bash
export LOG_SYSTEM_AUTH_MODE="cert_only"
export LOG_SYSTEM_CA_CERT="/etc/log-system-certs/server/ca.crt"
export LOG_SYSTEM_SERVER_CERT="/etc/log-system-certs/server/server.crt"
export LOG_SYSTEM_SERVER_KEY="/etc/log-system-certs/server/server.key"
export LOG_SYSTEM_TENANT_CERTS_DIR="/etc/log-system-certs/tenants"
```

**特点:**
- 基于X.509证书
- 租户ID从证书CN字段提取
- 证书验证由TLS层自动完成
- 最高安全级别

### 2. Token认证（Token Only）

使用Bearer Token进行认证。客户端需要在HTTP头中提供Token。

**配置:**
```bash
export LOG_SYSTEM_AUTH_MODE="token_only"
export LOG_SYSTEM_TOKEN_TYPE="hmac"  # 或 "jwt"
export LOG_SYSTEM_HMAC_SECRET="your-secret-key"
export LOG_SYSTEM_TOKEN_CONFIG="/etc/log-system/tokens.json"
```

**Token格式:**
- HMAC: Base64编码的随机字符串
- JWT: 标准JWT格式，包含tenant_id claim

### 3. 双重认证（Both）

同时要求证书和Token认证，提供最高安全级别。

**配置:**
```bash
export LOG_SYSTEM_AUTH_MODE="both"
# 同时配置证书和Token相关参数
```

**验证流程:**
1. 验证客户端证书有效性
2. 验证Bearer Token有效性
3. 确保证书和Token中的tenant_id一致

### 4. 禁用认证（Disabled）

⚠️ **仅用于开发和测试环境！生产环境严禁使用！**

```bash
export LOG_SYSTEM_AUTH_MODE="disabled"
```

## 证书管理

### 生成服务端证书

```bash
cd /path/to/log-system/sh
./gen_server_certs.sh -d /etc/log-system-certs/server -n log-system
```

**输出文件:**
- `ca.key` - CA私钥（严格保密）
- `ca.crt` - CA证书（可分发）
- `server.key` - 服务端私钥（严格保密）
- `server.crt` - 服务端证书

### 生成租户证书

```bash
cd /path/to/log-system/sh
./gen_tenant_certs.sh -t alice
```

**输出文件:**
- `client.key` - 客户端私钥
- `client.crt` - 客户端证书
- `ca.crt` - CA证书副本
- `token` - 访问Token

### 证书轮换

**建议轮换周期:**
- CA证书: 10年
- 服务端证书: 1-3年
- 客户端证书: 1年

**轮换步骤:**

1. 生成新证书（保留旧证书）
2. 更新服务端配置，同时信任新旧CA
3. 逐步更新客户端证书
4. 确认所有客户端更新后，移除旧CA信任

### 证书撤销

如果租户证书泄露：

```bash
# 1. 删除租户
./remove-tenant.sh -t compromised-tenant -f

# 2. 重新生成证书
./add-tenant.sh -t compromised-tenant

# 3. 重启log-system服务
```

## Token管理

### Token配置文件格式

`/etc/log-system/tokens.json`:
```json
[
  {
    "tenant_id": "alice",
    "token": "base64-encoded-token",
    "expires_at": "2025-12-31T23:59:59Z"
  },
  {
    "tenant_id": "bob",
    "token": "another-base64-token"
  }
]
```

### Token生成

**HMAC Token (推荐用于简单场景):**
```bash
openssl rand -base64 32 > /etc/log-system-certs/tenants/alice/token
```

**JWT Token (推荐用于复杂场景):**
```bash
# 使用JWT工具生成，包含tenant_id claim
# 示例见JWT官方文档
```

### Token轮换

1. 生成新Token
2. 更新服务端tokens.json
3. 通知客户端更新Token
4. 重启log-system服务
5. 验证客户端连接
6. 删除旧Token

## 安全最佳实践

### 1. 证书安全

- ✅ 使用强密钥长度（至少2048位RSA）
- ✅ 私钥文件权限设置为600
- ✅ 定期轮换证书
- ✅ 使用HSM存储CA私钥（生产环境）
- ❌ 不要在代码中硬编码证书
- ❌ 不要将私钥提交到版本控制

### 2. Token安全

- ✅ 使用加密连接传输Token
- ✅ Token长度至少32字节
- ✅ 为Token设置过期时间
- ✅ 定期轮换Token
- ❌ 不要在URL参数中传递Token
- ❌ 不要在日志中打印Token

### 3. 网络安全

- ✅ 使用TLS 1.2或更高版本
- ✅ 禁用弱加密套件
- ✅ 在防火墙中限制访问IP
- ✅ 使用VPN或专用网络
- ❌ 不要在公网暴露log-system

### 4. 访问控制

- ✅ 为每个租户使用独立证书
- ✅ 实施最小权限原则
- ✅ 定期审计访问日志
- ✅ 及时撤销离职人员的访问权限

### 5. 数据保护

- ✅ 启用数据库连接加密
- ✅ 定期备份证书和密钥
- ✅ 对敏感字段进行脱敏
- ✅ 实施数据保留策略

## 故障排查

### 证书验证失败

**错误:** `certificate verification failed`

**可能原因:**
1. 证书已过期
2. 证书CN与租户ID不匹配
3. CA证书不匹配
4. 证书链不完整

**解决方法:**
```bash
# 检查证书有效期
openssl x509 -in client.crt -noout -dates

# 检查证书CN
openssl x509 -in client.crt -noout -subject

# 验证证书链
openssl verify -CAfile ca.crt client.crt
```

### Token验证失败

**错误:** `token verification failed`

**可能原因:**
1. Token不在配置文件中
2. Token格式错误
3. JWT Token已过期
4. 租户ID不匹配

**解决方法:**
```bash
# 检查token配置
cat /etc/log-system/tokens.json | jq .

# 重新生成token
./gen_tenant_certs.sh -t alice

# 重启服务
docker restart log-system
```

### 租户ID不匹配

**错误:** `tenant ID mismatch: cert=alice, token=bob`

**原因:** 证书和Token中的租户ID不一致

**解决方法:**
1. 确认使用正确的证书和Token组合
2. 重新生成匹配的证书和Token
3. 或启用 `LOG_SYSTEM_ALLOW_TENANT_MISMATCH=true`（仅测试）

## 安全审计

### 审计日志

log-system会记录所有认证尝试：

```
[INFO] 认证成功: tenant=alice, method=/log.LogService/WriteSysLog
[ERROR] 认证失败: certificate verification failed, method=/log.LogService/QuerySysLogs
```

### 监控指标

建议监控以下指标：
- 认证失败率
- 证书即将过期数量
- Token使用频率
- 异常访问模式

### 定期审计

- [ ] 每季度审查租户列表
- [ ] 每半年轮换Token
- [ ] 每年更新证书
- [ ] 每月检查访问日志

## 合规性

根据不同的合规要求（GDPR、SOC2等），可能需要：

- 实施审计日志保留策略
- 加密存储证书和Token
- 定期进行安全评估
- 实施访问控制策略
- 数据加密传输和存储

## 参考资料

- [TLS最佳实践](https://www.ssl.com/guide/ssl-best-practices/)
- [JWT安全指南](https://tools.ietf.org/html/rfc8725)
- [证书管理最佳实践](https://www.digicert.com/kb/ssl-certificate-best-practices.htm)



