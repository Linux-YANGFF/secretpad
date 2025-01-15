#!/bin/bash

# 日志目录
LOG_DIR="/var/log/cron_execution"
CURRENT_DATE=$(date +%Y-%m-%d)
ARCHIVE_LOG_FILE="$LOG_DIR/cron_execution-$CURRENT_DATE.log"

# 1. 执行所有脚本
for script in /etc/cron.fivemin/*.sh; do
    # 检查脚本是否是 run.sh，若是则跳过
    if [[ "$(basename "$script")" == "run.sh" ]]; then
      continue
    fi

    if [ -x "$script" ]; then
        # 执行脚本并将输出追加到日志文件
        echo "Executing $script at $(date)" >> /var/log/cron_execution/cron_execution.log
	"$script" >> /var/log/cron_execution/cron_execution.log 2>&1
    fi
done

# 2. 日志回滚操作
rollback_logs() {
    CURRENT_MINUTE=$(date +%M)
    # 如果今天的日志文件存在，执行回滚操作
    if [ -f "$LOG_DIR/cron_execution.log" ] && [ "$CURRENT_MINUTE" -ge 57 ] && [ "$CURRENT_MINUTE" -le 02 ]; then
        mv "$LOG_DIR/cron_execution.log" "$ARCHIVE_LOG_FILE"
        echo "Log file rolled over to $ARCHIVE_LOG_FILE" >> "$LOG_DIR/cron_execution.log"
    fi
}

# 3. 清理7天前的日志文件
cleanup_old_logs() {
    find $LOG_DIR -name "cron_execution-*.log" -mtime +7 -exec rm -f {} \;
    echo "Old log files (older than 7 days) cleaned." >> "$LOG_DIR/cron_execution.log"
}

# 4. 执行日志回滚和清理操作
rollback_logs
cleanup_old_logs
