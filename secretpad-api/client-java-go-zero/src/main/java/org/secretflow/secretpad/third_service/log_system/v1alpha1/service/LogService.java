package org.secretflow.secretpad.third_service.log_system.v1alpha1.service;

import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.GetLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.GetLogsResponse;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteLogsRequest;

public interface LogService {

    /**
     * 获取日志数据
     *
     * @param request 日志查询请求
     * @return 日志响应数据
     */
    GetLogsResponse getLogs(GetLogsRequest request);

    /**
     * 写入日志数据
     *
     * @param request 日志写入参数
     */
    void writeLogs(WriteLogsRequest request);
}


