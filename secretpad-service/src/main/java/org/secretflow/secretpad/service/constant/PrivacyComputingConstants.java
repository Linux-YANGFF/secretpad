package org.secretflow.secretpad.service.constant;

/**
 * Privacy computing constants
 * 
 * @author yangfangfan
 * @date 2025/01/15
 */
public class PrivacyComputingConstants {
    
    // Task types
    public static final String PSI_TASK_TYPE = "PSI";
    public static final String FI_TASK_TYPE = "FI";
    
    // Field names
    public static final String PARTIES_FIELD = "parties";
    public static final String INITIATOR_NAME_FIELD = "initiatorName";
    public static final String DATATABLE_ID_FIELD = "datatableId";
    public static final String DATATABLES_FIELD = "datatables";
    public static final String NODE_ID_FIELD = "nodeId";
    public static final String NODE_NAME_FIELD = "nodeName";
    public static final String DATATABLE_NAME_FIELD = "datatableName";
    public static final String INST_ID_FIELD = "instId";
    public static final String INST_NAME_FIELD = "instName";
    public static final String FEATURES_FIELD = "features";
    public static final String KEYS_FIELD = "keys";
    public static final String RESULT_COLUMNS_FIELD = "resultColumns";
    public static final String MODEL_ID_FIELD = "modelId";
    
    // TaskDetailBuilder field names
    public static final String JOB_ID_FIELD = "jobId";
    public static final String JOB_NAME_FIELD = "jobName";
    public static final String DESCRIPTION_FIELD = "description";
    public static final String STATUS_FIELD = "status";
    public static final String CREATE_TIME_FIELD = "createTime";
    public static final String START_TIME_FIELD = "startTime";
    public static final String FINISHED_TIME_FIELD = "finishedTime";
    public static final String ERROR_FIELD = "error";
    public static final String NODE_DEF_FIELD = "nodeDef";
    public static final String NODES_FIELD = "nodes";
    public static final String INSTS_FIELD = "insts";
    public static final String RECEIVER_PARTIES_FIELD = "receiverParties";
    public static final String PARTY_VOTE_INFOS_FIELD = "partyVoteInfos";
    public static final String DOMAIN_DATA_ID_FIELD = "domainDataId";
    public static final String VOTE_ID_FIELD = "voteId";
    public static final String SOURCE_PROJECT_ID_FIELD = "sourceProjectId";
    public static final String SOURCE_PROJECT_NAME_FIELD = "sourceProjectName";
    public static final String MODEL_NAME_FIELD = "modelName";
    public static final String MODEL_STATS_FIELD = "modelStats";
    public static final String SERVING_ID_FIELD = "servingId";
    public static final String SERVING_INPUT_CONFIG_FIELD = "servingInputConfig";
    public static final String PROJECT_ID_FIELD = "projectId";
    public static final String PARTY_ENDPOINTS_FIELD = "partyEndpoints";
    public static final String PARTY_CONFIG_FIELD = "partyConfig";
    public static final String MODEL_INFO_FIELD = "modelInfo";
    public static final String SERVING_INFO_FIELD = "servingInfo";
    public static final String DATATABLE_NAME_MAP_FIELD = "datatableNameMap";
    public static final String INITIATOR_DT_NAME_FIELD = "initiatorDtName";
    public static final String PARTNER_DT_NAME_FIELD = "partnerDtName";
    
    // Domain data ID prefixes and suffixes
    public static final String PSI_DOMAIN_DATA_PREFIX = "psi-";
    public static final String FI_DOMAIN_DATA_PREFIX = "fi-result-";
    public static final String DOMAIN_DATA_SUFFIX = "-output";
    public static final String RESULT_OUTPUT_SUFFIX = "-result-output";
    
    // Special node identifiers
    public static final String CENTER_NODE_ID = "kuscia-system";
    public static final String CENTER_NODE_NAME = "Center Node";
    
    // Common values
    public static final String EMPTY_STRING = "";
    public static final int DEFAULT_PAGE_SIZE = 20;
    
    private PrivacyComputingConstants() {
        // Private constructor to prevent instantiation
    }
}

