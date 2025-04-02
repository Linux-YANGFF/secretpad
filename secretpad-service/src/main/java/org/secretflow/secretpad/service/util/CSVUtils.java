package org.secretflow.secretpad.service.util;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import com.csvreader.CsvReader;

public class CSVUtils {
    public static List<String> getColumnData(String filePath, String columnName) {
        List<String> columnData = new ArrayList<>();
        try {
            CsvReader reader = new CsvReader(filePath);
            reader.readHeaders(); // 读取表头

            int columnIndex = -1;
            String[] headers = reader.getHeaders();
            for (int i = 0; i < headers.length; i++) {
                if (headers[i].equalsIgnoreCase(columnName)) {
                    columnIndex = i;
                    break;
                }
            }

            if (columnIndex == -1) {
                throw new IllegalArgumentException("Column " + columnName + " not found in CSV file.");
            }

            while (reader.readRecord()) {
                columnData.add(reader.get(columnIndex));
            }
            reader.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
        return columnData;
    }

}
