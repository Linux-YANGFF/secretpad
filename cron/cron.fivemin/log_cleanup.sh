#!/bin/bash

# MySQL 配置
MYSQL_USER="root"
MYSQL_DB="logs"
MAX_SIZE=52428800  # 50MB (单位字节)

# 当前日期和时间
CURRENT_DATE=$(date +%Y-%m-%d)
CURRENT_TIMESTAMP=$(date '+%Y-%m-%d %H:%M:%S')
YESTERDAY=$(date -d "yesterday" +%Y_%m_%d)

# 定义日志表前缀列表，可以根据需求添加更多日志表的前缀
LOG_TABLES=("syslog" "adminlog")  # 支持多个日志表

# 日志目录与文件
LOG_DIR="/var/log/cron_execution"
LOG_FILE="$LOG_DIR/log_cleanup.log"
ARCHIVE_LOG_FILE="$LOG_DIR/log_cleanup-$CURRENT_DATE.log"

# 确保日志目录存在
if [ ! -d "$LOG_DIR" ]; then
    mkdir -p "$LOG_DIR"
fi

# 打印日志函数，始终记录到当天的 log_cleanup.log
log_message() {
    echo "$CURRENT_TIMESTAMP - $1" >> "$LOG_FILE"
}

# 1. 检查数据库 syslog 表大小并进行表重命名
check_and_rename_table() {
    SYSLOG_SIZE=$(mysql -u "$MYSQL_USER" "$MYSQL_DB" -N -B -e "
        SELECT data_length + index_length 
        FROM information_schema.tables
        WHERE table_name = 'syslog' 
        AND table_schema = '$MYSQL_DB';
    ")

    # 如果查不到值，则置为0
    if [ -z "$SYSLOG_SIZE" ]; then
        SYSLOG_SIZE=0
    fi

    # 检查表大小是否超过200MB
    if [ "$SYSLOG_SIZE" -gt "$MAX_SIZE" ]; then
        log_message "Table 'syslog' size exceeded 200MB ($SYSLOG_SIZE bytes), renaming table."
        
        # 重命名现有的 syslog 表为 syslog_1
        mysql -u "$MYSQL_USER" "$MYSQL_DB" -e "
            RENAME TABLE syslog TO syslog_1;
        "
        
        # 创建新的 syslog 表
        mysql -u "$MYSQL_USER" "$MYSQL_DB" -e "
            CREATE TABLE syslog LIKE syslog_1;
        "
        
        log_message "Table 'syslog' renamed to 'syslog_1' and new syslog table created."
    else
        log_message "Table 'syslog' size is under 200MB ($SYSLOG_SIZE bytes), no action taken."
    fi
}

# 2. 检查昨天的表名，并重命名 syslog_1 为 syslog-YYYY-MM-DD-1
# 2. 检查昨天的表名，并重命名日志表
rename_old_log_tables() {
    for TABLE in "${LOG_TABLES[@]}"; do
        # 判断表是否存在
        TABLE_EXISTS=$(mysql -u "$MYSQL_USER" "$MYSQL_DB" -N -B -e "
            SELECT COUNT(*) 
            FROM information_schema.tables 
            WHERE table_schema='$MYSQL_DB' AND table_name='$TABLE';
        ")

        if [ "$TABLE_EXISTS" -eq 1 ]; then
            YESTERDAY_TABLE_NAME="${TABLE}_${YESTERDAY}"
            BACKUP_TABLE_NAME="${TABLE}_1"

            # 如果有备份表，先重命名
            BACKUP_TABLE_EXISTS=$(mysql -u "$MYSQL_USER" "$MYSQL_DB" -N -B -e "
                SELECT COUNT(*) 
                FROM information_schema.tables 
                WHERE table_schema='$MYSQL_DB' AND table_name='$BACKUP_TABLE_NAME';
            ")

            if [ "$BACKUP_TABLE_EXISTS" -eq 1 ]; then
                # 重命名现有备份表为带日期后缀的名称
                NEW_BACKUP_TABLE_NAME="${TABLE}_${YESTERDAY}_1"
                mysql -u "$MYSQL_USER" "$MYSQL_DB" -e "
                    RENAME TABLE $BACKUP_TABLE_NAME TO $NEW_BACKUP_TABLE_NAME;
                "
                log_message "Renamed $BACKUP_TABLE_NAME to $NEW_BACKUP_TABLE_NAME"
            fi

            # 重命名当前表
            mysql -u "$MYSQL_USER" "$MYSQL_DB" -e "
                RENAME TABLE $TABLE TO $YESTERDAY_TABLE_NAME;
                CREATE TABLE $TABLE LIKE $YESTERDAY_TABLE_NAME;
            "
            log_message "Renamed $TABLE to $YESTERDAY_TABLE_NAME"
        else
            log_message "Table $TABLE does not exist, skipping renaming."
        fi
    done
}

# 3. 清理过期日志表及其备份表
# syslog只保留30天内的日志表
# adminlog保留180天
cleanup_old_logs() {
    # 遍历所有日志表前缀
    for LOG_TABLE_PREFIX in "${LOG_TABLES[@]}"; do
        # 获取所有该前缀的日志表
        TABLES_TO_CLEAN=$(mysql -u "$MYSQL_USER" "$MYSQL_DB" -N -B -e "
            SELECT table_name
            FROM information_schema.tables
            WHERE table_schema='$MYSQL_DB' AND table_name LIKE '${LOG_TABLE_PREFIX}%';
        ")

        # 遍历所有日志表
        for TABLE in $TABLES_TO_CLEAN; do
            # 获取表名中的日期部分（假设表名形式为 <prefix>_YYYY_MM_DD 或 <prefix>）
            TABLE_DATE=$(echo "$TABLE" | sed -E 's/.*_([0-9]{4}_[0-9]{2}_[0-9]{2})/\1/')

            # 如果表名中没有日期部分，说明是今天的日志表，跳过
            if [[ "${TABLE_DATE}x" == "${TABLE}x" || "${TABLE_DATE}x" == "${TABLE}_1x" ]]; then
                continue
            fi

            if [ "${LOG_TABLE_PREFIX}x" == "syslogx" ]; then
                CLEANUP_DAYS=$(date -d "30 days ago" +%Y_%m_%d)
            else
                CLEANUP_DAYS=$(date -d "180 days ago" +%Y_%m_%d)
            fi
            # 如果表的日期小于30天前的日期，则删除日志表及其备份表
            if [[ "$TABLE_DATE" < "$CLEANUP_DAYS" ]]; then
                # 删除日志表
                mysql -u "$MYSQL_USER" "$MYSQL_DB" -e "
                    DROP TABLE IF EXISTS $TABLE;
                "
                log_message "Deleted old log table: ${TABLE}_${TABLE_DATE} (older than 30 days)"
                
                # 查找并删除备份表（<prefix>_YYYY_MM_DD_1）
                BACKUP_TABLE="${TABLE}_1"
                BACKUP_TABLE_EXISTS=$(mysql -u "$MYSQL_USER" "$MYSQL_DB" -N -B -e "
                    SELECT COUNT(*) 
                    FROM information_schema.tables 
                    WHERE table_schema='$MYSQL_DB' AND table_name='$BACKUP_TABLE';
                ")

                if [ "$BACKUP_TABLE_EXISTS" -eq 1 ]; then
                    mysql -u "$MYSQL_USER" "$MYSQL_DB" -e "
                        DROP TABLE IF EXISTS $BACKUP_TABLE;
                    "
                    log_message "Deleted old backup table: $BACKUP_TABLE (older than 30 days)"
                fi
            fi
        done
    done
}

# 4. 清理日志文件（只保留7天内的日志文件）
cleanup_old_log_files() {
    find "$LOG_DIR" -name "log_cleanup-*.log" -mtime +7 -exec rm -f {} \;
    log_message "Old log files (older than 7 days) cleaned."
}

# 5. 每天进行日志文件回滚（归档当天日志，清理旧文件）
rollback_log_files() {
    # 在日志回滚前记录一条日志，以便之后归档中有最后的记录
    log_message "Starting log file rollover..."
    
    # 将当前日志文件命名为当日归档日志
    if [ -f "$LOG_FILE" ]; then
        mv "$LOG_FILE" "$ARCHIVE_LOG_FILE"
    fi
    
    # 回滚后无需立即在新文件记录，以免干扰逻辑。若需记录，可在此使用 echo 在新文件中记录。
    # 清理过期的日志文件
    cleanup_old_log_files
}

# 主函数
main() {
    check_and_rename_table
    
    CURRENT_HOUR=$(date +%H)
    CURRENT_MINUTE=$(date +%M)

    # 在 23:57 至 00:02 之间执行，即：
    # 当小时为 23 时, 分钟 >= 57
    # 当小时为 00 时, 分钟 <= 02
    if { [ "$CURRENT_HOUR" -eq 23 ] && [ "$CURRENT_MINUTE" -ge 57 ]; } || \
    { [ "$CURRENT_HOUR" -eq 0 ] && [ "$CURRENT_MINUTE" -le 2 ]; }; then
        rename_old_log_tables
        cleanup_old_logs
        rollback_log_files
    fi
}

main
