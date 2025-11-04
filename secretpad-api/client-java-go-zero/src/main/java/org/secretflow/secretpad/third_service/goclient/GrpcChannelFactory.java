package org.secretflow.secretpad.third_service.goclient;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.secretflow.secretpad.third_service.goclient.GoApiConfig.GoServiceEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.netty.shaded.io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.netty.handler.ssl.SslContext;

@Component
public class GrpcChannelFactory {

    private static final Logger logger = LoggerFactory.getLogger(GrpcChannelFactory.class);

    private final GoApiConfig goApiConfig;
    private final Map<GoServiceEnum, ManagedChannel> channelCache = new ConcurrentHashMap<>();
    
    // TLS配置
    private SslContext sslContext;

    public GrpcChannelFactory(final GoApiConfig goApiConfig) {
        this.goApiConfig = goApiConfig;
        initializeSslContext();
    }
    
    /**
     * 初始化SSL上下文（mTLS支持）
     */
    private void initializeSslContext() {
        try {
            String certPath = goApiConfig.getTlsCertPath();
            String keyPath = goApiConfig.getTlsKeyPath();
            String caPath = goApiConfig.getTlsCaPath();
            
            if (certPath != null && !certPath.isEmpty() && 
                keyPath != null && !keyPath.isEmpty() && 
                caPath != null && !caPath.isEmpty()) {
                
                File certFile = new File(certPath);
                File keyFile = new File(keyPath);
                File caFile = new File(caPath);
                
                if (certFile.exists() && keyFile.exists() && caFile.exists()) {
                    this.sslContext = GrpcSslContexts.forClient()
                        .trustManager(caFile)
                        .keyManager(certFile, keyFile)
                        .build();
                    logger.info("mTLS enabled for gRPC channels");
                } else {
                    logger.warn("TLS certificate files not found, using plaintext");
                }
            } else {
                logger.info("mTLS not configured, using plaintext");
            }
        } catch (Exception e) {
            logger.error("Failed to initialize SSL context, falling back to plaintext", e);
            this.sslContext = null;
        }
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
            
            if (sslContext != null) {
                // 使用mTLS
                logger.info("Using mTLS for gRPC channel to {}", serviceEnum);
                return NettyChannelBuilder.forAddress(host, port)
                    .sslContext(sslContext)
                    .build();
            } else {
                // 使用plaintext（向后兼容）
                logger.info("Using plaintext for gRPC channel to {}", serviceEnum);
                return ManagedChannelBuilder.forAddress(host, port)
                    .usePlaintext()
                    .build();
            }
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
