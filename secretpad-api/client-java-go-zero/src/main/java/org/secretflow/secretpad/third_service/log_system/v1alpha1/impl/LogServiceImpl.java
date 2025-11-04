package org.secretflow.secretpad.third_service.log_system.v1alpha1.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.secretflow.secretpad.third_service.goclient.GoApiClient;
import org.secretflow.secretpad.third_service.goclient.GoApiConfig.GoServiceEnum;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QueryAdminLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QueryAdminLogsResponse;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QuerySysLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.QuerySysLogsResponse;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteAdminLogRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteSysLogRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.service.LogService;

import org.secretflow.v1alpha1.log.LogServiceGrpc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.CollectionUtils;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ForwardingClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.stub.MetadataUtils;

@Service
public class LogServiceImpl implements LogService {
    @Value("${secretpad.node-id:}")
    private String localNodeId;

    private static final Logger logger = LoggerFactory.getLogger(LogServiceImpl.class);
    private static final Metadata.Key<String> TENANT_HEADER_KEY = Metadata.Key.of("x-tenant-id", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> TOKEN_HEADER_KEY = Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private static final String DEFAULT_TENANT_ID = "default";

    public static Logger getLogger() {
        return logger;
    }

    private final GoApiClient goApiClient;

    public LogServiceImpl(final GoApiClient goApiClient) {
        this.goApiClient = goApiClient;
    }

    @Override
    public QueryAdminLogsResponse queryAdminLogs(final QueryAdminLogsRequest request) {
        return goApiClient.callGrpc(GoServiceEnum.LOG_SERVICE, channel -> {
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel)
                    .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(buildTenantMetadata()));

            final org.secretflow.v1alpha1.log.QueryAdminLogsRequest.Builder grpcRequestBuilder =
                    org.secretflow.v1alpha1.log.QueryAdminLogsRequest.newBuilder()
                    .setPage(request.getPage())
                    .setPageSize(request.getPageSize());
            grpcRequestBuilder.setTenantId(getEffectiveTenantId());
            if (request.getLevel() != null) grpcRequestBuilder.setLevel(request.getLevel());
            if (request.getThread() != null) grpcRequestBuilder.setThread(request.getThread());
            if (request.getLogger() != null) grpcRequestBuilder.setLogger(request.getLogger());
            if (request.getMessage() != null) grpcRequestBuilder.setMessage(request.getMessage());
            if (request.getDateRange() != null) grpcRequestBuilder.setDateRange(request.getDateRange());
            if (request.getOperationType() != null) grpcRequestBuilder.setOperationType(request.getOperationType());
            if (request.getResultStatus() != null) grpcRequestBuilder.setResultStatus(request.getResultStatus());
            if (request.getClientIp() != null) grpcRequestBuilder.setClientIp(request.getClientIp());
            if (request.getModule() != null) grpcRequestBuilder.setModule(request.getModule());
            if (request.getRequestPath() != null) grpcRequestBuilder.setRequestPath(request.getRequestPath());
            if (request.getSessionId() != null) grpcRequestBuilder.setSessionId(request.getSessionId());
            if (request.getUserId() != null) grpcRequestBuilder.setUserId(request.getUserId());

            try {
                final org.secretflow.v1alpha1.log.QueryAdminLogsResponse grpcResponse =
                        stub.queryAdminLogs(grpcRequestBuilder.build());

                if (grpcResponse == null) {
                    logger.warn("gRPC queryAdminLogs response is null");
                    return QueryAdminLogsResponse.error(-1, "Failed to fetch admin logs. Response is null.");
                }

                List<QueryAdminLogsResponse.AdminLogEntry> logEntries = new ArrayList<>();
                
                // 转换每个日志条目
                for (org.secretflow.v1alpha1.log.AdminLog grpcLog : grpcResponse.getLogsList()) {
                    QueryAdminLogsResponse.AdminLogEntry entry = QueryAdminLogsResponse.AdminLogEntry.builder()
                            .id(grpcLog.getId()) // 从gRPC响应中获取日志ID
                            .timestamp(String.valueOf(grpcLog.getTimestamp()))
                            .thread(grpcLog.getThread())
                            .level(grpcLog.getLevel())
                            .logger(grpcLog.getLogger())
                            .message(grpcLog.getMessage())
                            .userId(grpcLog.getUserId())
                            .operationType(grpcLog.getOperationType())
                            .resultStatus(grpcLog.getResultStatus())
                            .clientIp(grpcLog.getClientIp())
                            .module(grpcLog.getModule())
                            .requestPath(grpcLog.getRequestPath())
                            .requestParams(grpcLog.getRequestParams())
                            .responseData(grpcLog.getResponseData())
                            .sessionId(grpcLog.getSessionId())
                            .build();
                    logEntries.add(entry);
                }

                QueryAdminLogsResponse.AdminLogData data = QueryAdminLogsResponse.AdminLogData.builder()
                        .logs(logEntries)
                        .totalCount((int)grpcResponse.getTotal())
                        .build();

                return QueryAdminLogsResponse.success(data);

            } catch (final io.grpc.StatusRuntimeException e) {
                logger.error("gRPC queryAdminLogs call failed: {}, Status: {}", e.getMessage(), e.getStatus());
                return QueryAdminLogsResponse.error(-2, "Failed to fetch admin logs due to gRPC error: " + e.getStatus());
            } catch (final Exception e) {
                logger.error("Unexpected error during queryAdminLogs gRPC call: {}", e.getMessage(), e);
                return QueryAdminLogsResponse.error(-3, "Unexpected error occurred while fetching admin logs.");
            }
        });
    }

    @Override
    public QuerySysLogsResponse querySysLogs(final QuerySysLogsRequest request) {
        return goApiClient.callGrpc(GoServiceEnum.LOG_SERVICE, channel -> {
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel)
                    .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(buildTenantMetadata()));

            final org.secretflow.v1alpha1.log.QuerySysLogsRequest.Builder grpcRequestBuilder =
                    org.secretflow.v1alpha1.log.QuerySysLogsRequest.newBuilder()
                    .setPage(request.getPage())
                    .setPageSize(request.getPageSize());
            grpcRequestBuilder.setTenantId(getEffectiveTenantId());
            if (request.getLevel() != null) grpcRequestBuilder.setLevel(request.getLevel());
            if (request.getThread() != null) grpcRequestBuilder.setThread(request.getThread());
            if (request.getLogger() != null) grpcRequestBuilder.setLogger(request.getLogger());
            if (request.getMessage() != null) grpcRequestBuilder.setMessage(request.getMessage());
            if (request.getDateRange() != null) grpcRequestBuilder.setDateRange(request.getDateRange());
            if (request.getUserId() != null) grpcRequestBuilder.setUserId(request.getUserId());

            try {
                final org.secretflow.v1alpha1.log.QuerySysLogsResponse grpcResponse =
                        stub.querySysLogs(grpcRequestBuilder.build());

                if (grpcResponse == null) {
                    logger.warn("gRPC querySysLogs response is null");
                    return QuerySysLogsResponse.error(-1, "Failed to fetch system logs. Response is null.");
                }

                List<QuerySysLogsResponse.SysLogEntry> logEntries = new ArrayList<>();
                
                // 转换每个日志条目
                for (org.secretflow.v1alpha1.log.SysLog grpcLog : grpcResponse.getLogsList()) {
                    QuerySysLogsResponse.SysLogEntry entry = QuerySysLogsResponse.SysLogEntry.builder()
                            .id(grpcLog.getId())
                            .timestamp(String.valueOf(grpcLog.getTimestamp()))
                            .thread(grpcLog.getThread())
                            .level(grpcLog.getLevel())
                            .logger(grpcLog.getLogger())
                            .message(grpcLog.getMessage())
                            .userId(grpcLog.getUserId())
                            .build();
                    logEntries.add(entry);
                }

                QuerySysLogsResponse.SysLogData data = QuerySysLogsResponse.SysLogData.builder()
                        .logs(logEntries)
                        .totalCount((int)grpcResponse.getTotal())
                        .build();

                return QuerySysLogsResponse.success(data);

            } catch (final io.grpc.StatusRuntimeException e) {
                logger.error("gRPC querySysLogs call failed: {}, Status: {}", e.getMessage(), e.getStatus());
                return QuerySysLogsResponse.error(-2, "Failed to fetch system logs due to gRPC error: " + e.getStatus());
            } catch (final Exception e) {
                logger.error("Unexpected error during querySysLogs gRPC call: {}", e.getMessage(), e);
                return QuerySysLogsResponse.error(-3, "Unexpected error occurred while fetching system logs.");
            }
        });
    }

    @Override
    public org.secretflow.v1alpha1.log.WriteAdminLogResponse writeAdminLogs(final WriteAdminLogRequest request) {
        if (request == null || CollectionUtils.isEmpty(request.getLogEntries())) {
            logger.warn("writeAdminLogs called with empty or null entries.");
            return org.secretflow.v1alpha1.log.WriteAdminLogResponse.newBuilder()
                .setSuccess(true)
                .setError("No admin logs provided to write")
                .build();
        }
        return goApiClient.callGrpc(GoServiceEnum.LOG_SERVICE, channel -> {
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel)
                    .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(buildTenantMetadata()));
            
            // 从批量请求中获取第一个日志条目进行处理
            WriteAdminLogRequest.AdminLogEntry entry = request.getLogEntries().get(0);
            
            // 创建单条日志请求
            org.secretflow.v1alpha1.log.AdminLog.Builder logBuilder = org.secretflow.v1alpha1.log.AdminLog.newBuilder();
            logBuilder.setTenantId(getEffectiveTenantId());
            
            // 标准化日志级别
            String level = normalizeLogLevel(entry.getLevel());
            if (level == null || level.isEmpty()) {
                level = "INFO"; // 默认级别
            }
            
            // 设置基本字段，确保字段名称与proto定义一致
            logBuilder.setThread(entry.getThread() != null ? entry.getThread() : "");
            logBuilder.setLevel(level);
            logBuilder.setLogger(entry.getLogger() != null ? entry.getLogger() : "");
            logBuilder.setMessage(entry.getMessage() != null ? entry.getMessage() : "");
            
            // 用户ID - 必填
            logBuilder.setUserId(entry.getUserId() != null ? entry.getUserId() : localNodeId);
            
            // 设置其他重要字段，与proto定义匹配
            if (entry.getOperationType() != null) {
                logBuilder.setOperationType(entry.getOperationType());
            } else {
                logBuilder.setOperationType("UNKNOWN");
            }
            
            if (entry.getResultStatus() != null) {
                logBuilder.setResultStatus(entry.getResultStatus());
            } else {
                logBuilder.setResultStatus("UNKNOWN");
            }
            
            if (entry.getClientIp() != null) logBuilder.setClientIp(entry.getClientIp());
            if (entry.getModule() != null) logBuilder.setModule(entry.getModule());
            if (entry.getRequestPath() != null) logBuilder.setRequestPath(entry.getRequestPath());
            
            // 设置可选字段
            if (entry.getRequestParams() != null) {
                String params = entry.getRequestParams();
                if (params.length() > 1000) {
                    params = params.substring(0, 1000);
                    logger.warn("RequestParams too long, truncated to 1000 chars");
                }
                logBuilder.setRequestParams(params);
            }
            
            if (entry.getResponseData() != null) {
                String respData = entry.getResponseData();
                if (respData.length() > 1000) {
                    respData = respData.substring(0, 1000);
                    logger.warn("ResponseData too long, truncated to 1000 chars");
                }
                logBuilder.setResponseData(respData);
            }
            
            if (entry.getSessionId() != null && entry.getSessionId().length() <= 100) {
                logBuilder.setSessionId(entry.getSessionId());
            }
            
            // 创建WriteAdminLogRequest
            org.secretflow.v1alpha1.log.WriteAdminLogRequest grpcRequest = 
                org.secretflow.v1alpha1.log.WriteAdminLogRequest.newBuilder()
                .setLog(logBuilder.build())
                .build();

            try {
                final org.secretflow.v1alpha1.log.WriteAdminLogResponse grpcResponse = stub.writeAdminLog(grpcRequest);
                logger.info("Admin logs written via gRPC: {}", grpcResponse.getError());
                return grpcResponse;
            } catch (Exception e) {
                logger.error("Failed to write admin logs: {}", e.getMessage(), e);
                return org.secretflow.v1alpha1.log.WriteAdminLogResponse.newBuilder()
                    .setSuccess(false)
                    .setError("Error writing admin logs: " + e.getMessage())
                    .build();
            }
        });
    }

    @Override
    public org.secretflow.v1alpha1.log.WriteSysLogResponse writeSysLogs(final WriteSysLogRequest request) {
        if (request == null || CollectionUtils.isEmpty(request.getLogEntries())) {
            logger.warn("writeSysLogs called with empty or null entries.");
            return org.secretflow.v1alpha1.log.WriteSysLogResponse.newBuilder()
                .setSuccess(true)
                .setError("No system logs provided to write")
                .build();
        }
        return goApiClient.callGrpc(GoServiceEnum.LOG_SERVICE, channel -> {
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel)
                    .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(buildTenantMetadata()));
            
            // 从批量请求中获取第一个日志条目进行处理
            WriteSysLogRequest.SysLogEntry entry = request.getLogEntries().get(0);
            
            // 创建单条日志对象
            org.secretflow.v1alpha1.log.SysLog.Builder logBuilder = org.secretflow.v1alpha1.log.SysLog.newBuilder();
            logBuilder.setTenantId(getEffectiveTenantId());
            
            // 标准化日志级别
            String level = normalizeLogLevel(entry.getLevel());
            if (level == null || level.isEmpty()) {
                level = "INFO"; // 默认级别
            }
            
            // 设置必要字段
            logBuilder.setThread(entry.getThread() != null ? entry.getThread() : "");
            logBuilder.setLevel(level);
            logBuilder.setLogger(entry.getLogger() != null ? entry.getLogger() : "");
            logBuilder.setMessage(entry.getMessage() != null ? entry.getMessage() : "");
            
            // 设置用户ID
            logBuilder.setUserId(entry.getUserId() != null ? entry.getUserId() : localNodeId);
            
            // 设置其他必要字段
            String eventType = entry.getEventType();
            if (eventType == null || eventType.isEmpty()) {
                eventType = "SYSTEM";
            }
            logBuilder.setEventType(eventType);
            
            // 如果有设置，则添加其他字段
            if (entry.getErrorCode() != null) logBuilder.setErrorCode(entry.getErrorCode());
            if (entry.getClientIp() != null) logBuilder.setClientIp(entry.getClientIp());
            if (entry.getRequestPath() != null) logBuilder.setRequestPath(entry.getRequestPath());
            if (entry.getStackTrace() != null) logBuilder.setStackTrace(entry.getStackTrace());
            
            String serviceName = entry.getServiceName();
            if (serviceName == null || serviceName.isEmpty()) {
                serviceName = "secretpad";
            }
            logBuilder.setServiceName(serviceName);
            
            if (entry.getHostInfo() != null) logBuilder.setHostInfo(entry.getHostInfo());
            if (entry.getTraceId() != null) logBuilder.setTraceId(entry.getTraceId());
            if (entry.getResourceUsage() != null) logBuilder.setResourceUsage(entry.getResourceUsage());

            // 创建WriteSysLogRequest
            org.secretflow.v1alpha1.log.WriteSysLogRequest grpcRequest = 
                org.secretflow.v1alpha1.log.WriteSysLogRequest.newBuilder()
                .setLog(logBuilder.build())
                .build();

            try {
                final org.secretflow.v1alpha1.log.WriteSysLogResponse grpcResponse = stub.writeSysLog(grpcRequest);
                logger.info("System logs written via gRPC: {}", grpcResponse.getError());
                return grpcResponse;
            } catch (Exception e) {
                logger.error("Failed to write system logs: {}", e.getMessage(), e);
                return org.secretflow.v1alpha1.log.WriteSysLogResponse.newBuilder()
                    .setSuccess(false)
                    .setError("Error writing system logs: " + e.getMessage())
                    .build();
            }
        });
    }
    
    /**
     * 标准化日志级别，确保符合数据库枚举类型
     */
    private String normalizeLogLevel(String level) {
        if (level == null || level.isEmpty()) {
            return "INFO"; // 默认级别
        }
        
        String upperLevel = level.toUpperCase();
        // 确保只接受有效的枚举值
        if (upperLevel.equals("DEBUG") || upperLevel.equals("INFO") || 
            upperLevel.equals("WARN") || upperLevel.equals("ERROR")) {
            return upperLevel;
        } else {
            // 对于其他值，映射到最接近的
            if (upperLevel.contains("WARN")) return "WARN";
            if (upperLevel.contains("ERR")) return "ERROR";
            if (upperLevel.contains("DEBUG")) return "DEBUG";
            return "INFO"; // 默认情况
        }
    }

    public GoApiClient getGoApiClient() {
        return goApiClient;
    }

    /**
     * 构建认证元数据（包含租户ID和Token）
     */
    private Metadata buildAuthMetadata() {
        Metadata metadata = new Metadata();
        
        // 添加租户ID
        metadata.put(TENANT_HEADER_KEY, getEffectiveTenantId());
        
        // 添加Token认证
        String token = goApiClient.getGoApiConfig().getToken();
        if (token != null && !token.isEmpty()) {
            // 如果token已包含"Bearer "前缀，直接使用；否则添加前缀
            if (!token.startsWith("Bearer ")) {
                token = "Bearer " + token;
            }
            metadata.put(TOKEN_HEADER_KEY, token);
            logger.debug("Added authorization token for tenant: {}", getEffectiveTenantId());
        }
        
        return metadata;
    }
    
    /**
     * @deprecated Use buildAuthMetadata() instead
     */
    @Deprecated
    private Metadata buildTenantMetadata() {
        return buildAuthMetadata();
    }

    private String getEffectiveTenantId() {
        if (localNodeId != null && !localNodeId.isEmpty()) {
            return localNodeId;
        }
        return DEFAULT_TENANT_ID;
    }
}
