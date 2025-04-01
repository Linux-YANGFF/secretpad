package org.secretflow.secretpad.third_service.log_system.v1alpha1.impl;

import java.util.ArrayList;

import org.secretflow.secretpad.third_service.goclient.GoApiClient;
import org.secretflow.secretpad.third_service.goclient.GoApiConfig.GoServiceEnum;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.GetLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.GetLogsResponse;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.goapi.WriteLogsRequest;
import org.secretflow.secretpad.third_service.log_system.v1alpha1.service.LogService;
import org.secretflow.v1alpha1.log.LogEntry;
import org.secretflow.v1alpha1.log.LogServiceGrpc;
import org.secretflow.v1alpha1.log.QueryLogsRequest;
import org.secretflow.v1alpha1.log.QueryLogsResponse;
import org.secretflow.v1alpha1.log.WriteLogRequest;
import org.secretflow.v1alpha1.log.WriteLogResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;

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
    public GetLogsResponse getLogs(final GetLogsRequest request) {
        return goApiClient.callGrpc(GoServiceEnum.LOG_SERVICE, channel -> {
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel);

            // 构造 gRPC 请求
            final QueryLogsRequest grpcRequest = QueryLogsRequest.newBuilder()
                    .setPage(request.getPage())
                    .setPageSize(request.getPageSize())
                    .setLevel(request.getLevel() != null ? request.getLevel() : "")
                    .setThread(request.getThread() != null ? request.getThread() : "")
                    .setLogger(request.getLogger() != null ? request.getLogger() : "")
                    .setMessage(request.getMessage() != null ? request.getMessage() : "")
                    .setTableId(request.getTableId())
                    .setDateRange(request.getDateRange() != null ? request.getDateRange() : "")
                    .setUserId(localNodeId)
                    .build();

            try {
                final QueryLogsResponse grpcResponse = stub.queryLogs(grpcRequest);
                // 检查 gRPC 响应是否为空
                if (grpcResponse == null) {
                    logger.warn("gRPC response is null for request: {}", grpcRequest);
                    return GetLogsResponse.error(-1, "Failed to fetch logs. Response is null.");
                }

                // 初始化返回数据对象
                final GetLogsResponse.Data data = new GetLogsResponse.Data();
                data.setLogs(new ArrayList<>());  // 初始化为空列表
                if (grpcResponse != null && grpcResponse.getLogsList() != null) {
                    grpcResponse.getLogsList().forEach(log ->
                        data.getLogs().add(new GetLogsResponse.LogEntry(
                            log.getTimestamp(),
                            log.getThread(),
                            log.getLevel(),
                            log.getLogger(),
                            log.getMessage(),
                            log.getTableId(),
                            localNodeId
                        ))
                    );
                } else {
                    logger.warn("gRPC response logs list is null for request: {}", grpcRequest);
                }

                data.setTotalCount(grpcResponse != null ? grpcResponse.getTotalCount() : 0);
                return GetLogsResponse.success(data);
            } catch (final io.grpc.StatusRuntimeException e) {
                // 处理 gRPC 调用异常
                logger.error("gRPC call failed: {}, Status: {}", e.getMessage(), e.getStatus());
                return GetLogsResponse.error(-2, "Failed to fetch logs due to gRPC error: " + e.getStatus());
            } catch (final Exception e) {
                // 捕获其他异常
                logger.error("Unexpected error during gRPC call: {}", e.getMessage(), e);
                return GetLogsResponse.error(-3, "Unexpected error occurred while fetching logs.");
            }
        });
    }

    @Override
    public void writeLogs(final WriteLogsRequest request) {
        goApiClient.callGrpc(GoServiceEnum.LOG_SERVICE, channel -> {
            final LogServiceGrpc.LogServiceBlockingStub stub = LogServiceGrpc.newBlockingStub(channel);
            final WriteLogRequest.Builder grpcRequestBuilder = WriteLogRequest.newBuilder();
            
            // 在这里处理 LogEntry
            request.getLogEntries().forEach(entry -> {
                LogEntry logEntry = LogEntry.newBuilder()
                    .setThread(entry.getThread())
                    .setLevel(entry.getLevel())
                    .setLogger(entry.getLogger())
                    .setMessage(entry.getMessage())
                    .setTableId(entry.getTableId())
                    .setUserId(localNodeId)
                    .build();
                grpcRequestBuilder.addLogEntries(logEntry);
            });

            final WriteLogResponse grpcResponse = stub.writeLog(grpcRequestBuilder.build());
            logger.info("Logs written successfully: {}", grpcResponse.getMessage());
            return null;
        });
    }

    public GoApiClient getGoApiClient() {
        return goApiClient;
    }

    /**
    @Override 
    public GetLogsResponse getLogs(GetLogsRequest request) {
        try {
            // 请求 Go 服务并获取响应
            GetLogsResponse response = goApiClient.post(
                    GoServiceEnum.LOG_SERVICE,
                    "/api/logs",
                    request,
                    GetLogsResponse.class,
                    null
            ).block();

            // 状态检查
            if (response.getStatus() == null || response.getStatus().getCode() != 0) {
                String errorMsg = response.getStatus() != null ? response.getStatus().getMsg() : "Unknown error";
                logger.error("Failed to fetch logs. Status: {}", errorMsg);
                return GetLogsResponse.error(response.getStatus().getCode(), errorMsg);
            }

            // 构建并返回成功响应
            GetLogsResponse finalResponse = GetLogsResponse.success(response.getData());
            finalResponse.getData().setTotalCount(response.getData().getTotalCount());

            return finalResponse;

        } catch (Exception ex) {
            logger.error("Failed to stream logs from Go API", ex);
            return GetLogsResponse.error(-1, "Failed to fetch logs. Please try again later.");
        }
    }

    @Override
    public void writeLogs(WriteLogsRequest request) {
        try {
            // 获取并发写入的日志数据
            Flux<WriteLogsRequest.LogEntry> logEntries = Flux.fromIterable(request.getLogEntries());
    
            // 并发提交日志到 Go 服务
            logEntries
                .flatMap(logEntry -> sendLogToGo(logEntry)) // 并发提交每一条日志
                .subscribe();  // 使用 subscribe 进行异步处理
            // 不关心结果，直接返回
        } catch (Exception ex) {
            // 只记录错误，不需要返回任何响应
            logger.error("Error occurred while writing logs: ", ex);
        }
    }

    public <T> Mono<T> post(GoServiceEnum serviceEnum, String path, Object requestBody, Class<T> responseType,
            Consumer<T> streamHandler) {
        return goApiClient.post(serviceEnum, path, requestBody, responseType, streamHandler);
    }

    public <T> Mono<T> get(GoServiceEnum serviceEnum, String path, Class<T> responseType) {
        return goApiClient.get(serviceEnum, path, responseType);
    }

    // 将日志发送到 Go 服务
    private Mono<Void> sendLogToGo(WriteLogsRequest.LogEntry logEntry) {
        Gson gson = new Gson(); // 使用 Gson 序列化为 JSON
        logger.info("Sending log entry to Go service: {}", gson.toJson(logEntry));
        return goApiClient.post(
                GoServiceEnum.LOG_SERVICE,
                "/api/logs/write", // Go 服务的日志写入接口
                logEntry,
                Void.class,  // 响应类型为 Void
                null
        ).then();
    }

    public GoApiClient getGoApiClient() {
        return goApiClient;
    }
    **/

}
