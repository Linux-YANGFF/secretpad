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
} 