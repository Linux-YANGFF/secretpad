package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.service.FiProjectJobService;
import org.secretflow.secretpad.service.model.fi.*;
import static org.secretflow.secretpad.service.model.fi.CreateFiProjectJobRequest.Party;
import org.secretflow.secretpad.service.model.serving.ResourceVO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;

/**
 * FiProjectJobController Test Class
 *
 * @author yangfangfan
 * @date 2025/04/17
 * Updated based on request/response classes and examples, using constants and mocks.
 */
class FiProjectJobControllerTest extends ControllerTest {

    @MockBean
    private FiProjectJobService fiProjectJobService;

    // Define constants for test data
    private static final String TEST_FI_PROJECT_ID = "test-fi-project-id";
    private static final String TEST_FI_JOB_ID = "test-fi-job-id";
    private static final String TEST_FI_JOB_NAME = "test-fi-job-name";
    private static final String TEST_DUPLICATE_FI_JOB_NAME = "duplicate-fi-job-name";
    private static final String TEST_FI_INITIATOR_NODE_ID = "test-initiator-node-id";
    private static final String TEST_FI_PARTNER_NODE_ID = "test-partner-node-id";
    private static final String TEST_FI_INITIATOR_TABLE_ID = "test-initiator-table-id";
    private static final String TEST_FI_PARTNER_TABLE_ID = "test-partner-table-id";
    private static final String TEST_FI_SOURCE_PROJECT_ID = "test-source-project-id";
    private static final String TEST_FI_MODEL_ID = "test-model-id";
    private static final String TEST_FI_INITIATOR_MODEL_NAME = "test-initiator-model";
    private static final String TEST_DATATABLE_ID_FOR_LIST = "test-dt-id-for-list";
    private static final String TEST_FI_RESULT_DOMAIN_ID = "test-fi-result-domain-id";
    private static final String TEST_INVALID_FI_JOB_ID = "invalid-fi-job-id";
    private static final String TEST_KEY_COLUMN = "id_key";
    private static final String TEST_RESULT_COLUMN = "prediction";
    private static final String TEST_OFFLINE_FEATURE_1 = "feature1_offline";
    private static final String TEST_ONLINE_FEATURE_1 = "feature1_online";
    private static final String TEST_OFFLINE_FEATURE_2 = "feature2_offline";
    private static final String TEST_ONLINE_FEATURE_2 = "feature2_online";


    @BeforeEach
    public void setUp() {
        // Ensure user has FI related API permissions
        UserContext.getUser().setApiResources(Set.of(
                ApiResourceCodeConstants.FI_JOB_CREATE,
                ApiResourceCodeConstants.FI_DATATABLE_LIST,
                ApiResourceCodeConstants.FI_JOB_LIST,
                ApiResourceCodeConstants.FI_JOB_STATUS,
                ApiResourceCodeConstants.FI_JOB_DELETE,
                ApiResourceCodeConstants.FI_JOB_CANCEL,
                ApiResourceCodeConstants.FI_JOB_STOP,
                ApiResourceCodeConstants.FI_JOB_RESTART
        ));
    }

    // Helper to create PartyConfig using constants
    private CreateFiProjectJobRequest.PartyConfig createTestPartyConfig(String nodeId, String joinId, String offlineFeature, String onlineFeature) {
        CreateFiProjectJobRequest.PartyConfig.Feature feature = CreateFiProjectJobRequest.PartyConfig.Feature.builder()
                .offlineName(offlineFeature)
                .onlineName(onlineFeature)
                .build();
        ResourceVO resource = ResourceVO.builder()
                .minCPU("0").maxCPU("0").minMemory("0Gi").maxMemory("0Gi").build();

        return CreateFiProjectJobRequest.PartyConfig.builder()
                .nodeId(nodeId)
                .joinId(joinId)
                .features(List.of(feature))
                .resources(List.of(resource))
                .build();
    }

    // Helper to create Party list using constants - removed due to compilation issues with inner classes
    // Will create parties directly in test methods instead

    @Test
    void createFiProjectJob() throws Exception {
        assertResponse(() -> {
            CreateFiProjectJobRequest request = CreateFiProjectJobRequest.builder()
                    .projectId(TEST_FI_PROJECT_ID)
                    .name(TEST_FI_JOB_NAME)
                    .description("Test FI Job Description")
                    .parties(List.of(
                              Party.builder()
                                      .role("initiator")
                                      .nodeId(TEST_FI_INITIATOR_NODE_ID)
                                      .tableId(TEST_FI_INITIATOR_TABLE_ID)
                                      .keyColumns(List.of(TEST_KEY_COLUMN))
                                      .build(),
                              Party.builder()
                                      .role("partner")
                                      .nodeId(TEST_FI_PARTNER_NODE_ID)
                                      .tableId(TEST_FI_PARTNER_TABLE_ID)
                                      .keyColumns(List.of(TEST_KEY_COLUMN))
                                      .build()
                      ))
                    .initiatorModel(TEST_FI_INITIATOR_MODEL_NAME)
                    .sourceProjectId(TEST_FI_SOURCE_PROJECT_ID)
                    .modelId(TEST_FI_MODEL_ID)
                    .receiverParties(List.of(TEST_FI_INITIATOR_NODE_ID, TEST_FI_PARTNER_NODE_ID))
                    .resultColumns(TEST_RESULT_COLUMN)
                    .partyConfigs(List.of(
                            createTestPartyConfig(TEST_FI_INITIATOR_NODE_ID, TEST_KEY_COLUMN, TEST_OFFLINE_FEATURE_1, TEST_ONLINE_FEATURE_1),
                            createTestPartyConfig(TEST_FI_PARTNER_NODE_ID, TEST_KEY_COLUMN, TEST_OFFLINE_FEATURE_2, TEST_ONLINE_FEATURE_2)
                    ))
                    .build();

            CreateFiProjectJobVO response = CreateFiProjectJobVO.builder()
                    .jobId(TEST_FI_JOB_ID)
                    .name(TEST_FI_JOB_NAME)
                    .status("PENDING_APPROVAL") // Initial status
                    .build();

            Mockito.when(fiProjectJobService.createJob(any(CreateFiProjectJobRequest.class)))
                    .thenReturn(response);

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "createFiProjectJob", CreateFiProjectJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void createFiProjectJobWithInvalidParams() throws Exception {
        assertErrorCode(() -> {
            // Missing mandatory 'name' field
            CreateFiProjectJobRequest request = CreateFiProjectJobRequest.builder()
                    .projectId(TEST_FI_PROJECT_ID)
                    // .name(TEST_FI_JOB_NAME) // Missing name
                    .parties(List.of(
                              Party.builder()
                                      .role("initiator")
                                      .nodeId(TEST_FI_INITIATOR_NODE_ID)
                                      .tableId(TEST_FI_INITIATOR_TABLE_ID)
                                      .keyColumns(List.of(TEST_KEY_COLUMN))
                                      .build(),
                              Party.builder()
                                      .role("partner")
                                      .nodeId(TEST_FI_PARTNER_NODE_ID)
                                      .tableId(TEST_FI_PARTNER_TABLE_ID)
                                      .keyColumns(List.of(TEST_KEY_COLUMN))
                                      .build()
                      ))
                    .initiatorModel(TEST_FI_INITIATOR_MODEL_NAME)
                    .sourceProjectId(TEST_FI_SOURCE_PROJECT_ID)
                    .modelId(TEST_FI_MODEL_ID)
                    .receiverParties(List.of(TEST_FI_INITIATOR_NODE_ID, TEST_FI_PARTNER_NODE_ID))
                    .resultColumns(TEST_RESULT_COLUMN)
                    .partyConfigs(List.of(
                            createTestPartyConfig(TEST_FI_INITIATOR_NODE_ID, TEST_KEY_COLUMN, TEST_OFFLINE_FEATURE_1, TEST_ONLINE_FEATURE_1),
                            createTestPartyConfig(TEST_FI_PARTNER_NODE_ID, TEST_KEY_COLUMN, TEST_OFFLINE_FEATURE_2, TEST_ONLINE_FEATURE_2)
                    ))
                    .build();

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "createFiProjectJob", CreateFiProjectJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.VALIDATION_ERROR); // Expect validation error due to @NotBlank etc.
    }

    @Test
    void createFiProjectJobWithDuplicateName() throws Exception {
        assertErrorCode(() -> {
             CreateFiProjectJobRequest request = CreateFiProjectJobRequest.builder()
                    .projectId(TEST_FI_PROJECT_ID)
                    .name(TEST_DUPLICATE_FI_JOB_NAME) // Use the duplicate name constant
                    .description("Test FI Job Description")
                    .parties(List.of(
                             Party.builder()
                                     .role("initiator")
                                     .nodeId(TEST_FI_INITIATOR_NODE_ID)
                                     .tableId(TEST_FI_INITIATOR_TABLE_ID)
                                     .keyColumns(List.of(TEST_KEY_COLUMN))
                                     .build(),
                             Party.builder()
                                     .role("partner")
                                     .nodeId(TEST_FI_PARTNER_NODE_ID)
                                     .tableId(TEST_FI_PARTNER_TABLE_ID)
                                     .keyColumns(List.of(TEST_KEY_COLUMN))
                                     .build()
                     ))
                    .initiatorModel(TEST_FI_INITIATOR_MODEL_NAME)
                    .sourceProjectId(TEST_FI_SOURCE_PROJECT_ID)
                    .modelId(TEST_FI_MODEL_ID)
                    .receiverParties(List.of(TEST_FI_INITIATOR_NODE_ID, TEST_FI_PARTNER_NODE_ID))
                    .resultColumns(TEST_RESULT_COLUMN)
                    .partyConfigs(List.of(
                            createTestPartyConfig(TEST_FI_INITIATOR_NODE_ID, TEST_KEY_COLUMN, TEST_OFFLINE_FEATURE_1, TEST_ONLINE_FEATURE_1),
                            createTestPartyConfig(TEST_FI_PARTNER_NODE_ID, TEST_KEY_COLUMN, TEST_OFFLINE_FEATURE_2, TEST_ONLINE_FEATURE_2)
                    ))
                    .build();

            Mockito.when(fiProjectJobService.createJob(any(CreateFiProjectJobRequest.class)))
                    .thenThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NAME_DUPLICATE)); // Use standard duplicate error code

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "createFiProjectJob", CreateFiProjectJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NAME_DUPLICATE);
    }

    @Test
    void listFiJobs() throws Exception {
        assertResponse(() -> {
            FiJobListRequest request = FiJobListRequest.builder()
                    .page(1)
                    .pageSize(10)
                    .initiator(1)
                    .partner(0)
                    .status("SUCCEED")
                    .build();

            FiJobListVO.FiJobItemVO item = FiJobListVO.FiJobItemVO.builder()
                    .projectId(TEST_FI_PROJECT_ID)
                    .jobId(TEST_FI_JOB_ID)
                    .jobName(TEST_FI_JOB_NAME)
                    .status("SUCCEED")
                    .initiator(TEST_FI_INITIATOR_NODE_ID)
                    .partner(TEST_FI_PARTNER_NODE_ID)
                    .modelId(TEST_FI_MODEL_ID)
                    .sourceProjectId(TEST_FI_SOURCE_PROJECT_ID)
                    .build();

            FiJobListVO response = FiJobListVO.builder()
                    .fiJobs(List.of(item))
                    .total(1)
                    .build();

            Mockito.when(fiProjectJobService.listFiJobs(any(FiJobListRequest.class)))
                    .thenReturn(response);

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "listFiJobs", FiJobListRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void listFiJobsEmpty() throws Exception {
        assertResponse(() -> {
             FiJobListRequest request = FiJobListRequest.builder()
                    .page(1)
                    .pageSize(10)
                    .build();

            FiJobListVO response = FiJobListVO.builder()
                    .fiJobs(Collections.emptyList())
                    .total(0)
                    .build();

            Mockito.when(fiProjectJobService.listFiJobs(any(FiJobListRequest.class)))
                    .thenReturn(response);

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "listFiJobs", FiJobListRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void getFiJobStatus() throws Exception {
        assertResponse(() -> {
            FiJobStatusRequest request = FiJobStatusRequest.builder()
                    .jobIds(List.of(TEST_FI_JOB_ID))
                    .build();

            FiJobStatusVO.TaskStatus taskStatus = FiJobStatusVO.TaskStatus.builder()
                    .jobId(TEST_FI_JOB_ID)
                    .taskId(TEST_FI_JOB_ID + "-task0") // Example task ID
                    .status("Running")
                    .finished(false)
                    .domainDataID(TEST_FI_RESULT_DOMAIN_ID)
                    .build();
            FiJobStatusVO response = FiJobStatusVO.builder()
                    .taskStatusList(List.of(taskStatus))
                    .build();

            Mockito.when(fiProjectJobService.getFiJobStatus(any(FiJobStatusRequest.class)))
                    .thenReturn(response);

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "getFiJobStatus", FiJobStatusRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void getFiJobStatusWithEmptyIds() throws Exception {
        assertErrorCode(() -> {
            FiJobStatusRequest request = FiJobStatusRequest.builder()
                .jobIds(List.of()) // Empty list triggers validation
                .build();

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "getFiJobStatus", FiJobStatusRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.VALIDATION_ERROR);
    }


    @Test
    void deleteFiJob() throws Exception {
        assertResponseWithEmptyData(() -> {
            DeleteFiJobRequest request = DeleteFiJobRequest.builder()
                    .jobId(TEST_FI_JOB_ID)
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doNothing().when(fiProjectJobService).deleteFiJob(any(DeleteFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "deleteFiJob", DeleteFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void deleteFiJobWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            DeleteFiJobRequest request = DeleteFiJobRequest.builder()
                    .jobId(TEST_INVALID_FI_JOB_ID) // Use invalid ID constant
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS))
                    .when(fiProjectJobService).deleteFiJob(any(DeleteFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "deleteFiJob", DeleteFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
    }

    @Test
    void cancelFiJob() throws Exception {
        assertResponseWithEmptyData(() -> {
            CancelFiJobRequest request = CancelFiJobRequest.builder()
                    .jobId(TEST_FI_JOB_ID)
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doNothing().when(fiProjectJobService).cancelFiJob(any(CancelFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "cancelFiJob", CancelFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void cancelFiJobWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            CancelFiJobRequest request = CancelFiJobRequest.builder()
                    .jobId(TEST_INVALID_FI_JOB_ID) // Use invalid ID constant
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS))
                    .when(fiProjectJobService).cancelFiJob(any(CancelFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "cancelFiJob", CancelFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
    }

    @Test
    void cancelFiJobWithInvalidStatus() throws Exception {
        assertErrorCode(() -> {
            CancelFiJobRequest request = CancelFiJobRequest.builder()
                    .jobId(TEST_FI_JOB_ID) // Use a valid job ID
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            // Mock service to throw invalid status error
            doThrow(SecretpadException.of(JobErrorCode.INVALID_JOB_STATUS, "Job is already finished"))
                    .when(fiProjectJobService).cancelFiJob(any(CancelFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "cancelFiJob", CancelFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.INVALID_JOB_STATUS);
    }

    @Test
    void stopFiJob() throws Exception {
        assertResponseWithEmptyData(() -> {
            StopFiJobRequest request = StopFiJobRequest.builder()
                    .jobId(TEST_FI_JOB_ID)
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doNothing().when(fiProjectJobService).stopFiJob(any(StopFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "stopFiJob", StopFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void stopFiJobWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            StopFiJobRequest request = StopFiJobRequest.builder()
                    .jobId(TEST_INVALID_FI_JOB_ID)
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS))
                    .when(fiProjectJobService).stopFiJob(any(StopFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "stopFiJob", StopFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
    }

    @Test
    void stopFiJobWithInvalidStatus() throws Exception {
        assertErrorCode(() -> {
            StopFiJobRequest request = StopFiJobRequest.builder()
                    .jobId(TEST_FI_JOB_ID)
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.INVALID_JOB_STATUS, "Job is not running"))
                    .when(fiProjectJobService).stopFiJob(any(StopFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "stopFiJob", StopFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.INVALID_JOB_STATUS);
    }

    @Test
    void restartFiJob() throws Exception {
        assertResponseWithEmptyData(() -> {
            RestartFiJobRequest request = RestartFiJobRequest.builder()
                    .jobId(TEST_FI_JOB_ID)
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doNothing().when(fiProjectJobService).restartFiJob(any(RestartFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "restartFiJob", RestartFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void restartFiJobWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            RestartFiJobRequest request = RestartFiJobRequest.builder()
                    .jobId(TEST_INVALID_FI_JOB_ID)
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS))
                    .when(fiProjectJobService).restartFiJob(any(RestartFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "restartFiJob", RestartFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
    }

    @Test
    void restartFiJobWithInvalidStatus() throws Exception {
        assertErrorCode(() -> {
            RestartFiJobRequest request = RestartFiJobRequest.builder()
                    .jobId(TEST_FI_JOB_ID)
                    .nodeId(TEST_FI_INITIATOR_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.INVALID_JOB_STATUS, "Job cannot be restarted"))
                    .when(fiProjectJobService).restartFiJob(any(RestartFiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(FiProjectJobController.class, "restartFiJob", RestartFiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.INVALID_JOB_STATUS);
    }
}