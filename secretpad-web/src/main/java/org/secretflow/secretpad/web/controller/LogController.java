package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QuerySysLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QuerySysLogsResponse;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QueryAdminLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QueryAdminLogsResponse;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.service.LogService;
import org.secretflow.secretpad.common.annotation.resource.ApiResource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日志控制器
 */
@RestController
@RequestMapping("/api/v1alpha1")
public class LogController {
    
    private static final Logger logger = LoggerFactory.getLogger(LogController.class);
    
    @Autowired
    private LogService logService;
    
    @Value("${secretpad.node-id:}")
    private String localNodeId;
    
    /**
     * 日志查询接口
     *
     * @param request 日志查询请求
     * @return 日志响应数据
     */
    @PostMapping("/logs")
    @ApiResource(code = ApiResourceCodeConstants.LOG_SYSTEM)
    public ResponseEntity<?> getLogs(@RequestBody final QuerySysLogsRequest request) {
        try {
            // 设置查询条件，将当前节点ID作为查询条件
            if (request.getUserId() == null || request.getUserId().isEmpty()) {
                request.setUserId(localNodeId);
            }
            
            logger.debug("查询系统日志: userId={}, dateRange={}", request.getUserId(), request.getDateRange());
            final QuerySysLogsResponse response = logService.querySysLogs(request);
            return ResponseEntity.ok(response);
        } catch (final Exception ex) {
            logger.error("处理/logs请求时发生错误", ex);
            return ResponseEntity.status(500).body("获取日志失败。请稍后重试。");
        }
    }

    /**
     * 管理员日志查询接口
     *
     * @param request 管理员日志查询请求
     * @return 管理员日志响应数据
     */
    @PostMapping("/admin/logs")
    @ApiResource(code = ApiResourceCodeConstants.LOG_ADMIN)
    public ResponseEntity<?> getAdminLogs(@RequestBody final QueryAdminLogsRequest request) {
        try {
            // 设置查询条件，将当前节点ID作为查询条件
            if (request.getUserId() == null || request.getUserId().isEmpty()) {
                request.setUserId(localNodeId);
            }
            
            final QueryAdminLogsResponse response = logService.queryAdminLogs(request);
            return ResponseEntity.ok(response);
        } catch (final Exception ex) {
            logger.error("处理/admin/logs请求时发生错误", ex);
            return ResponseEntity.status(500).body("获取日志失败。请稍后重试。");
        }
    }
}

