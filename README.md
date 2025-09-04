![img.png](./docs/imgs/logo.png)

# SecretPad

[![License](https://img.shields.io/badge/license-Apache%202-4EB1BA.svg)](https://www.apache.org/licenses/LICENSE-2.0.html)
<p align="center">
<a href="./README.zh-CN.md">简体中文</a>｜<a href="./README.md">English</a>
</p>

SecretPad (official site: [secretflow.org.cn](https://www.secretflow.org.cn/zh-CN/docs/secretpad/))
is a **privacy-preserving computing** web platform based on
the [Kuscia](https://www.secretflow.org.cn/zh-CN/docs/kuscia/)
framework, designed to provide easy access to privacy-preserving data intelligence and machine learning functions. With
SecretPad:

* You can create node, register data, create project, create authorization between cooperative nodes.
* You can use the ability of data preprocessing, analysis and modeling to meet diverse business scenarios
* You can use the ability of model training and model prediction.

## Secretpad-frontend

* [secretpad-frontend](https://github.com/secretflow/secretpad-frontend)
  is a frontend project of SecretPad, and you can use ```make build``` to deploy frontend code in a SecretPad project

```text
secretpad
├──secretpad-web
│  ├─src/main/resource
```

## NetworkMode

Two networking modes are supported: master networking mode and p2p networking mode.

#### master

In the master networking mode, multiple nodes share a control plane, and the control plane is responsible for
managing the resources and task scheduling of multiple nodes. Nodes in this mode have fewer resources and are called
Lite nodes.
The master networking mode is suitable for node interconnection within large organizations, and through a unified
control plane, it can significantly reduce O&M and resource costs, and facilitate the rapid addition of nodes.
![img.png](./docs/imgs/master.png)

#### P2P

In peer-to-peer (P2P) networking, nodes have independent control planes, and node instances and control planes are in
the same subnet
Autonomy node. In this mode, the party uses the InterConn Controller to synchronize pods from the scheduler to the
cluster, and binds the scheduler to the node instance.
The point-to-point networking mode is suitable for small organizations or scenarios with high security requirements.
![img_1.png](./docs/imgs/p2p.png)

## Quick Start

It is super easy to get started with your first project.

### Start by the provided startup package

#### Step 1: Download the mvp all in one package

You can download the package from the [latest mvp allInOnePackage](https://www.secretflow.org.cn/zh-CN/deployment).

Take mvp package `secretflow-allinone-package-latest.tar.gz` for example:

```sh
tar -xzf secretflow-allinone-package-latest.tar.gz
cd secretflow-allinone-package-latest
```

#### Step 2: Start Server

On the **Linux/Unix/Windows/Mac(inter)** platform(requires docker), run the following command to start
server :

```sh
# Start with master mode contains alice and bob lite
sh install.sh master
```

```sh
# deploy lite node there must be a master node
sh install.sh lite -n domainId -t token -p 30002 -m master endpoint -s 8089 -k 40812 -g 40813 -q 23801
```

```sh
# deploy autonomy node
sh install.sh p2p -n domainId  -s 8099 -g 8092 -k 8091 -p 8090 -q 33801
```

```sh
# deploy autonomy-node for multi-node in p2p mode
sh install.sh autonomy-node -n domainId -g 8096 -k 8087 -p 8088 -P notls -q 13805 -m 'http://secretpad:port' -t "token for node register on pad"  -x 13086
```

For more details, see [Development](./docs/deployment_experience/v0.6.0b0/deploy_secretpad.md)

## Versions

> Most of the time, the secretpad version will be smaller than the kuscia version<br>
> You can use the version in the following table as the docker image tag to pull the image<br>
> See all available tags by [hub.docker](https://hub.docker.com/r/secretflow/secretflow-lite-anolis8/tags)<br>
> or use alibaba cloud image service <br>
> > secretflow-registry.cn-hangzhou.cr.aliyuncs.com/secretflow/secretpad<br>
> > secretflow-registry.cn-hangzhou.cr.aliyuncs.com/secretflow/kuscia<br>
> > secretflow-registry.cn-hangzhou.cr.aliyuncs.com/secretflow/secretflow-lite-anolis8<br>
> > secretflow-registry.cn-hangzhou.cr.aliyuncs.com/secretflow/serving-anolis8<br>

| secretpad Version | Kuscia Version | secretflow Version | trustedflow Version | serving Version | dataproxy Version | scql Version |
|-------------------|----------------|--------------------|---------------------|-----------------|-------------------|--------------|
| 0.12.0b0          | 0.13.0b0       | 1.11.0b1           | 0.1.1b0             | 0.8.0b0         | 0.3.0b0           | 0.9.2b1      |
| 0.11.0b0          | 0.12.0b0       | 1.10.0b0/1.10.0b1  | 0.1.1b0             | 0.7.0b0         | 0.2.0b0           |              |
| 0.10.0b0/0.10.1b0 | 0.11.0b0       | 1.9.0b0/1.9.0b2    | 0.1.1b0             | 0.6.0b0         | 0.1.0b1           |              |
| 0.9.0b0           | 0.10.0b0       | 1.8.0b0            | 0.1.1b0             | 0.5.0b0         |                   |              |
| 0.8.0b0/0.8.1b0   | 0.9.0b0        | 1.7.0b0            | 0.1.1b0             | 0.4.0b0         |                   |              |
| 0.7.1b0/0.7.2b0   | 0.8.0b0        | 1.6.1b0            | 0.1.1b0             | 0.3.1b0         |                   |              |
| 0.6.0b0           | 0.7.0b0        | 1.5.0b0            | 0.1.1b0             | 0.2.1b0         |                   |              |
| 0.5.0b0           | 0.6.0b0        | 1.4.0b0            | 0.1.1b0             | 0.2.0b0         |                   |              |
| 0.4.1b0           | 0.5.0b0        | 1.4.0.dev24011601  | 0.1.1b0             |                 |                   |              |
| 0.3.0b0           | 0.4.0b0        | 1.3.0.dev20231109  | 0.1.1b0             |                 |                   |              |

## Contact

* [bilibili](https://space.bilibili.com/2073575923): secretflow bilibili account
* technical support WeChat: secretflow02
* WeChat Official Accounts: 隐语的小剧场
* WeChat group: SecretFlow01

## Disclaimer

Non-release version of SecretPad is only for demonstration and should not be used in production environments.
Although this version of SecretPad covers the basic abilities, there may be some security issues and functional defects
due to insufficient functionality and unfinished items in the project.
We welcome your active suggestions and look forward to the official release.


------------------- yanyun -------------------------

# SecretPad P2P 部署指南

## 概述

SecretPad 是一个基于隐私计算的多方安全计算平台，支持P2P（点对点）部署模式。本文档将指导您完成 SecretPad 的部署和配置。

## 系统要求

### 硬件要求
- **CPU**: 4核心或以上
- **内存**: 8GB 或以上
- **存储**: 50GB 可用磁盘空间
- **网络**: 稳定的网络连接

### 软件要求
- **操作系统**: Linux (推荐 CentOS 7+/Ubuntu 18.04+)
- **Docker**: 20.10.0 或以上版本
- **架构**: AMD64/x86_64 (ARM架构有限支持)

### 端口要求
确保以下端口未被占用：
- SecretPad Web服务端口（默认8080，可自定义）
- Kuscia Gateway端口（默认18080，可自定义）
- Kuscia HTTP API端口（默认18082，可自定义）
- Kuscia gRPC API端口（默认18083，可自定义）
- Log System服务端口（gRPC: 50052, HTTP: 9001, Metrics: 9091）
- MySQL数据库端口（默认3307，可自定义）

## 部署前准备

### 1. 检查Docker环境
```bash
# 检查Docker版本
docker --version

# 检查Docker服务状态
systemctl status docker
```

### 2. 下载部署包
将 secretflow-allinone 部署包解压到目标目录：
```bash
tar -xzf secretflow-allinone-*.tar.gz
cd secretflow-allinone-package
```

### 3. 检查权限
确保当前用户具有Docker操作权限：
```bash
docker ps
```

## 部署步骤

### 基本部署命令

使用以下命令进行P2P模式部署：

```bash
./install.sh autonomy -n <节点名称> [选项]
```

### 完整部署示例

```bash
./install.sh autonomy \
  -n alice \
  -s 8090 \
  -g 18283 \
  -k 18282 \
  -p 18280 \
  -q 13281 \
  -x 18284 \
  -l 50053 \
  -r 19002 \
  -M 19092 \
  -y 3308 \
  -d /home/kuscia/secretpad \
  -P mtls
```

## 参数说明

### 必需参数
- `-n <节点名称>`: 指定部署的节点ID（必须唯一）

### 可选参数

#### 端口配置
- `-s <端口>`: SecretPad Web服务端口（默认8080）
- `-p <端口>`: Kuscia Gateway端口（默认18080）
- `-k <端口>`: Kuscia HTTP API端口（默认18082）
- `-g <端口>`: Kuscia gRPC API端口（默认18083）
- `-q <端口>`: 域内部通信端口（默认13081）
- `-x <端口>`: Kuscia监控端口（默认13084）

#### Log System端口配置
- `-l <端口>`: Log System gRPC端口（默认50052）
- `-r <端口>`: Log System HTTP端口（默认9001）
- `-M <端口>`: Log System监控端口（默认9091）
- `-y <端口>`: MySQL数据库端口（默认3307）

#### 其他配置
- `-d <目录>`: 安装目录（默认 ~/kuscia）
- `-P <协议>`: Kuscia通信协议（tls/mtls/notls，默认tls）
- `-b <端口>`: 调试端口（默认5005）

## 部署过程说明

### 1. 镜像加载
部署脚本将自动加载所需的Docker镜像：
- kuscia (节点运行时)
- secretpad (Web界面)
- secretflow-lite (计算引擎)
- serving (模型服务)
- dataproxy (数据代理)
- log-system (日志系统)
- mysql (数据库)
- scql (SQL查询引擎)

### 2. 交互式配置

部署过程中需要进行以下交互式配置：

#### 机构名称设置
```
Enter instName(DEFAULT_INST): [输入您的机构名称]
```
- 长度要求：4-16个字符
- 空格将被忽略

#### 用户账号设置
```
Enter username(admin): [输入用户名]
Enter password: [输入密码]
Confirm password again: [确认密码]
```

**密码要求：**
- 长度大于8位
- 包含大小写字母
- 包含数字
- 包含特殊字符

### 3. 服务启动
部署脚本将依次启动以下服务：
1. MySQL数据库
2. Log System服务
3. Kuscia运行时
4. SecretPad Web服务

## 部署验证

### 1. 检查容器状态
```bash
docker ps | grep secretpad
docker ps | grep kuscia
docker ps | grep log-system
docker ps | grep mysql
```

### 2. 访问Web界面
打开浏览器访问：`http://<服务器IP>:<Web端口>`

默认访问地址：`http://localhost:8090`

### 3. 登录验证
使用部署时设置的用户名和密码登录系统。

## 管理命令

### 查看服务日志
```bash
# 查看SecretPad日志
docker logs <secretpad容器名>

# 查看Kuscia日志
docker logs <kuscia容器名>

# 查看Log System日志
docker logs <log-system容器名>
```

### 服务管理
```bash
# 停止服务
docker stop <容器名>

# 启动服务
docker start <容器名>

# 重启服务
docker restart <容器名>
```

### 完全卸载
使用卸载脚本清理所有相关资源：
```bash
./uninstall.sh all
```

## 常见问题

### Q1: 端口被占用怎么办？
**A**: 检查端口占用情况，修改相应的端口参数重新部署：
```bash
netstat -tlnp | grep <端口号>
```

### Q2: Docker权限不足
**A**: 将当前用户添加到docker组：
```bash
sudo usermod -aG docker $USER
# 重新登录使权限生效
```

### Q3: 镜像加载失败
**A**: 检查Docker服务状态和磁盘空间：
```bash
systemctl status docker
df -h
```

### Q4: 内存不足
**A**: 检查系统内存使用情况，确保有足够可用内存：
```bash
free -h
```

### Q5: 服务无法访问
**A**: 检查防火墙设置，确保相关端口已开放：
```bash
# CentOS/RHEL
firewall-cmd --list-ports
firewall-cmd --add-port=<端口>/tcp --permanent
firewall-cmd --reload

# Ubuntu
ufw status
ufw allow <端口>
```

## 技术支持

如遇到部署问题，请收集以下信息：
1. 操作系统版本：`cat /etc/os-release`
2. Docker版本：`docker --version`
3. 系统资源：`free -h && df -h`
4. 服务日志：`docker logs <容器名>`

## 注意事项

1. **数据安全**: 部署完成后，请及时修改默认密码
2. **网络安全**: 建议在生产环境中配置防火墙规则
3. **备份策略**: 定期备份重要数据和配置文件
4. **资源监控**: 监控系统资源使用情况，确保服务稳定运行
5. **版本兼容**: 不同版本间可能存在兼容性问题，升级前请备份数据

---

**部署版本**: v0.12.0  
**文档更新时间**: 2024年12月  
**支持架构**: AMD64/x86_64