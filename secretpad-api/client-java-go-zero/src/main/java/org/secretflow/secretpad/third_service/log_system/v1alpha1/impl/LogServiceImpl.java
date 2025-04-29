package org.secretflow.secretpad.third_service.log_system.v1alpha1.impl;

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
import org.secretflow.v1alpha1.log.WriteLogResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.CollectionUtils;

@Service
public class LogServiceImpl implements LogService {
    @Value("${secretpad.node-id:}")
    private String localNodeId;

    private static final Logger logger = LoggerFactory.getLogger(LogServiceImpl.class);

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
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel);

            final org.secretflow.v1alpha1.log.QueryAdminLogsRequest.Builder grpcRequestBuilder =
                    org.secretflow.v1alpha1.log.QueryAdminLogsRequest.newBuilder()
                    .setPage(request.getPage())
                    .setPageSize(request.getPageSize());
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

            try {
                final org.secretflow.v1alpha1.log.QueryAdminLogsResponse grpcResponse =
                        stub.queryAdminLogs(grpcRequestBuilder.build());

                if (grpcResponse == null) {
                    logger.warn("gRPC queryAdminLogs response is null");
                    return QueryAdminLogsResponse.error(-1, "Failed to fetch admin logs. Response is null.");
                }

                QueryAdminLogsResponse.AdminLogData data = QueryAdminLogsResponse.AdminLogData.builder()
                        .logs(grpcResponse.getLogsList().stream().map(grpcLog ->
                                QueryAdminLogsResponse.AdminLogEntry.builder()
                                        .id(grpcLog.getId())
                                        .timestamp(grpcLog.getTimestamp())
                                        .thread(grpcLog.getThread())
                                        .level(grpcLog.getLevel())
                                        .logger(grpcLog.getLogger())
                                        .message(grpcLog.getMessage())
                                        .userId(localNodeId)
                                        .operationType(grpcLog.getOperationType())
                                        .resultStatus(grpcLog.getResultStatus())
                                        .clientIp(grpcLog.getClientIp())
                                        .module(grpcLog.getModule())
                                        .requestPath(grpcLog.getRequestPath())
                                        .requestParams(grpcLog.getRequestParams())
                                        .responseData(grpcLog.getResponseData())
                                        .sessionId(grpcLog.getSessionId())
                                        .build()
                        ).collect(Collectors.toList()))
                        .totalCount(grpcResponse.getTotalCount())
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
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel);

            final org.secretflow.v1alpha1.log.QuerySysLogsRequest.Builder grpcRequestBuilder =
                    org.secretflow.v1alpha1.log.QuerySysLogsRequest.newBuilder()
                    .setPage(request.getPage())
                    .setPageSize(request.getPageSize());
            if (request.getLevel() != null) grpcRequestBuilder.setLevel(request.getLevel());
            if (request.getThread() != null) grpcRequestBuilder.setThread(request.getThread());
            if (request.getLogger() != null) grpcRequestBuilder.setLogger(request.getLogger());
            if (request.getMessage() != null) grpcRequestBuilder.setMessage(request.getMessage());
            if (request.getDateRange() != null) grpcRequestBuilder.setDateRange(request.getDateRange());
            grpcRequestBuilder.setUserId(localNodeId);

            try {
                final org.secretflow.v1alpha1.log.QuerySysLogsResponse grpcResponse =
                        stub.querySysLogs(grpcRequestBuilder.build());

                if (grpcResponse == null) {
                    logger.warn("gRPC querySysLogs response is null");
                    return QuerySysLogsResponse.error(-1, "Failed to fetch system logs. Response is null.");
                }

                QuerySysLogsResponse.SysLogData data = QuerySysLogsResponse.SysLogData.builder()
                        .logs(grpcResponse.getLogsList().stream().map(grpcLog ->
                                QuerySysLogsResponse.SysLogEntry.builder()
                                        .timestamp(grpcLog.getTimestamp())
                                        .thread(grpcLog.getThread())
                                        .level(grpcLog.getLevel())
                                        .logger(grpcLog.getLogger())
                                        .message(grpcLog.getMessage())
                                        .userId(localNodeId)
                                        .build()
                        ).collect(Collectors.toList()))
                        .totalCount(grpcResponse.getTotalCount())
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
    public WriteLogResponse writeAdminLogs(final WriteAdminLogRequest request) {
        if (request == null || CollectionUtils.isEmpty(request.getLogEntries())) {
            logger.warn("writeAdminLogs called with empty or null entries.");
            return WriteLogResponse.newBuilder().setStatus("success").setMessage("No admin logs provided to write").build();
        }
        return goApiClient.callGrpc(GoServiceEnum.LOG_SERVICE, channel -> {
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel);
            final org.secretflow.v1alpha1.log.WriteAdminLogRequest.Builder grpcRequestBuilder =
                    org.secretflow.v1alpha1.log.WriteAdminLogRequest.newBuilder();

            request.getLogEntries().forEach(entry -> {
                org.secretflow.v1alpha1.log.AdminLogEntry.Builder grpcEntryBuilder =
                        org.secretflow.v1alpha1.log.AdminLogEntry.newBuilder();
                if (entry.getTimestamp() != null) grpcEntryBuilder.setTimestamp(entry.getTimestamp());
                if (entry.getThread() != null) grpcEntryBuilder.setThread(entry.getThread());
                if (entry.getLevel() != null) grpcEntryBuilder.setLevel(entry.getLevel());
                if (entry.getLogger() != null) grpcEntryBuilder.setLogger(entry.getLogger());
                if (entry.getMessage() != null) grpcEntryBuilder.setMessage(entry.getMessage());
                if (entry.getOperationType() != null) grpcEntryBuilder.setOperationType(entry.getOperationType());
                if (entry.getResultStatus() != null) grpcEntryBuilder.setResultStatus(entry.getResultStatus());
                if (entry.getClientIp() != null) grpcEntryBuilder.setClientIp(entry.getClientIp());
                if (entry.getModule() != null) grpcEntryBuilder.setModule(entry.getModule());
                if (entry.getRequestPath() != null) grpcEntryBuilder.setRequestPath(entry.getRequestPath());
                if (entry.getRequestParams() != null) grpcEntryBuilder.setRequestParams(entry.getRequestParams());
                if (entry.getResponseData() != null) grpcEntryBuilder.setResponseData(entry.getResponseData());
                if (entry.getSessionId() != null) grpcEntryBuilder.setSessionId(entry.getSessionId());
                grpcEntryBuilder.setUserId(localNodeId);

                grpcRequestBuilder.addLogEntries(grpcEntryBuilder.build());
            });

            final WriteLogResponse grpcResponse = stub.writeAdminLog(grpcRequestBuilder.build());
            logger.info("Admin logs written via gRPC: {}", grpcResponse.getMessage());
            return grpcResponse;
        });
    }

    @Override
    public WriteLogResponse writeSysLogs(final WriteSysLogRequest request) {
        if (request == null || CollectionUtils.isEmpty(request.getLogEntries())) {
            logger.warn("writeSysLogs called with empty or null entries.");
            return WriteLogResponse.newBuilder().setStatus("success").setMessage("No system logs provided to write").build();
        }
        return goApiClient.callGrpc(GoServiceEnum.LOG_SERVICE, channel -> {
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel);
            final org.secretflow.v1alpha1.log.WriteSysLogRequest.Builder grpcRequestBuilder =
                    org.secretflow.v1alpha1.log.WriteSysLogRequest.newBuilder();

            request.getLogEntries().forEach(entry -> {
                org.secretflow.v1alpha1.log.SysLogEntry.Builder grpcEntryBuilder =
                        org.secretflow.v1alpha1.log.SysLogEntry.newBuilder();
                if (entry.getThread() != null) grpcEntryBuilder.setThread(entry.getThread());
                if (entry.getLevel() != null) grpcEntryBuilder.setLevel(entry.getLevel());
                if (entry.getLogger() != null) grpcEntryBuilder.setLogger(entry.getLogger());
                if (entry.getMessage() != null) grpcEntryBuilder.setMessage(entry.getMessage());
                grpcEntryBuilder.setUserId(localNodeId);

                grpcRequestBuilder.addLogEntries(grpcEntryBuilder.build());
            });

            final WriteLogResponse grpcResponse = stub.writeSysLog(grpcRequestBuilder.build());
            logger.info("System logs written via gRPC: {}", grpcResponse.getMessage());
            return grpcResponse;
        });
    }

    public GoApiClient getGoApiClient() {
        return goApiClient;
    }
}
