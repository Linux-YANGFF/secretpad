package org.secretflow.secretpad.service.constant;

/**
 * 数据表相关常量
 */
public class DatatableConstants {

    /**
     * PSI项目ID
     */
    public static final String PSI_PROJECT_ID = "PSI";

    /**
     * PSI任务数据表名称
     */
    public static final String PSI_TASK_DATATABLE_NAME = "psi-task-";
    
    /**
     * 联合预测PSI任务数据表名称前缀
     */
    public static final String FI_PSI_TASK_PREFIX = "fi-psi-task-";

    /**
     * secretflow-image
     */
    public static final String SECRET_FLOW_IMAGE = "secretflow-image";
    
    /**
     * default-data-source
     */
    public static final String DEFAULT_DATASOURCE = "default-data-source";

    /**
     * SPU设备配置
     */
    public static final String SPU_CONFIG = "{\"runtime_config\":{\"protocol\":\"SEMI2K\",\"field\":\"FM128\"},\"link_desc\":{\"connect_retry_times\":60,\"connect_retry_interval_ms\":1000,\"brpc_channel_protocol\":\"http\",\"brpc_channel_connection_type\":\"pooled\",\"recv_timeout_ms\":1200000,\"http_timeout_ms\":1200000}}";
    
    /**
     * HEU设备配置
     */
    public static final String HEU_CONFIG = "{\"mode\": \"PHEU\", \"schema\": \"paillier\", \"key_size\": 2048}";

    /**
     * 数据源名称键
     */
    public static final String DATASOURCE_NAME_KEY = "DatasourceName";
    
    /**
     * 数据源类型键
     */
    public static final String DATASOURCE_TYPE_KEY = "DatasourceType";
    
    /**
     * 默认数据源类型
     */
    public static final String DEFAULT_DATASOURCE_TYPE = "LOCAL";
    
    /**
     * 列名键
     */
    public static final String COLUMN_NAME_KEY = "name";
    
    /**
     * 列类型键
     */
    public static final String COLUMN_TYPE_KEY = "type";

    /**
     * 联合预测项目ID
     */
    public static final String FI_PROJECT_ID = "FI";
    
    /**
     * 联合预测任务类型
     */
    public static final String FI_JOB_TYPE = "fi";
    
    /**
     * 联合预测PSI模型引擎类型
     */
    public static final String FI_PSI_ENGINE_TYPE = "fi-psi";
    
    /**
     * 联合预测最大并行度
     */
    public static final int FI_MAX_PARALLELISM = 1;
    
    /**
     * 联合预测数据源ID前缀
     */
    public static final String FI_DATASOURCE_ID_PREFIX = "fi-datasource-";
    
    /**
     * 联合预测任务表名前缀
     */
    public static final String FI_TASK_DATATABLE_NAME = "fi-";

    /**
     * 联合预测结果数据表名前缀
     */
    public static final String FI_RESULT_TABLE_PREFIX = "prediction_result_";

    /**
     * 联合预测结果数据表名后缀
     */
    public static final String FI_RESULT_TABLE_SUFFIX = ".csv";

    /**
     * 生成联合预测结果文件名
     *
     * @param jobId 作业ID
     * @return 结果文件名
     */
    public static String generateFiResultFileName(String jobId) {
        return FI_RESULT_TABLE_PREFIX + jobId + FI_RESULT_TABLE_SUFFIX;
    }
    
    /**
     * 联合预测PSI输出URI前缀
     */
    public static final String FI_PSI_OUTPUT_URI_PREFIX = "fi-psi-";

    /**
     * 联合预测服务ID前缀
     */
    public static final String FI_SERVING_ID_PREFIX = "fi-serving-";


    /**
     * 文件分隔符
     */
    public static final String FILE_SEPARATOR = "/";
    
    /**
     * 禁止实例化
     */
    private DatatableConstants() {
        throw new IllegalStateException("Utility class");
    }
}