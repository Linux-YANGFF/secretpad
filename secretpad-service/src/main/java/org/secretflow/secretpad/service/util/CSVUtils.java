package org.secretflow.secretpad.service.util;

import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.CSVWriter;
import com.opencsv.exceptions.CsvValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * CSV工具类 - 支持流式处理和高性能优化
 * 包含针对大数据集(10M+记录)的性能优化:
 * 1. 流式处理以最小化内存占用
 * 2. 批量写入与可配置缓冲区大小
 * 3. 基于NIO的文件操作以提升I/O性能
 * 4. 并行处理支持CPU密集型操作
 * 
 * @author yangfangfan
 * @date 2025/04/17
 */
@Slf4j
public class CSVUtils {

    private static final int DEFAULT_BATCH_SIZE = 10000;
    private static final int DEFAULT_BUFFER_SIZE = 8192 * 4; // 32KB buffer
    private static final int DEFAULT_THREAD_POOL_SIZE = Runtime.getRuntime().availableProcessors();

    /**
     * 流式读取CSV文件特定列数据
     * 
     * @param filePath CSV文件路径
     * @param columnName 列名
     * @return 数据流
     */
    public static Stream<String> streamColumnData(String filePath, String columnName) {
        try {
            // 创建CSV读取器
            CSVReader reader = new CSVReaderBuilder(new FileReader(filePath))
                    .build();
            
            // 读取表头并找到目标列索引
            String[] headers = reader.readNext();
            if (headers == null) {
                log.error("CSV文件为空或格式错误: {}", filePath);
                reader.close();
                return Stream.empty();
            }
            
            int columnIndex = -1;
            for (int i = 0; i < headers.length; i++) {
                if (headers[i].equalsIgnoreCase(columnName)) {
                    columnIndex = i;
                    break;
                }
            }
            
            if (columnIndex == -1) {
                log.error("未找到指定列: {}", columnName);
                reader.close();
                return Stream.empty();
            }
            
            final int targetColumnIndex = columnIndex;
            
            // 创建CSV行迭代器
            Iterator<String> iterator = new Iterator<String>() {
                private String[] nextLine;
                private boolean hasNextCalled = false;

                @Override
                public boolean hasNext() {
                    if (!hasNextCalled) {
                        try {
                            nextLine = reader.readNext();
                            hasNextCalled = true;
                        } catch (IOException | CsvValidationException e) {
                            log.error("读取CSV文件行失败", e);
                            try {
                                reader.close();
                            } catch (IOException ex) {
                                log.error("关闭CSV读取器失败", ex);
                            }
                            return false;
                        }
                    }
                    
                    if (nextLine == null) {
                        try {
                            reader.close();
                        } catch (IOException e) {
                            log.error("关闭CSV读取器失败", e);
                        }
                        return false;
                    }
                    
                    return true;
                }

                @Override
                public String next() {
                    if (!hasNextCalled && !hasNext()) {
                        throw new NoSuchElementException();
                    }
                    
                    hasNextCalled = false;
                    
                    if (targetColumnIndex < nextLine.length) {
                        return nextLine[targetColumnIndex];
                    } else {
                        return "";
                    }
                }
            };
            
            // 创建流，并在流关闭时关闭CSV读取器
            return StreamSupport.stream(
                    Spliterators.spliteratorUnknownSize(iterator, Spliterator.ORDERED), false)
                    .filter(StringUtils::hasText)
                    .onClose(() -> {
                        try {
                            reader.close();
                        } catch (IOException e) {
                            log.error("关闭CSV读取器失败", e);
                        }
                    });
            
        } catch (Exception e) {
            log.error("创建CSV流式读取器失败", e);
            return Stream.empty();
        }
    }

    /**
     * 读取CSV文件的特定列 - 分批处理方式
     * 
     * @param filePath CSV文件路径
     * @param columnName 列名
     * @param batchConsumer 批处理消费者
     * @param batchSize 每批大小
     */
    public static void processColumnDataInBatches(String filePath, String columnName, 
                                                  Consumer<List<String>> batchConsumer, int batchSize) {
        AtomicInteger counter = new AtomicInteger(0);
        List<String> batch = new ArrayList<>(batchSize);
        
        try (Stream<String> stream = streamColumnData(filePath, columnName)) {
            stream.forEach(value -> {
                batch.add(value);
                
                // 当达到批次大小时，处理该批次
                if (batch.size() >= batchSize) {
                    batchConsumer.accept(new ArrayList<>(batch));
                    counter.addAndGet(batch.size());
                    batch.clear();
                }
            });
            
            // 处理剩余的数据
            if (!batch.isEmpty()) {
                batchConsumer.accept(new ArrayList<>(batch));
                counter.addAndGet(batch.size());
            }
            
            log.info("CSV文件处理完成: {}, 共处理{}条数据", filePath, counter.get());
        }
    }

    /**
     * 优化的批处理方法 - 处理大型CSV文件的特定列数据
     * 使用流式方法处理大文件而不将整个数据集加载到内存中
     *
     * @param inputFilePath 输入CSV文件路径
     * @param columnName 目标列名
     * @param batchSize 每批处理的记录数
     * @param processor 处理每批数据的函数
     * @throws IOException 如果文件操作失败
     * @throws CsvValidationException 如果CSV格式无效
     */
    public static void processColumnDataInBatchesOptimized(
            String inputFilePath, 
            String columnName, 
            int batchSize,
            Consumer<List<String>> processor) throws IOException, CsvValidationException {
        
        if (!StringUtils.hasText(inputFilePath) || !StringUtils.hasText(columnName)) {
            throw new IllegalArgumentException("输入文件路径和列名不能为空");
        }

        Path path = Paths.get(inputFilePath);
        if (!Files.exists(path)) {
            throw new FileNotFoundException("输入文件未找到: " + inputFilePath);
        }
        
        try (FileReader fileReader = new FileReader(path.toFile(), StandardCharsets.UTF_8);
            CSVReader csvReader = new CSVReaderBuilder(fileReader).build()) {

            String[] headers = csvReader.readNext();
            if (headers == null) {
                throw new IllegalArgumentException("CSV文件为空或无效: " + inputFilePath);
            }
            
            int columnIndex = -1;
            for (int i = 0; i < headers.length; i++) {
                if (columnName.equals(headers[i].trim())) {
                    columnIndex = i;
                    break;
                }
            }
            
            if (columnIndex == -1) {
                throw new IllegalArgumentException("列 '" + columnName + "' 在CSV文件中未找到");
            }
            
            List<String> batch = new ArrayList<>(batchSize);
            String[] record;
            
            while ((record = csvReader.readNext()) != null) {
                if (columnIndex < record.length) {
                    String value = record[columnIndex];
                    if (StringUtils.hasText(value)) {
                        batch.add(value.trim());
                    }
                }
                if (batch.size() >= batchSize) {
                    processor.accept(new ArrayList<>(batch));
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) {
                processor.accept(batch);
            }
        }
    }
    
    /**
     * 高性能批量写入CSV文件
     * 使用缓冲写入和批处理操作以最小化I/O开销
     *
     * @param outputFilePath 输出CSV文件路径
     * @param headers CSV表头
     * @param dataRows 要写入的数据行
     * @param batchSize 每批写入的行数
     * @throws IOException 如果文件操作失败
     */
    public static void writeToCsvOptimized(
            String outputFilePath,
            List<String> headers,
            List<List<String>> dataRows,
            int batchSize) throws IOException {
        
        if (!StringUtils.hasText(outputFilePath)) {
            throw new IllegalArgumentException("输出文件路径不能为空");
        }
        
        if (headers == null || headers.isEmpty()) {
            throw new IllegalArgumentException("表头不能为null或空");
        }
        
        if (dataRows == null) {
            throw new IllegalArgumentException("数据行不能为null");
        }

        Path path = Paths.get(outputFilePath);
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        
        try (FileWriter fileWriter = new FileWriter(path.toFile(), StandardCharsets.UTF_8);
             BufferedWriter bufferedWriter = new BufferedWriter(fileWriter, DEFAULT_BUFFER_SIZE);
             CSVWriter csvWriter = new CSVWriter(bufferedWriter)) {
            
            csvWriter.writeNext(headers.toArray(new String[0]));
            int totalRows = dataRows.size();
            int processedRows = 0;
            
            for (int i = 0; i < totalRows; i += batchSize) {
                int endIndex = Math.min(i + batchSize, totalRows);
                List<List<String>> batch = dataRows.subList(i, endIndex);
                
                for (List<String> row : batch) {
                    csvWriter.writeNext(row.toArray(new String[0]));
                }
                
                processedRows += batch.size();
                if (processedRows % (batchSize * 10) == 0) {
                    csvWriter.flush();
                }
            }
            csvWriter.flush();
        }
    }

    /**
     * 基于流的CSV写入，适用于超大数据集
     * 在数据到达时处理，无需将整个数据集存储在内存中
     *
     * @param outputFilePath 输出CSV文件路径
     * @param headers CSV表头
     * @param dataStream 数据行流
     * @throws IOException 如果文件操作失败
     */
    public static void writeStreamToCsvOptimized(
            String outputFilePath,
            List<String> headers,
            Stream<List<String>> dataStream) throws IOException {
        
        if (!StringUtils.hasText(outputFilePath)) {
            throw new IllegalArgumentException("输出文件路径不能为空");
        }
        
        if (headers == null || headers.isEmpty()) {
            throw new IllegalArgumentException("表头不能为null或空");
        }

        Path path = Paths.get(outputFilePath);
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }

        log.info("开始基于流的CSV写入到: {}", outputFilePath);
        long startTime = System.currentTimeMillis();
        
        try (FileWriter fileWriter = new FileWriter(path.toFile(), StandardCharsets.UTF_8);
             BufferedWriter bufferedWriter = new BufferedWriter(fileWriter, DEFAULT_BUFFER_SIZE);
             CSVWriter csvWriter = new CSVWriter(bufferedWriter)) {
            
            // 写入表头
            csvWriter.writeNext(headers.toArray(new String[0]));
            
            // 处理流
            final long[] rowCount = {0};
            dataStream.forEach(row -> {
                try {
                    csvWriter.writeNext(row.toArray(new String[0]));
                    rowCount[0]++;
                    
                    // 定期刷新和记录
                    if (rowCount[0] % 50000 == 0) {
                        csvWriter.flush();
                        log.info("已流式写入 {} 行", rowCount[0]);
                    }
                } catch (IOException e) {
                    throw new RuntimeException("写入CSV行时出错: " + e.getMessage(), e);
                }
            });
            
            csvWriter.flush();
            log.info("完成流式写入 {} 行，耗时 {} ms", 
                    rowCount[0], System.currentTimeMillis() - startTime);
        }
    }

    /**
     * 优化的批处理方法 - 处理大型CSV文件的完整行数据
     * 使用流式方法处理大文件而不将整个数据集加载到内存中
     * 返回完整的CSV行数据以保留所有列信息，同时提取指定列的数据
     *
     * @param inputFilePath 输入CSV文件路径
     * @param columnName 需要提取的列名
     * @param batchSize 每批处理的记录数
     * @param processor 处理每批完整行数据的函数，参数为(headers, rowDataList, columnDataList)
     * @throws IOException 如果文件操作失败
     * @throws CsvValidationException 如果CSV格式无效
     */
    public static void processFullRowDataInBatchesOptimized(
            String inputFilePath,
            String columnName,
            int batchSize,
            TriConsumer<String[], List<String[]>, List<String>> processor) throws IOException, CsvValidationException {
        
        if (!StringUtils.hasText(inputFilePath) || !StringUtils.hasText(columnName)) {
            throw new IllegalArgumentException("输入文件路径和列名不能为空");
        }

        Path path = Paths.get(inputFilePath);
        if (!Files.exists(path)) {
            throw new FileNotFoundException("输入文件未找到: " + inputFilePath);
        }
        
        try (FileReader fileReader = new FileReader(path.toFile(), StandardCharsets.UTF_8);
            CSVReader csvReader = new CSVReaderBuilder(fileReader).build()) {

            String[] headers = csvReader.readNext();
            if (headers == null) {
                throw new IllegalArgumentException("CSV文件为空或无效: " + inputFilePath);
            }
            
            int columnIndex = -1;
            for (int i = 0; i < headers.length; i++) {
                if (columnName.equals(headers[i].trim())) {
                    columnIndex = i;
                    break;
                }
            }
            
            if (columnIndex == -1) {
                throw new IllegalArgumentException("列 '" + columnName + "' 在CSV文件中未找到");
            }
            
            List<String[]> rowBatch = new ArrayList<>(batchSize);
            List<String> columnBatch = new ArrayList<>(batchSize);
            String[] record;
            
            while ((record = csvReader.readNext()) != null) {
                // 添加完整行数据到批次中
                rowBatch.add(Arrays.copyOf(record, record.length));
                
                // 提取指定列的数据
                if (columnIndex < record.length) {
                    String value = record[columnIndex];
                    columnBatch.add(StringUtils.hasText(value) ? value.trim() : "");
                } else {
                    columnBatch.add("");
                }
                
                if (rowBatch.size() >= batchSize) {
                    processor.accept(headers, new ArrayList<>(rowBatch), new ArrayList<>(columnBatch));
                    rowBatch.clear();
                    columnBatch.clear();
                }
            }
            
            // 处理剩余数据
            if (!rowBatch.isEmpty()) {
                processor.accept(headers, rowBatch, columnBatch);
            }
        }
    }
    
    /**
     * 三参数函数式接口
     */
    @FunctionalInterface
    public interface TriConsumer<T, U, V> {
        void accept(T t, U u, V v);
    }

    /**
     * 并行处理CSV数据，适用于CPU密集型操作
     * 将工作分配到多个线程以获得更好的性能
     *
     * @param inputFilePath 输入CSV文件路径
     * @param columnName 目标列名
     * @param processor 处理每个数据块的函数
     * @param threadPoolSize 使用的线程数
     * @throws IOException 如果文件操作失败
     * @throws CsvValidationException 如果CSV格式无效
     */
    public static void processColumnDataParallel(
            String inputFilePath,
            String columnName,
            Consumer<List<String>> processor,
            int threadPoolSize) throws IOException, CsvValidationException {
        
        ExecutorService executor = Executors.newFixedThreadPool(threadPoolSize);
        
        try {
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            
            processColumnDataInBatchesOptimized(inputFilePath, columnName, DEFAULT_BATCH_SIZE, batch -> {
                CompletableFuture<Void> future = CompletableFuture.runAsync(() -> processor.accept(batch), executor);
                futures.add(future);
            });
            
            // 等待所有任务完成
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
            
        } finally {
            executor.shutdown();
        }
    }

    /**
     * 获取文件统计信息用于性能监控
     *
     * @param filePath CSV文件路径
     * @return 包含文件统计信息的映射
     * @throws IOException 如果文件操作失败
     */
    public static Map<String, Object> getFileStats(String filePath) throws IOException {
        Path path = Paths.get(filePath);
        if (!Files.exists(path)) {
            throw new FileNotFoundException("文件未找到: " + filePath);
        }
        
        Map<String, Object> stats = new HashMap<>();
        stats.put("fileSize", Files.size(path));
        stats.put("lastModified", Files.getLastModifiedTime(path));
        
        // 高效计算行数
        try (Stream<String> lines = Files.lines(path)) {
            long lineCount = lines.count();
            stats.put("lineCount", lineCount);
            stats.put("estimatedRecords", Math.max(0, lineCount - 1)); // 减去表头
        }
        
        return stats;
    }
}
