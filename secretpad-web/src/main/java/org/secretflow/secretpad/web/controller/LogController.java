package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QuerySysLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QuerySysLogsResponse;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.service.LogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class LogController {

    private static final Logger logger = LoggerFactory.getLogger(LogController.class);

    private final LogService logService;

    public LogController(final LogService logService) {
        this.logService = logService;
    }

    /**
     * 日志查询接口
     *
     * @param request 日志查询请求
     * @return 日志响应数据
     */
    @PostMapping("/logs")
    public ResponseEntity<?> getLogs(@RequestBody final QuerySysLogsRequest request) {
        try {
            final QuerySysLogsResponse response = logService.querySysLogs(request);
            return ResponseEntity.ok(response);
        } catch (final Exception ex) {
            logger.error("Error occurred while processing /logs request", ex);
            return ResponseEntity.status(500).body("Failed to fetch logs. Please try again later.");
        }
    }
}

