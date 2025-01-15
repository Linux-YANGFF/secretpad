package org.secretflow.secretpad.third_service.goclient;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.secretflow.secretpad.third_service.goclient.GoApiConfig.GoServiceEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;

@Component
public class GrpcChannelFactory {

    private static final Logger logger = LoggerFactory.getLogger(GrpcChannelFactory.class);

    private final GoApiConfig goApiConfig;
    private final Map<GoServiceEnum, ManagedChannel> channelCache = new ConcurrentHashMap<>();

    public GrpcChannelFactory(final GoApiConfig goApiConfig) {
        this.goApiConfig = goApiConfig;
    }

    /**
     * 获取或创建 gRPC 通道
     *
     * @param serviceEnum 服务枚举
     * @return ManagedChannel
     */
    public ManagedChannel getChannel(final GoServiceEnum serviceEnum) {
        return channelCache.computeIfAbsent(serviceEnum, key -> {
            final String baseUrl = goApiConfig.getBaseUrl(serviceEnum);
            final String[] hostPort = baseUrl.split(":");
            if (hostPort.length != 2) {
                throw new IllegalArgumentException("Invalid gRPC base URL: " + baseUrl);
            }
            final String host = hostPort[0];
            final int port = Integer.parseInt(hostPort[1]);
            logger.info("Creating gRPC channel for service {} at {}:{}", serviceEnum, host, port);
            return ManagedChannelBuilder.forAddress(host, port)
                    .usePlaintext() // 使用非加密连接
                    .build();
        });
    }

    /**
     * 关闭所有缓存的通道
     */
    public void shutdownAll() {
        channelCache.forEach((key, channel) -> {
            try {
                channel.shutdown();
                logger.info("Shutdown gRPC channel for service: {}", key);
            } catch (final Exception e) {
                logger.error("Error shutting down gRPC channel for service {}: {}", key, e.getMessage(), e);
            }
        });
    }
}
