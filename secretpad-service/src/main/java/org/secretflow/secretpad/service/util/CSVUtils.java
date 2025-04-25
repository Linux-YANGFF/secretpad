package org.secretflow.secretpad.service.util;

import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.exceptions.CsvValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * CSV工具类 - 支持流式处理
 * 
 * @author yangfangfan
 * @date 2025/04/17
 */
@Slf4j
public class CSVUtils {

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
}
