# Log-System 集成到 Install.sh 脚本总结

## 完成的修改

### 1. 创建了新的 log-system 部署脚本
- **文件**: `scripts/deploy/log-system.sh`
- **功能**: 
  - 自动检查和安装 MySQL（如果需要）
  - 创建 log-system 配置文件
  - 使用 Docker host 网络模式部署 log-system 容器
  - 检查容器状态和端口可用性
  - 提供详细的部署信息和管理命令
  - **新增**: 支持用户自定义端口配置

### 2. 修改了 install.sh 主安装脚本
- **添加的内容**:
  - `LOG_SYSTEM_IMAGE` 环境变量定义
  - `check_log_system_image()` 函数
  - 在所有镜像检查函数中添加 log-system 镜像检查
  - 在所有镜像显示函数中添加 log-system 镜像显示
  - 在镜像加载函数中添加 log-system 镜像处理
  - `deploy_log_system()` 函数
  - 在主流程中调用 `deploy_log_system`
  - **新增**: 端口参数选项 `-l` (gRPC端口), `-r` (HTTP端口), `-M` (指标端口)

### 3. 清理了 secretpad.sh 中的废弃代码
- **删除的内容**:
  - `copy_secretpad_gozero_conf()` 函数定义（第108-132行）
  - 在 `start()` 函数中对 `copy_secretpad_gozero_conf` 的调用

### 4. 修改了构建相关文件
- **scripts/build/build.sh**:
  - 删除了 log-system 的本地编译命令
- **build/Dockerfiles/anolis.Dockerfile**:
  - 删除了 log-system 相关的 COPY 指令

### 5. 更新了环境配置文件
- **scripts/deploy/common/secretpad.env**:
  - 添加了 `LOG_SYSTEM_IMAGE` 环境变量
  - **新增**: 添加了 `LOG_SYSTEM_GRPC_PORT`, `LOG_SYSTEM_HTTP_PORT`, `LOG_SYSTEM_METRICS_PORT` 环境变量
- **scripts/deploy/common/log.sh**:
  - 将 print_logo 中的 "secretflow" 改为 "YanTrust"

### 6. 更新了打包脚本
- **scripts/pack/pack_allinone.sh**:
  - 添加了 `LOG_SYSTEM_IMAGE` 的定义和处理
  - 在镜像拉取和保存流程中添加了 log-system 镜像

### 7. 更新了配置文件以支持端口自定义
- **config/application.yaml**:
  - 修改 log-service 的 base-url 使用环境变量 `LOG_SYSTEM_GRPC_PORT`
- **third-service/log-system/etc/log-system.yaml**:
  - 更新端口配置使用环境变量
- **third-service/log-system/etc/log-system-docker.yaml**:
  - 更新 Docker 配置文件的端口映射

### 8. 删除了不再需要的文件
- **scripts/deploy/install-service.sh**: 删除，MySQL 安装功能已集成到 log-system.sh

## 部署流程

新的部署流程如下：
1. `prepare_environment` - 准备环境
2. `deploy_kuscia` - 部署 Kuscia
3. `deploy_kuscia_lite_alice_bob_tee` - 部署 Kuscia lite 节点
4. `deploy_secretpad` - 部署 SecretPad
5. `deploy_log_system` - 部署 Log-System（新增）
6. `clear_env` - 清理环境

## 特性

### Log-System 部署特性
- **自动 MySQL 管理**: 自动检查 MySQL 连接，如果需要会自动安装和配置
- **Host 网络模式**: 使用 host 网络模式避免网络配置复杂性
- **配置文件管理**: 自动生成配置文件，支持环境变量覆盖
- **状态检查**: 部署后自动检查容器状态和端口可用性
- **错误处理**: 完善的错误处理和日志输出
- **端口自定义**: 支持用户自定义 gRPC、HTTP 和指标监控端口

### 代码质量保证
- **统一代码风格**: 遵循现有脚本的代码风格和结构
- **错误处理**: 完善的错误处理机制
- **日志输出**: 统一的日志输出格式
- **参数验证**: 完整的参数验证和帮助信息

## 使用方法

### 标准部署
```bash
./install.sh master
```

### 带端口自定义的部署
```bash
# autonomy 模式，自定义所有端口
sudo bash install.sh autonomy -n chali -s 8090 -g 18283 -k 18282 -p 18280 -q 13281 -x 18284 -l 60052 -r 19001 -M 19091 -d /home/krusty/secretpad -P mtls
```

### Log-System 端口参数说明
- `-l`: log-system gRPC 端口（默认 50052）
- `-r`: log-system HTTP REST API 端口（默认 9001）
- `-M`: log-system 指标监控端口（默认 9091）

### 自定义 MySQL 配置
log-system.sh 支持以下参数：
- `-m`: MySQL 主机地址
- `-P`: MySQL 端口
- `-u`: MySQL 用户名
- `-p`: MySQL 密码
- `-d`: MySQL 数据库名
- `-g`: gRPC 端口
- `-r`: HTTP 端口
- `-t`: 指标端口

## 端口配置详情

### 端口环境变量
- `LOG_SYSTEM_GRPC_PORT`: log-system gRPC 服务端口
- `LOG_SYSTEM_HTTP_PORT`: log-system HTTP REST API 端口
- `LOG_SYSTEM_METRICS_PORT`: log-system 指标监控端口

### 配置文件中的端口使用
- `config/application.yaml`: SecretPad 使用 `${LOG_SYSTEM_GRPC_PORT:50052}` 连接 log-system
- `third-service/log-system/etc/log-system.yaml`: 主配置文件使用环境变量设置端口
- `third-service/log-system/etc/log-system-docker.yaml`: Docker 配置使用环境变量映射端口

## 验证

所有脚本已通过语法检查：
- `bash -n scripts/install.sh` ✓
- `bash -n scripts/deploy/log-system.sh` ✓
- `bash -n scripts/deploy/secretpad.sh` ✓

## 注意事项

1. **MySQL 依赖**: log-system 需要 MySQL 数据库，脚本会自动处理安装和配置
2. **网络模式**: 使用 host 网络模式，确保容器可以直接访问宿主机服务
3. **权限要求**: MySQL 安装可能需要 root 权限
4. **端口冲突**: 确保自定义端口没有被其他服务占用
5. **品牌统一**: 所有输出信息已统一使用 "YanTrust" 品牌标识
6. **端口一致性**: 确保在所有配置文件中使用相同的端口环境变量，保持配置一致性 