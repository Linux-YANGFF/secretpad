# 使用本地已有的 alpine 镜像
FROM alpine:latest

# 安装运行时依赖
RUN apk add --no-cache ca-certificates tzdata libc6-compat gcompat grep sed

# 设置时区
ENV TZ=Asia/Shanghai

# 创建配置目录
RUN mkdir -p /etc/log-system/db/migration

# 复制二进制文件和启动脚本
COPY ./bin/log-system /usr/local/bin/log-system
COPY ./sh/docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh

# 复制配置和SQL迁移文件 - 确保使用最新文件
COPY ./etc/log-system.yaml /etc/log-system/log-system.yaml
COPY ./db/migration/*.sql /etc/log-system/db/migration/

# 添加文件检查步骤 - 验证复制的SQL文件是否有效
RUN echo "检查SQL迁移文件..." && \
    ls -la /etc/log-system/db/migration/ && \
    if grep -q "syslog_core" /etc/log-system/db/migration/*.sql; then \
        echo "错误: SQL文件中仍包含旧的表结构定义"; \
        grep -l "syslog_core" /etc/log-system/db/migration/*.sql; \
        exit 1; \
    fi && \
    if grep -q "DELIMITER //" /etc/log-system/db/migration/*.sql; then \
        echo "警告: 发现DELIMITER语法，尝试自动修复..."; \
        for f in /etc/log-system/db/migration/*.sql; do \
            sed -i '/DELIMITER/d' $f; \
            sed -i '/END;/d' $f; \
        done; \
    fi

# 显示最终的SQL文件验证
RUN ls -la /etc/log-system/db/migration/ && \
    echo "检查SQL文件是否包含错误语法..." && \
    ! grep -q "DELIMITER" /etc/log-system/db/migration/*.sql && \
    ! grep -q "syslog_core" /etc/log-system/db/migration/*.sql && \
    echo "SQL文件验证通过"

# 确保脚本可执行
RUN chmod +x /usr/local/bin/log-system
RUN chmod +x /usr/local/bin/docker-entrypoint.sh

# 对于分区表，确保主键包含分区字段（如log_time）
# 如有MySQL语法错误，请检查：
# 1. 主键定义：PRIMARY KEY (id, log_time)
# 2. DELIMITER语句：应该移除，直接写SQL语句
# 3. 分区键：TO_DAYS(log_time)需要包含在主键中

# 暴露端口
EXPOSE 50052 9001 9091

# 设置工作目录
WORKDIR /usr/local/bin

# 启动脚本作为入口点
ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
