package org.secretflow.secretpad.service.executor;

import com.opencsv.CSVReader;
import com.opencsv.CSVWriter;
import lombok.extern.slf4j.Slf4j;

import org.secretflow.secretpad.common.errorcode.ServingErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;
import org.springframework.web.reactive.function.client.WebClient;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;
import reactor.util.function.Tuple2;
import reactor.util.function.Tuples;

import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.springframework.beans.factory.annotation.Value;

/**
 * 优化的预测执行方法 - 重构版 (写入文件)
 */
@Slf4j
public class OptimizedPredictionExecutor {

    @Value("${secretpad.data.dir-path:/app/data/}")
    private static String storeDir;

    // 可配置的重试次数和延迟
    private static final int MAX_RETRIES = 3;
    private static final Duration RETRY_DELAY = Duration.ofSeconds(2);
    // 对503错误增加特殊重试机制
    private static final int MAX_RETRIES_FOR_503 = 5;
    private static final Duration RETRY_DELAY_FOR_503 = Duration.ofSeconds(3);

    // 简单的内部类，用于在 Flux 中传递批次结果
    private static class BatchResult {
        final List<Tuple2<String, String[]>> inputBatchWithOriginal; // Pair<ID, OriginalRow>
        final List<String> outputBatch; // Predictions

        BatchResult(List<Tuple2<String, String[]>> inputBatchWithOriginal, List<String> outputBatch) {
            this.inputBatchWithOriginal = inputBatchWithOriginal;
            this.outputBatch = outputBatch;
        }
    }

    /**
     * 创建配置好的CSVWriter，避免不必要的双引号
     */
    private static CSVWriter createOptimizedCSVWriter(FileWriter fileWriter) {
        return new CSVWriter(fileWriter, ',', CSVWriter.NO_QUOTE_CHARACTER, '\\', CSVWriter.DEFAULT_LINE_END);
    }

    /**
     * [流式处理版本] 异步执行预测并将结果作为新列写入CSV文件
     *
     * @param serviceAdapter     适配器提供服务交互方法
     * @param servingId          服务ID
     * @param status             服务状态
     * @param initiatorNodeId    发起方节点ID
     * @param joinIdColumnName   用于关联的列名（如ID列）
     * @param resultColumnName   预测结果的列名（如pred_xxx）
     * @param inputFilePath      输入CSV文件路径，包含完整数据
     * @param outputFilePath     输出CSV文件路径
     * @param batchSize          批处理大小
     * @param concurrency        并发请求数
     * @param progressCallback   进度回调 (报告已处理的行数)
     * @return Mono<Void> 成功时完成，失败时发出错误信号
     */
    public static Mono<Void> executeAsyncPredictionAndWriteToFile(
            PredictionServiceAdapter serviceAdapter,
            String servingId,
            ServingStatusVO status,
            String initiatorNodeId,
            String joinIdColumnName,
            String resultColumnName,
            String inputFilePath,
            String outputFilePath,
            int batchSize,
            int concurrency,
            Consumer<Integer> progressCallback) {

        // --- 前置检查和准备 ---
        String endpoint = status.getPartyStatuses().stream()
                .filter(party -> party.getNodeId().equals(initiatorNodeId))
                .findFirst()
                .map(party -> party.getEndpoints().get("service"))
                .orElseThrow(() -> SecretpadException.of(ServingErrorCode.SERVING_ENDPOINT_NOT_FOUND, "未找到服务端点，发起方: " + initiatorNodeId));

        String otherNodeId = status.getPartyStatuses().stream()
                .map(ServingStatusVO.PartyStatus::getNodeId)
                .filter(nodeId -> !nodeId.equals(initiatorNodeId))
                .findFirst()
                .orElseThrow(() -> SecretpadException.of(ServingErrorCode.PARAM_ERROR, "无法确定参与方节点ID"));

        WebClient webClient = serviceAdapter.createWebClient(serviceAdapter.getBaseUrl());
        AtomicInteger processedCount = new AtomicInteger(0);

        // --- 使用 Flux.usingWhen 管理 CSVWriter ---
        return Flux.usingWhen(
                // 1. Resource Supplier: 创建 CSVWriter
                Mono.fromCallable(() -> {
                    Path path = Paths.get(outputFilePath);
                    Files.createDirectories(path.getParent());
                    FileWriter fileWriter = new FileWriter(outputFilePath);
                    CSVWriter csvWriter = createOptimizedCSVWriter(fileWriter);
                    log.info("Output CSV writer opened for: {}", outputFilePath);
                    return csvWriter;
                }).subscribeOn(Schedulers.boundedElastic()), // IO 密集型操作

                // 2. Publisher Factory: 使用 CSVWriter 的主要逻辑
                csvWriter ->
                    // --- 嵌套 Flux.usingWhen 管理 CSVReader ---
                    Flux.usingWhen(
                        // 2a. Resource Supplier: 创建 CSVReader, 读取/写入表头, 获取ID列索引
                        Mono.fromCallable(() -> {
                            FileReader fileReader = new FileReader(inputFilePath);
                            CSVReader reader = new CSVReader(fileReader);
                            String[] headers = reader.readNext(); // 读取表头
                            if (headers == null) {
                                throw new IOException("Input CSV is empty or invalid: " + inputFilePath);
                            }
                            List<String> headerList = List.of(headers);
                            int idColumnIndex = headerList.indexOf(joinIdColumnName);
                            if (idColumnIndex == -1) {
                                throw new IOException("Join ID column not found: " + joinIdColumnName);
                            }

                            // 写入新表头到输出文件
                            String[] newHeaders = new String[headerList.size() + 1];
                            System.arraycopy(headers, 0, newHeaders, 0, headerList.size());
                            newHeaders[headerList.size()] = resultColumnName;
                            csvWriter.writeNext(newHeaders); // 使用外部传入的writer
                            csvWriter.flush(); // 确保表头写入

                            log.info("Input CSV reader opened for: {}", inputFilePath);
                            log.info("Output CSV header written: {}", List.of(newHeaders));

                            // 返回 Reader, FileReader 和 ID 列索引的元组
                            return Tuples.of(Tuples.of(reader, fileReader), idColumnIndex);
                        }).subscribeOn(Schedulers.boundedElastic()), // IO 密集型操作

                        // 2b. Publisher Factory: 使用 CSVReader 进行流式处理
                        readerTuple -> {
                            CSVReader reader = readerTuple.getT1().getT1();
                            FileReader fileReader = readerTuple.getT1().getT2();
                            int idIndex = readerTuple.getT2();

                            // 将 CSVReader 转换为 Flux<String[]>
                            return Flux.fromStream(() -> StreamSupport.stream(reader.spliterator(), false))
                                    .map(row -> {
                                        // 提取 ID 和保留原始行
                                        String id = (row != null && row.length > idIndex) ? row[idIndex] : "";
                                        if (id.isEmpty()) {
                                             log.warn("Row missing or empty join ID value at index {}: {}", idIndex, (Object) row);
                                        }
                                        return Tuples.of(id, row); // Tuple<ID, OriginalRow>
                                    })
                                    .buffer(batchSize) // 分批
                                    .delayElements(Duration.ofMillis(200)) // 在批次之间添加延迟，减轻服务压力
                                    .parallel(concurrency) // 并行处理
                                    .runOn(Schedulers.boundedElastic())
                                    .flatMap(batch -> { // 对每批执行预测
                                        if (batch.isEmpty()) {
                                            return Mono.empty();
                                        }
                                        // 提取批次中的 IDs
                                        List<String> idsForBatch = batch.stream()
                                                                        .map(Tuple2::getT1)
                                                                        .collect(Collectors.toList());

                                        // 构建请求体
                                        Map<String, Object> requestBody = serviceAdapter.buildPredictionRequestBody(
                                                servingId, initiatorNodeId, otherNodeId, idsForBatch);

                                        // 发起预测请求
                                        return webClient.post()
                                                .uri(serviceAdapter.getPredictionApiPath())
                                                .header(serviceAdapter.getHeaderHost(), endpoint)
                                                .header(serviceAdapter.getHeaderKusciaSource(), initiatorNodeId)
                                                .header(serviceAdapter.getHeaderContentType(), serviceAdapter.getContentTypeJson())
                                                .bodyValue(requestBody)
                                                .retrieve()
                                                .bodyToMono(String.class)
                                                .map(response -> { // 解析响应
                                                    try {
                                                        List<String> predictions = serviceAdapter.parsePredictionResponse(response);
                                                        if (predictions.size() != batch.size()) {
                                                            log.error("Prediction result count mismatch: expected {}, got {}", batch.size(), predictions.size());
                                                            throw new RuntimeException("Prediction result count mismatch");
                                                        }
                                                        // 返回包含原始行和预测结果的批次
                                                        return new BatchResult(batch, predictions);
                                                    } catch (Exception e) {
                                                        log.error("Failed to parse prediction response", e);
                                                        throw new RuntimeException("Failed to parse prediction response", e);
                                                    }
                                                })
                                                .retryWhen(Retry.backoff(MAX_RETRIES, RETRY_DELAY) // 重试逻辑
                                                        .filter(throwable -> {
                                                            // 不重试业务逻辑错误
                                                            if (throwable instanceof SecretpadException) {
                                                                return false;
                                                            }
                                                            // 对503错误使用更多重试次数
                                                            String errorMsg = throwable.getMessage();
                                                            return !errorMsg.contains("4") && !errorMsg.contains("400"); // 不重试4xx客户端错误
                                                        })
                                                        .doBeforeRetry(retrySignal -> {
                                                            String errorMsg = retrySignal.failure().getMessage();
                                                            if (errorMsg.contains("503")) {
                                                                log.warn("Retrying prediction batch request for 503 error: attempt={}, error={}", retrySignal.totalRetries() + 1, errorMsg);
                                                                // 对503错误增加更长的延迟
                                                                try {
                                                                    Thread.sleep(RETRY_DELAY_FOR_503.toMillis());
                                                                } catch (InterruptedException e) {
                                                                    Thread.currentThread().interrupt();
                                                                }
                                                            } else {
                                                                log.warn("Retrying prediction batch request: attempt={}, error={}", retrySignal.totalRetries() + 1, errorMsg);
                                                            }
                                                        })
                                                        .onRetryExhaustedThrow((spec, signal) -> signal.failure())
                                                )
                                                .onErrorMap(e -> { // 包装错误
                                                     if (!(e instanceof SecretpadException)) {
                                                         return SecretpadException.of(ServingErrorCode.PREDICTION_ERROR, e, "Prediction batch failed: " + e.getMessage());
                                                     }
                                                     return e;
                                                 });
                                    })
                                    // 使用 concatMap 替换 flatMap 以保持顺序并简化类型推断
                                    .concatMap(batchResult -> { 
                                        List<Tuple2<String[], String>> combinedResults = new ArrayList<>();
                                        for (int i = 0; i < batchResult.inputBatchWithOriginal.size(); i++) {
                                            String[] originalRow = batchResult.inputBatchWithOriginal.get(i).getT2();
                                            String prediction = batchResult.outputBatch.get(i);
                                            combinedResults.add(Tuples.of(originalRow, prediction));
                                        }
                                        return Flux.fromIterable(combinedResults);
                                    })
                                    .doOnNext(resultTuple -> { // 写入合并后的行
                                        String[] originalRow = resultTuple.getT1();
                                        String prediction = resultTuple.getT2();
                                        String[] finalRow = new String[originalRow.length + 1];
                                        System.arraycopy(originalRow, 0, finalRow, 0, originalRow.length);
                                        finalRow[originalRow.length] = prediction;
                                        synchronized (csvWriter) { // 同步写入，避免并发问题
                                            csvWriter.writeNext(finalRow);
                                        }
                                        // 更新进度
                                        int currentCount = processedCount.incrementAndGet();
                                        if (progressCallback != null && currentCount % batchSize == 0) { // 定期回调
                                            progressCallback.accept(currentCount);
                                        }
                                    })
                                    .doOnComplete(() -> { // 最终进度回调
                                         if (progressCallback != null) {
                                             progressCallback.accept(processedCount.get());
                                         }
                                         log.info("Stream processing complete for {}. Total rows processed: {}", outputFilePath, processedCount.get());
                                    })
                                    .doOnError(error -> {
                                        log.error("Error during stream processing for {}: {}", outputFilePath, error.getMessage(), error);
                                    });
                        }, // End of reader publisher factory

                        // 2c. Resource Closure: 关闭 CSVReader 和 FileReader
                        readerTuple -> Mono.fromRunnable(() -> {
                            try {
                                readerTuple.getT1().getT1().close(); // 关闭 CSVReader
                                readerTuple.getT1().getT2().close(); // 关闭 FileReader
                                log.info("Input CSV reader closed for: {}", inputFilePath);
                            } catch (IOException e) {
                                log.error("Failed to close input CSV reader for: {}", inputFilePath, e);
                            }
                        }).subscribeOn(Schedulers.boundedElastic()).then()
                    ), // End of inner Flux.usingWhen

                // 3. Resource Closure: 关闭 CSVWriter
                csvWriter -> Mono.fromRunnable(() -> {
                    try {
                        csvWriter.flush(); // 确保所有数据写入
                        csvWriter.close(); // 关闭 CSVWriter
                        log.info("Output CSV writer closed for: {}", outputFilePath);
                    } catch (IOException e) {
                        log.error("Failed to close output CSV writer for: {}", outputFilePath, e);
                    }
                }).subscribeOn(Schedulers.boundedElastic()).then()
        )
        .onErrorMap(e -> { // 全局错误处理转换
            if (!(e instanceof SecretpadException)) {
                 log.error("Unhandled error during stream processing for {}: {}", outputFilePath, e.getMessage(), e);
                return SecretpadException.of(ServingErrorCode.PREDICTION_ERROR, e, "CSV stream processing failed: " + e.getMessage());
            }
            return e;
         })
        .then(); // 最终返回 Mono<Void>
    }
}
