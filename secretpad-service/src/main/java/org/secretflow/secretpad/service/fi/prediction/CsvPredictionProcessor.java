/*
 * Copyright 2025 Ant Group Co., Ltd.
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

package org.secretflow.secretpad.service.fi.prediction;

import org.secretflow.secretpad.common.errorcode.FiErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.service.model.serving.ServingStatusVO;
import org.secretflow.secretpad.service.util.CSVUtils;

import com.opencsv.CSVWriter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * CSV prediction processor
 * Handles CSV file reading, batch processing, and result writing
 *
 * @author refactoring team
 * @date 2025/01/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CsvPredictionProcessor {
    
    private final PredictionEngine predictionEngine;
    
    private static final int DEFAULT_BATCH_SIZE = 1000;
    private static final int DEFAULT_BUFFER_SIZE = 8192; // 8KB buffer
    
    /**
     * Process CSV file with predictions
     *
     * @param servingId serving ID
     * @param initiatorNodeId initiator node ID
     * @param partnerNodeId partner node ID
     * @param inputFilePath input CSV file path
     * @param inputColumnName input column name to extract
     * @param outputFilePath output CSV file path
     * @param outputResultColumn output result column name
     * @param servingStatus serving status for endpoint extraction
     */
    public void processCsvWithPredictions(
            String servingId,
            String initiatorNodeId,
            String partnerNodeId,
            String inputFilePath,
            String inputColumnName,
            String outputFilePath,
            String outputResultColumn,
            ServingStatusVO servingStatus) {
        
        log.info("Starting CSV prediction processing: input={}, output={}", 
                inputFilePath, outputFilePath);
        
        AtomicInteger batchCounter = new AtomicInteger(0);
        AtomicInteger totalProcessedRecords = new AtomicInteger(0);
        
        try {
            // Process CSV in batches using streaming approach
            CSVUtils.processFullRowDataInBatchesOptimized(
                    inputFilePath,
                    inputColumnName,
                    DEFAULT_BATCH_SIZE,
                    (csvHeaders, rowDataList, inputDataList) -> {
                        int currentBatchIndex = batchCounter.getAndIncrement();
                        
                        try {
                            // Validate batch data
                            if (inputDataList == null || inputDataList.isEmpty() || 
                                rowDataList == null || rowDataList.isEmpty()) {
                                log.warn("Empty batch {} encountered, skipping", currentBatchIndex);
                                return;
                            }
                            
                            log.debug("Processing batch {}: {} records", 
                                    currentBatchIndex, inputDataList.size());
                            
                            // Execute prediction
                            List<String> predictions = predictionEngine.executePrediction(
                                    servingId,
                                    initiatorNodeId,
                                    partnerNodeId,
                                    inputDataList,
                                    servingStatus);
                            
                            // Write results immediately (write-through pattern)
                            writePredictionsToFile(
                                    outputFilePath,
                                    csvHeaders,
                                    rowDataList,
                                    predictions,
                                    outputResultColumn,
                                    currentBatchIndex == 0);
                            
                            int processedInBatch = Math.min(inputDataList.size(), predictions.size());
                            totalProcessedRecords.addAndGet(processedInBatch);
                            
                            log.info("Batch {} completed: {} input records, {} predictions, total: {}",
                                    currentBatchIndex, inputDataList.size(), predictions.size(),
                                    totalProcessedRecords.get());
                            
                            // Clear batch data for memory efficiency
                            inputDataList.clear();
                            predictions.clear();
                            
                        } catch (Exception e) {
                            log.error("Critical error processing batch {}: {}", 
                                    currentBatchIndex, e.getMessage(), e);
                            throw new RuntimeException(
                                    String.format("Batch %d processing failed: %s", 
                                            currentBatchIndex, e.getMessage()), e);
                        }
                    });
            
            log.info("CSV prediction processing completed: total records: {}, output: {}",
                    totalProcessedRecords.get(), outputFilePath);
            
        } catch (Exception e) {
            log.error("CSV prediction processing failed: {}", e.getMessage(), e);
            throw SecretpadException.of(FiErrorCode.FI_PREDICTION_EXECUTION_FAILED,
                    "CSV prediction processing failed: " + e.getMessage());
        }
    }
    
    /**
     * Write predictions to CSV file
     *
     * @param outputFilePath output file path
     * @param headers original CSV headers
     * @param rowDataList complete row data from input
     * @param predictions prediction results
     * @param outputResultColumn output result column name
     * @param isFirstBatch whether this is the first batch (for header writing)
     */
    private void writePredictionsToFile(
            String outputFilePath,
            String[] headers,
            List<String[]> rowDataList,
            List<String> predictions,
            String outputResultColumn,
            boolean isFirstBatch) throws IOException {
        
        // Validate input parameters
        if (headers == null || rowDataList == null || predictions == null) {
            throw new IllegalArgumentException("Headers, row data and predictions cannot be null");
        }
        
        int minSize = Math.min(rowDataList.size(), predictions.size());
        if (minSize == 0) {
            log.warn("No data to write - row data or predictions list is empty");
            return;
        }
        
        if (isFirstBatch) {
            // For first batch, create new file with extended headers
            try (FileWriter fileWriter = new FileWriter(outputFilePath, StandardCharsets.UTF_8);
                 BufferedWriter bufferedWriter = new BufferedWriter(fileWriter, DEFAULT_BUFFER_SIZE);
                 CSVWriter csvWriter = new CSVWriter(bufferedWriter)) {
                
                // Clean output column name
                String cleanedColumnName = cleanOutputColumnName(outputResultColumn);
                
                // Create extended headers with prediction column
                String[] extendedHeaders = new String[headers.length + 1];
                System.arraycopy(headers, 0, extendedHeaders, 0, headers.length);
                extendedHeaders[headers.length] = cleanedColumnName;
                
                // Write extended headers
                csvWriter.writeNext(extendedHeaders);
                
                // Write complete row data with predictions
                writeCompleteRowsStreaming(csvWriter, rowDataList, predictions, minSize);
                csvWriter.flush();
            }
        } else {
            // For subsequent batches, append data without headers
            try (FileWriter fileWriter = new FileWriter(outputFilePath, StandardCharsets.UTF_8, true);
                 BufferedWriter bufferedWriter = new BufferedWriter(fileWriter, DEFAULT_BUFFER_SIZE);
                 CSVWriter csvWriter = new CSVWriter(bufferedWriter)) {
                
                // Write complete row data with predictions
                writeCompleteRowsStreaming(csvWriter, rowDataList, predictions, minSize);
                csvWriter.flush();
            }
        }
        
        log.debug("Successfully wrote {} prediction records to file: {}", minSize, outputFilePath);
    }
    
    /**
     * Stream write complete CSV rows with predictions appended
     *
     * @param csvWriter CSV writer instance
     * @param rowDataList complete row data from input CSV
     * @param predictions predictions list
     * @param size number of records to write
     */
    private void writeCompleteRowsStreaming(
            CSVWriter csvWriter,
            List<String[]> rowDataList,
            List<String> predictions,
            int size) throws IOException {
        
        for (int i = 0; i < size; i++) {
            String[] originalRow = rowDataList.get(i);
            String prediction = predictions.get(i);
            
            // Create extended row with prediction appended
            String[] extendedRow = new String[originalRow.length + 1];
            System.arraycopy(originalRow, 0, extendedRow, 0, originalRow.length);
            extendedRow[originalRow.length] = prediction;
            
            csvWriter.writeNext(extendedRow);
            
            // Periodic flush for large datasets
            if (i > 0 && i % DEFAULT_BATCH_SIZE == 0) {
                csvWriter.flush();
            }
        }
    }
    
    /**
     * Clean output column name by removing quotes
     *
     * @param columnName column name
     * @return cleaned column name
     */
    private String cleanOutputColumnName(String columnName) {
        if (columnName != null && columnName.length() >= 2 &&
            columnName.startsWith("\"") && columnName.endsWith("\"")) {
            return columnName.substring(1, columnName.length() - 1);
        }
        return columnName;
    }
}



