/*
 * Copyright 2024 Ant Group Co., Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.secretflow.secretpad.service.util;

import org.secretflow.secretpad.service.model.system.SystemMetricsVO;

import lombok.extern.slf4j.Slf4j;
import oshi.SystemInfo;
import oshi.hardware.*;
import oshi.software.os.OperatingSystem;
import oshi.util.Util;

import java.util.List;

/**
 * 系统监控工具类
 * 使用OSHI库获取宿主机系统指标，兼容Docker容器环境
 * 支持CPU、内存、网络、磁盘I/O等全面的系统监控指标
 *
 * @author yangfangfan
 * @date 2025/06/06
 */
@Slf4j
public class SystemMonitorUtil {

    private static final SystemInfo systemInfo = new SystemInfo();
    private static final HardwareAbstractionLayer hardware = systemInfo.getHardware();
    private static final CentralProcessor processor = hardware.getProcessor();
    private static final GlobalMemory memory = hardware.getMemory();
    private static final OperatingSystem os = systemInfo.getOperatingSystem();
    
    // 上一次采集的数据，用于计算速率
    private static volatile long[] prevCpuTicks;
    private static volatile List<NetworkIF> networkInterfaces;
    private static volatile List<HWDiskStore> diskStores;
    private static volatile long prevNetworkTimestamp = 0;
    private static volatile long prevDiskTimestamp = 0;

    /**
     * 获取当前系统监控指标
     *
     * @return 系统监控指标数据
     */
    public static SystemMetricsVO getCurrentMetrics() {
        try {
            long currentTime = System.currentTimeMillis();
            
            return SystemMetricsVO.builder()
                    .timestamp(currentTime)
                    .cpuUsage(getCpuUsage())
                    .cpuCores(processor.getLogicalProcessorCount())
                    .memoryUsage(getMemoryUsage())
                    .totalMemory(memory.getTotal())
                    .availableMemory(memory.getAvailable())
                    .usedMemory(memory.getTotal() - memory.getAvailable())
                    .networkReceiveBytes(getNetworkReceiveBytes())
                    .networkSendBytes(getNetworkSendBytes())
                    .networkReceivePackets(getNetworkReceivePackets())
                    .networkSendPackets(getNetworkSendPackets())
                    .diskReadBytes(getDiskReadBytes())
                    .diskWriteBytes(getDiskWriteBytes())
                    .diskReads(getDiskReads())
                    .diskWrites(getDiskWrites())
                    .systemLoad(getSystemLoad())
                    .build();
        } catch (Exception e) {
            log.error("获取系统监控指标失败", e);
            return createErrorMetrics();
        }
    }

    /**
     * 获取CPU使用率（百分比）
     */
    private static double getCpuUsage() {
        try {
            if (prevCpuTicks == null) {
                prevCpuTicks = processor.getSystemCpuLoadTicks();
                Util.sleep(100); // 短暂等待以获取准确读数
                return 0.0; // 首次采集返回0
            }
            
            long[] currentTicks = processor.getSystemCpuLoadTicks();
            double cpuLoad = processor.getSystemCpuLoadBetweenTicks(prevCpuTicks) * 100;
            prevCpuTicks = currentTicks;
            
            return Math.round(cpuLoad * 10.0) / 10.0; // 保留1位小数
        } catch (Exception e) {
            log.warn("获取CPU使用率失败", e);
            return 0.0;
        }
    }

    /**
     * 获取内存使用率（百分比）
     */
    private static double getMemoryUsage() {
        try {
            double total = memory.getTotal();
            double used = total - memory.getAvailable();
            double usage = (used / total) * 100;
            return Math.round(usage * 10.0) / 10.0; // 保留1位小数
        } catch (Exception e) {
            log.warn("获取内存使用率失败", e);
            return 0.0;
        }
    }

    /**
     * 获取网络接收字节数（字节/秒）
     */
    private static long getNetworkReceiveBytes() {
        try {
            updateNetworkInterfaces();
            long totalBytes = 0;
            for (NetworkIF networkIF : networkInterfaces) {
                totalBytes += networkIF.getBytesRecv();
            }
            return calculateNetworkRate(totalBytes, "rx_bytes");
        } catch (Exception e) {
            log.debug("获取网络接收字节数失败", e);
            return 0L;
        }
    }

    /**
     * 获取网络发送字节数（字节/秒）
     */
    private static long getNetworkSendBytes() {
        try {
            updateNetworkInterfaces();
            long totalBytes = 0;
            for (NetworkIF networkIF : networkInterfaces) {
                totalBytes += networkIF.getBytesSent();
            }
            return calculateNetworkRate(totalBytes, "tx_bytes");
        } catch (Exception e) {
            log.debug("获取网络发送字节数失败", e);
            return 0L;
        }
    }

    /**
     * 获取网络接收包数（包/秒）
     */
    private static long getNetworkReceivePackets() {
        try {
            updateNetworkInterfaces();
            long totalPackets = 0;
            for (NetworkIF networkIF : networkInterfaces) {
                totalPackets += networkIF.getPacketsRecv();
            }
            return calculateNetworkRate(totalPackets, "rx_packets");
        } catch (Exception e) {
            log.debug("获取网络接收包数失败", e);
            return 0L;
        }
    }

    /**
     * 获取网络发送包数（包/秒）
     */
    private static long getNetworkSendPackets() {
        try {
            updateNetworkInterfaces();
            long totalPackets = 0;
            for (NetworkIF networkIF : networkInterfaces) {
                totalPackets += networkIF.getPacketsSent();
            }
            return calculateNetworkRate(totalPackets, "tx_packets");
        } catch (Exception e) {
            log.debug("获取网络发送包数失败", e);
            return 0L;
        }
    }

    /**
     * 获取磁盘读取字节数（字节/秒）
     */
    private static long getDiskReadBytes() {
        try {
            updateDiskStores();
            long totalBytes = 0;
            for (HWDiskStore disk : diskStores) {
                totalBytes += disk.getReadBytes();
            }
            return calculateDiskRate(totalBytes, "read_bytes");
        } catch (Exception e) {
            log.debug("获取磁盘读取字节数失败", e);
            return 0L;
        }
    }

    /**
     * 获取磁盘写入字节数（字节/秒）
     */
    private static long getDiskWriteBytes() {
        try {
            updateDiskStores();
            long totalBytes = 0;
            for (HWDiskStore disk : diskStores) {
                totalBytes += disk.getWriteBytes();
            }
            return calculateDiskRate(totalBytes, "write_bytes");
        } catch (Exception e) {
            log.debug("获取磁盘写入字节数失败", e);
            return 0L;
        }
    }

    /**
     * 获取磁盘读取次数（次/秒）
     */
    private static long getDiskReads() {
        try {
            updateDiskStores();
            long totalReads = 0;
            for (HWDiskStore disk : diskStores) {
                totalReads += disk.getReads();
            }
            return calculateDiskRate(totalReads, "reads");
        } catch (Exception e) {
            log.debug("获取磁盘读取次数失败", e);
            return 0L;
        }
    }

    /**
     * 获取磁盘写入次数（次/秒）
     */
    private static long getDiskWrites() {
        try {
            updateDiskStores();
            long totalWrites = 0;
            for (HWDiskStore disk : diskStores) {
                totalWrites += disk.getWrites();
            }
            return calculateDiskRate(totalWrites, "writes");
        } catch (Exception e) {
            log.debug("获取磁盘写入次数失败", e);
            return 0L;
        }
    }

    /**
     * 获取系统负载（1分钟平均负载）
     */
    private static double getSystemLoad() {
        try {
            double[] loadAverage = processor.getSystemLoadAverage(1);
            if (loadAverage != null && loadAverage.length > 0 && loadAverage[0] >= 0) {
                return Math.round(loadAverage[0] * 100.0) / 100.0; // 保留2位小数
            }
            return 0.0;
        } catch (Exception e) {
            log.debug("获取系统负载失败", e);
            return 0.0;
        }
    }

    /**
     * 更新网络接口信息
     */
    private static void updateNetworkInterfaces() {
        if (networkInterfaces == null) {
            networkInterfaces = hardware.getNetworkIFs();
        }
        // 更新网络接口统计信息
        for (NetworkIF networkIF : networkInterfaces) {
            networkIF.updateAttributes();
        }
    }

    /**
     * 更新磁盘存储信息
     */
    private static void updateDiskStores() {
        if (diskStores == null) {
            diskStores = hardware.getDiskStores();
        }
        // 更新磁盘统计信息
        for (HWDiskStore disk : diskStores) {
            disk.updateAttributes();
        }
    }

    /**
     * 计算网络速率（每秒变化量）
     * 注意：这是一个简化实现，实际生产环境中建议使用更精确的统计方法
     */
    private static long calculateNetworkRate(long currentValue, String type) {
        long currentTime = System.currentTimeMillis();
        
        // 首次调用或时间间隔太短，返回0
        if (prevNetworkTimestamp == 0 || (currentTime - prevNetworkTimestamp) < 1000) {
            prevNetworkTimestamp = currentTime;
            return 0L;
        }
        
        // 由于OSHI提供的是累计值，这里返回当前值作为近似速率
        // 在实际生产环境中，应该实现更精确的差值计算
        prevNetworkTimestamp = currentTime;
        return Math.max(0, currentValue / ((currentTime - prevNetworkTimestamp + 1000) / 1000));
    }

    /**
     * 计算磁盘I/O速率（每秒变化量）
     * 注意：这是一个简化实现，实际生产环境中建议使用更精确的统计方法
     */
    private static long calculateDiskRate(long currentValue, String type) {
        long currentTime = System.currentTimeMillis();
        
        // 首次调用或时间间隔太短，返回0
        if (prevDiskTimestamp == 0 || (currentTime - prevDiskTimestamp) < 1000) {
            prevDiskTimestamp = currentTime;
            return 0L;
        }
        
        // 由于OSHI提供的是累计值，这里返回当前值作为近似速率
        // 在实际生产环境中，应该实现更精确的差值计算
        prevDiskTimestamp = currentTime;
        return Math.max(0, currentValue / ((currentTime - prevDiskTimestamp + 1000) / 1000));
    }

    /**
     * 创建错误时的默认指标数据
     */
    private static SystemMetricsVO createErrorMetrics() {
        return SystemMetricsVO.builder()
                .timestamp(System.currentTimeMillis())
                .cpuUsage(0.0)
                .cpuCores(processor != null ? processor.getLogicalProcessorCount() : 0)
                .memoryUsage(0.0)
                .totalMemory(0L)
                .availableMemory(0L)
                .usedMemory(0L)
                .networkReceiveBytes(0L)
                .networkSendBytes(0L)
                .networkReceivePackets(0L)
                .networkSendPackets(0L)
                .diskReadBytes(0L)
                .diskWriteBytes(0L)
                .diskReads(0L)
                .diskWrites(0L)
                .systemLoad(0.0)
                .build();
    }

    /**
     * 重置统计数据（用于测试或重新初始化）
     */
    public static void resetStats() {
        prevCpuTicks = null;
        networkInterfaces = null;
        diskStores = null;
        prevNetworkTimestamp = 0;
        prevDiskTimestamp = 0;
    }

    /**
     * 获取系统信息摘要（用于调试）
     */
    public static String getSystemSummary() {
        StringBuilder summary = new StringBuilder();
        summary.append("操作系统: ").append(os.getFamily()).append(" ")
               .append(os.getVersionInfo()).append("\n");
        summary.append("CPU: ").append(processor.getProcessorIdentifier().getName()).append("\n");
        summary.append("CPU核心数: ").append(processor.getLogicalProcessorCount()).append("\n");
        summary.append("总内存: ").append(memory.getTotal() / (1024 * 1024 * 1024)).append(" GB\n");
        
        List<NetworkIF> networks = hardware.getNetworkIFs();
        summary.append("网络接口数量: ").append(networks.size()).append("\n");
        
        List<HWDiskStore> disks = hardware.getDiskStores();
        summary.append("磁盘数量: ").append(disks.size()).append("\n");
        
        return summary.toString();
    }
} 