package org.secretflow.secretpad.third_service.goclient;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import org.secretflow.secretpad.third_service.goclient.GoApiConfig.GoServiceEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import reactor.core.publisher.Mono;


@Component
public class GoApiClient {

    @FunctionalInterface
    public interface GrpcCall<T> {
        T call(ManagedChannel channel) throws Exception;
    }

    private static final Logger logger = LoggerFactory.getLogger(GoApiClient.class);
    private final GoApiConfig goApiConfig;
    private final Map<GoServiceEnum, ManagedChannel> grpcChannelCache = new ConcurrentHashMap<>();

    public GoApiClient(final GoApiConfig goApiConfig) {
        this.goApiConfig = goApiConfig;
    }


    //  * 通用 POST 请求方法
    //  *
    //  * @param serviceEnum 服务枚举
    //  * @param path        接口路径
    //  * @param requestBody 请求体
    //  * @param responseType 响应类型
    //  * @param <T>         响应类型泛型
    //  * @return 响应结果
    //  */
    public <T> Mono<T> post(final GoServiceEnum serviceEnum, final String path, final Object requestBody, final Class<T> responseType, final Consumer<T> streamHandler) {
        final WebClient.RequestBodySpec requestSpec = getWebClient(serviceEnum)
                .post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON);
    
        if (streamHandler == null) {
            // 单次响应处理，返回完整的对象
            return requestSpec.bodyValue(requestBody)
                    .retrieve()
                    .bodyToMono(responseType)
                    .doOnSuccess(response -> logger.info("POST [{}{}] succeeded: {}", goApiConfig.getBaseUrl(serviceEnum), path, response))
                    .doOnError(WebClientResponseException.class, ex -> {
                        logger.error("POST [{}{}] failed with status {}: {}", goApiConfig.getBaseUrl(serviceEnum), path, ex.getStatusCode(), ex.getResponseBodyAsString());
                    })
                    .doOnError(Throwable.class, ex -> {
                        logger.error("Unexpected error during POST [{}{}]: {}", goApiConfig.getBaseUrl(serviceEnum), path, ex.getMessage(), ex);
                    });
        } else {
            // 流式响应处理
            return requestSpec.bodyValue(requestBody)
                    .retrieve()
                    .bodyToFlux(responseType)
                    .doOnSubscribe(subscription -> logger.info("POST [{}{}] with streaming started", goApiConfig.getBaseUrl(serviceEnum), path))
                    .doOnNext(response -> {
                        logger.info("Received streaming data: {}", response);
                        streamHandler.accept(response);
                    })
                    .doOnError(WebClientResponseException.class, ex -> {
                        logger.error("POST [{}{}] with streaming failed with status {}: {}", goApiConfig.getBaseUrl(serviceEnum), path, ex.getStatusCode(), ex.getResponseBodyAsString());
                    })
                    .doOnError(Throwable.class, ex -> {
                        logger.error("Unexpected error during POST [{}{}] with streaming: {}", goApiConfig.getBaseUrl(serviceEnum), path, ex.getMessage(), ex);
                    })
                    .doOnComplete(() -> logger.info("POST [{}{}] with streaming completed", goApiConfig.getBaseUrl(serviceEnum), path))
                    .then(Mono.empty()); // 返回 Mono<Void>
        }
    }
    
    /**
     * 通用 GET 请求方法
     *
     * @param serviceEnum 服务枚举
     * @param path        接口路径
     * @param responseType 响应类型
     * @param <T>         响应类型泛型
     * @return 响应结果
     */
    public <T> Mono<T> get(final GoServiceEnum serviceEnum, final String path, final Class<T> responseType) {
        final WebClient webClient = getWebClient(serviceEnum);
        return webClient.get()
                .uri(path)
                .retrieve()
                .bodyToMono(responseType)
                .doOnSuccess(response -> logger.info("GET [{}{}] succeeded: {}", goApiConfig.getBaseUrl(serviceEnum), path, response))
                .doOnError(WebClientResponseException.class, ex -> {
                    logger.error("GET [{}{}] failed with status {}: {}", goApiConfig.getBaseUrl(serviceEnum), path, ex.getStatusCode(), ex.getResponseBodyAsString());
                })
                .doOnError(Throwable.class, ex -> {
                    logger.error("Unexpected error during GET [{}{}]: {}", goApiConfig.getBaseUrl(serviceEnum), path, ex.getMessage(), ex);
                });
    }

    /**
     * 通用 gRPC 服务调用
     *
     * @param serviceEnum 服务枚举
     * @param grpcCall    gRPC 调用逻辑
     * @param <T>         返回类型
     * @return 返回结果
     */
    public <T> T callGrpc(final GoServiceEnum serviceEnum, final GrpcCall<T> grpcCall) {
        final ManagedChannel channel = getGrpcChannel(serviceEnum);
        try {
            return grpcCall.call(channel);
        } catch (final io.grpc.StatusRuntimeException e) {
            // 处理 gRPC 特定错误
            switch (e.getStatus().getCode()) {
                case NOT_FOUND:
                    logger.error("Service not found: {}", e.getMessage());
                    throw new RuntimeException("Service not available", e);
                case UNAVAILABLE:
                    logger.error("Service unavailable: {}", e.getMessage());
                    throw new RuntimeException("Service temporarily unavailable", e);
                case DEADLINE_EXCEEDED:
                    logger.error("Request timeout: {}", e.getMessage());
                    throw new RuntimeException("Request timed out", e);
                default:
                    logger.error("gRPC error: {}", e.getMessage());
                    throw new RuntimeException("Unknown gRPC error", e);
            }
        } catch (final Exception e) {
            logger.error("Error calling gRPC service {}: {}", serviceEnum, e.getMessage(), e);
            throw new RuntimeException("Failed to call gRPC service: " + serviceEnum, e);
        }
    }

    /**
     * 关闭所有 gRPC 通道
     */
    public void shutdownGrpcChannels() {
        grpcChannelCache.values().forEach(channel -> {
            try {
                channel.shutdown();
                logger.info("gRPC channel shutdown successfully.");
            } catch (final Exception e) {
                logger.error("Error occurred while shutting down gRPC channel: {}", e.getMessage(), e);
            }
        });
    }

    /**
     * 获取指定服务的 WebClient
     *
     * @param serviceEnum 服务枚举
     * @return WebClient 实例
     */
    private WebClient getWebClient(final GoServiceEnum serviceEnum) {
        final String baseUrl = goApiConfig.getBaseUrl(serviceEnum);
        return WebClient.builder()
                .baseUrl(baseUrl)
                .build();
    }

    /**
     * 获取指定服务的 gRPC 通道
     *
     * @param serviceEnum 服务枚举
     * @return ManagedChannel
     */
    private ManagedChannel getGrpcChannel(final GoServiceEnum serviceEnum) {
        return grpcChannelCache.computeIfAbsent(serviceEnum, key -> {
            final String baseUrl = goApiConfig.getBaseUrl(serviceEnum);
            final String host;
            final int port;
            
            try {
                // 处理带协议的URL格式 (如: http://localhost:50052)
                if (baseUrl.startsWith("http://") || baseUrl.startsWith("https://")) {
                    final String urlWithoutProtocol = baseUrl.replaceFirst("^https?://", "");
                    final String[] hostPort = urlWithoutProtocol.split(":");
                    if (hostPort.length != 2) {
                        throw new IllegalArgumentException("Invalid gRPC URL format: " + baseUrl + ". Expected format: [protocol://]host:port");
                    }
                    host = hostPort[0];
                    port = Integer.parseInt(hostPort[1]);
                } else {
                    // 处理纯host:port格式 (如: localhost:50052)
                    final String[] hostPort = baseUrl.split(":");
                    if (hostPort.length != 2) {
                        throw new IllegalArgumentException("Invalid gRPC URL format: " + baseUrl + ". Expected format: host:port");
                    }
                    host = hostPort[0];
                    port = Integer.parseInt(hostPort[1]);
                }

                logger.info("Creating new gRPC channel for service: {} at {}:{}", serviceEnum, host, port);
                return ManagedChannelBuilder.forAddress(host, port)
                        .usePlaintext() // 使用非加密连接
                        .build();
            } catch (final NumberFormatException e) {
                throw new IllegalArgumentException("Invalid port number in gRPC URL: " + baseUrl, e);
            } catch (final Exception e) {
                logger.error("Failed to create gRPC channel for service {} with URL {}: {}", serviceEnum, baseUrl, e.getMessage());
                throw new RuntimeException("Failed to create gRPC channel for service: " + serviceEnum, e);
            }
        });
    }
}
