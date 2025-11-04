# Contributing to Log-System

感谢您对 Log-System 项目的关注！我们欢迎任何形式的贡献，包括但不限于：

- 报告 Bug
- 提出新功能建议
- 提交代码改进
- 完善文档
- 分享使用经验

## 开发环境设置

### 前置要求

- **Go**: 1.18 或更高版本
- **MySQL**: 8.0 或更高版本
- **Docker**: 20.10 或更高版本（可选，用于容器化部署）
- **Make**: 用于构建和测试

### 克隆仓库

```bash
git clone https://github.com/secretflow/secretpad.git
cd secretpad/third-service/log-system
```

### 安装依赖

```bash
go mod download
```

### 配置数据库

1. 启动 MySQL 实例
2. 创建数据库：
```sql
CREATE DATABASE logs CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

3. 运行数据库迁移：
```bash
make init-db
```

### 运行项目

```bash
# 单数据库模式
make run

# 多租户模式
MULTI_TENANT_ENABLED=true make run
```

## 代码规范

### Go 代码风格

- 遵循 [Effective Go](https://golang.org/doc/effective_go.html) 指南
- 使用 `go fmt` 格式化代码
- 使用 `go vet` 检查代码问题
- 使用 `golint` 进行 linting

在提交代码前运行：
```bash
make lint
```

### 命名规范

- 文件名：使用 snake_case（如 `log_model.go`）
- 结构体：使用 PascalCase（如 `LogModel`）
- 函数/方法：使用 camelCase（如 `getConnection`）
- 常量：使用 PascalCase 或 UPPER_SNAKE_CASE

### 代码组织

- `model/`: 数据模型和数据库操作
- `service/`: 业务逻辑和 gRPC 服务实现
- `auth/`: 认证和授权相关代码
- `utils/`: 工具函数
- `proto/`: Protocol Buffer 定义
- `db/migration/`: 数据库迁移脚本

## 提交代码

### 分支策略

- `main`: 主分支，保持稳定
- `develop`: 开发分支
- `feature/*`: 新功能分支
- `bugfix/*`: Bug 修复分支
- `hotfix/*`: 紧急修复分支

### 提交流程

1. Fork 项目仓库
2. 创建您的功能分支：
   ```bash
   git checkout -b feature/your-feature-name
   ```

3. 提交您的更改：
   ```bash
   git add .
   git commit -m "feat: add your feature description"
   ```

4. 推送到您的 Fork：
   ```bash
   git push origin feature/your-feature-name
   ```

5. 创建 Pull Request

### Commit Message 规范

使用 [Conventional Commits](https://www.conventionalcommits.org/) 规范：

```
<type>(<scope>): <subject>

<body>

<footer>
```

**Type:**
- `feat`: 新功能
- `fix`: Bug 修复
- `docs`: 文档更新
- `style`: 代码格式调整（不影响功能）
- `refactor`: 代码重构
- `perf`: 性能优化
- `test`: 测试相关
- `chore`: 构建/工具相关

**示例:**
```
feat(auth): add mTLS support for tenant authentication

- Implement certificate manager
- Add client certificate validation
- Update auth interceptor

Closes #123
```

## 测试

### 运行测试

```bash
# 运行所有测试
make test

# 运行特定包的测试
go test ./model/...

# 查看测试覆盖率
make test-coverage
```

### 编写测试

- 为新功能编写单元测试
- 测试文件命名：`*_test.go`
- 测试函数命名：`Test<FunctionName>`
- 使用表驱动测试（Table-Driven Tests）

**示例:**
```go
func TestLogModel_BatchWriteSysLogs(t *testing.T) {
    tests := []struct {
        name    string
        logs    []WriteSysLogParams
        wantErr bool
    }{
        {
            name: "successful write",
            logs: []WriteSysLogParams{...},
            wantErr: false,
        },
        // more test cases...
    }
    
    for _, tt := range tests {
        t.Run(tt.name, func(t *testing.T) {
            // test logic
        })
    }
}
```

## Pull Request 审查

### 审查标准

1. **功能完整性**: 代码是否实现了预期功能
2. **代码质量**: 代码是否清晰、可维护
3. **测试覆盖**: 是否有足够的测试覆盖
4. **文档完整**: 是否更新了相关文档
5. **性能影响**: 是否对性能有负面影响

### PR Checklist

提交 PR 前请确认：

- [ ] 代码通过 `go fmt` 格式化
- [ ] 代码通过 `go vet` 检查
- [ ] 所有测试通过
- [ ] 添加了必要的测试
- [ ] 更新了相关文档
- [ ] Commit message 符合规范
- [ ] 没有引入新的 linter 警告

## 报告问题

### Bug 报告

提交 Bug 报告时请包含：

1. **环境信息:**
   - Go 版本
   - MySQL 版本
   - 操作系统

2. **重现步骤:**
   - 详细描述如何重现问题
   - 提供最小可重现示例

3. **期望行为:**
   - 您期望发生什么

4. **实际行为:**
   - 实际发生了什么
   - 错误日志/堆栈跟踪

### 功能请求

提交功能请求时请包含：

1. **功能描述:**
   - 清晰描述您希望添加的功能

2. **使用场景:**
   - 说明这个功能的使用场景

3. **替代方案:**
   - 是否考虑过其他解决方案

## 文档贡献

文档是项目的重要组成部分，我们欢迎文档改进：

- 修正拼写/语法错误
- 改进文档结构
- 添加使用示例
- 翻译文档

文档位于：
- `README.md`: 项目概述
- `docs/`: 详细文档
- 代码注释

## 社区

### 行为准则

我们期望所有贡献者：

- 尊重他人
- 欢迎新手
- 保持建设性的讨论
- 接受不同观点

### 获取帮助

如有疑问：

- 查看 [文档](docs/)
- 提交 Issue
- 联系维护者

## 许可证

通过贡献代码，您同意您的贡献将在 [Apache License 2.0](LICENSE) 下发布。

---

再次感谢您的贡献！🎉



