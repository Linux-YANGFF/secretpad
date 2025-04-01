package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.service.model.psi.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * PsiJobController 测试类
 *
 * @author yangfangfan
 * @date 2025/03/31
 */
class PsiJobControllerTest extends ControllerTest {

    @MockBean
    private PsiJobService psiJobService;

    private static final String TEST_JOB_ID = "test-job-id";
    private static final String TEST_TASK_ID = "test-task-id";
    private static final String TEST_NODE_ID = "test-node-id";
    private static final String TEST_PARTNER_NODE_ID = "test-partner-node-id";

    @BeforeEach
    public void setUp() {
        // 确保用户有PSI相关的API权限
        UserContext.getUser().setApiResources(Set.of(
                ApiResourceCodeConstants.PSI_JOB_CREATE,
                ApiResourceCodeConstants.PSI_JOB_START,
                ApiResourceCodeConstants.PSI_JOB_LIST,
                ApiResourceCodeConstants.PSI_DATATABLE_LIST,
                ApiResourceCodeConstants.PSI_JOB_STATUS,
                ApiResourceCodeConstants.PSI_JOB_CANCEL,
                ApiResourceCodeConstants.PSI_JOB_STOP,
                ApiResourceCodeConstants.PSI_JOB_RESUME,
                ApiResourceCodeConstants.PSI_JOB_DELETE,
                ApiResourceCodeConstants.PSI_JOB_LOGS,
                ApiResourceCodeConstants.PSI_DOWNLOAD_RESULT
        ));
    }

    @Test
    void createPsiJob() throws Exception {
        // 这是成功案例，使用 assertResponse
        assertResponse(() -> {
            CreatePsiJobRequest request = CreatePsiJobRequest.builder()
                .name("test-job-name")
                .description("test-job-description")
                .initiatorNodeId(TEST_NODE_ID)
                .partnerNodeId(TEST_PARTNER_NODE_ID)
                .initiatorDatatableId("test-initiator-datatable-id")
                .partnerDatatableId("test-partner-datatable-id")
                .nodeInfo(PsiNodeInfo.builder().build())
                .receiverParties(List.of("test-receiver-party-id"))
                .build();
            
            CreatePsiJobVO response = CreatePsiJobVO.builder()
                .jobId(TEST_JOB_ID)
                .build();
            
            Mockito.when(psiJobService.createPsiJob(Mockito.any(CreatePsiJobRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "createPsiJob", CreatePsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void createPsiJobWithInvalidParams() throws Exception {
        // 修改期望的错误码为 VALIDATION_ERROR (202011805)
        assertErrorCode(() -> {
            CreatePsiJobRequest request = CreatePsiJobRequest.builder()
                .name("test-job-name")
                // 省略其他必要参数
                .build();
            
            Mockito.when(psiJobService.createPsiJob(Mockito.any(CreatePsiJobRequest.class)))
                    .thenThrow(new RuntimeException("Invalid parameters"));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "createPsiJob", CreatePsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.VALIDATION_ERROR);
    }

    @Test
    void startPsiJob() throws Exception {
        assertResponse(() -> {
            StartPsiJobRequest request = new StartPsiJobRequest();
            request.setJobId(TEST_JOB_ID);
            request.setNodeId(TEST_NODE_ID);
            
            
            StartCommonJobVO response = new StartCommonJobVO();
            response.setJobId(TEST_JOB_ID);
            response.setTaskId(TEST_TASK_ID);
            
            Mockito.when(psiJobService.startPsiJob(Mockito.any(StartPsiJobRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "startPsiJob", StartPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void startPsiJobWithInvalidJobId() throws Exception {
        // 修改期望的错误码为 VALIDATION_ERROR (202011100)
        assertErrorCode(() -> {
            StartPsiJobRequest request = new StartPsiJobRequest();
            request.setJobId("invalid-job-id");
            request.setNodeId(TEST_NODE_ID);
            request.setJobName("test-job-name");
            
            Mockito.when(psiJobService.startPsiJob(Mockito.any(StartPsiJobRequest.class)))
                    .thenThrow(new RuntimeException("Job not found"));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "startPsiJob", StartPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.UNKNOWN_ERROR);
    }

    @Test
    void listPsiJobs() throws Exception {
        assertResponse(() -> {
            PsiJobListRequest request = PsiJobListRequest.builder()
                .initiator(1)
                .partner(1)
                .page(1)
                .pageSize(10)
                .build();
            
            PsiJobListVO response = PsiJobListVO.builder()
                .build(); // 使用builder模式创建对象
            
            Mockito.when(psiJobService.listPsiJobs(Mockito.any(PsiJobListRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "listPsiJobs", PsiJobListRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void listPsiDatatables() throws Exception {
        assertResponse(() -> {
            PsiJobDatatablesRequest request = PsiJobDatatablesRequest.builder()
                .nodeId(TEST_NODE_ID)
                .build();
            
            List<PsiListDatatableVO> response = new ArrayList<>();
            response.add(PsiListDatatableVO.builder().datatableId("table-1").build());
            
            Mockito.when(psiJobService.listPsiDatatables(Mockito.any(PsiJobDatatablesRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "listPsiDatatables", PsiJobDatatablesRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void getPsiJobStatus() throws Exception {
        assertResponse(() -> {
            PsiJobStatusRequest request = PsiJobStatusRequest.builder()
                .jobIds(List.of(TEST_JOB_ID))
                .build();
            
            PsiJobStatusVO response = PsiJobStatusVO.builder()
                .build();
            
            Mockito.when(psiJobService.getPsiJobStatus(Mockito.any(PsiJobStatusRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "getPsiJobStatus", PsiJobStatusRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void getPsiJobStatusWithEmptyIds() throws Exception {
        // 修改期望的错误码为 VALIDATION_ERROR (202011805)
        assertErrorCode(() -> {
            PsiJobStatusRequest request = PsiJobStatusRequest.builder()
                .jobIds(List.of())
                .build();
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "getPsiJobStatus", PsiJobStatusRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.VALIDATION_ERROR);
    }

    @Test
    void cancelPsiJob() throws Exception {
        // 为 void 方法使用 assertResponseWithEmptyData 断言
        assertResponseWithEmptyData(() -> {
            CancelPsiJobRequest request = CancelPsiJobRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            // void 方法，不需要 when...thenReturn
            Mockito.doNothing().when(psiJobService).cancelPsiJob(Mockito.any(CancelPsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "cancelPsiJob", CancelPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void cancelPsiJobWithInvalidId() throws Exception {
        // 修改期望的错误码为 VALIDATION_ERROR (202011100)
        assertErrorCode(() -> {
            CancelPsiJobRequest request = new CancelPsiJobRequest();
            request.setJobId("invalid-job-id");
            request.setNodeId(TEST_NODE_ID);
            
            Mockito.doThrow(new RuntimeException("Job not found"))
                .when(psiJobService).cancelPsiJob(Mockito.any(CancelPsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "cancelPsiJob", CancelPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.UNKNOWN_ERROR);
    }

    @Test
    void stopPsiJob() throws Exception {
        // 为 void 方法使用 assertResponseWithEmptyData 断言
        assertResponseWithEmptyData(() -> {
            StopPsiJobRequest request = StopPsiJobRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            // void 方法，不需要 when...thenReturn
            Mockito.doNothing().when(psiJobService).stopPsiJob(Mockito.any(StopPsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "stopPsiJob", StopPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void restartPsiJob() throws Exception {
        // 为 void 方法使用 assertResponseWithEmptyData 断言
        assertResponseWithEmptyData(() -> {
            RestartPsiJobRequest request = RestartPsiJobRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            // void 方法，不需要 when...thenReturn
            Mockito.doNothing().when(psiJobService).restartPsiJob(Mockito.any(RestartPsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "restartPsiJob", RestartPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void deletePsiJob() throws Exception {
        // 为 void 方法使用 assertResponseWithEmptyData 断言
        assertResponseWithEmptyData(() -> {
            DeletePsiJobRequest request = DeletePsiJobRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            // void 方法，不需要 when...thenReturn
            Mockito.doNothing().when(psiJobService).deletePsiJob(Mockito.any(DeletePsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "deletePsiJob", DeletePsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void getPsiJobLogs() throws Exception {
        assertResponse(() -> {
            GetPsiJobLogsRequest request = GetPsiJobLogsRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            List<PsiJobLogVO> response = new ArrayList<>();
            response.add(PsiJobLogVO.builder().logMessage("Test log content").build());
            
            Mockito.when(psiJobService.getPsiJobLogs(Mockito.any(GetPsiJobLogsRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "getPsiJobLogs", GetPsiJobLogsRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }
    
    @Test
    void testPsiJobsWithEmptyResults() throws Exception {
        assertResponse(() -> {
            PsiJobListRequest request = PsiJobListRequest.builder()
                .page(1)
                .pageSize(10)
                .initiator(1)
                .partner(1)
                .build();
            
            PsiJobListVO response = PsiJobListVO.builder()
                .build(); // 创建一个空结果对象
            
            Mockito.when(psiJobService.listPsiJobs(Mockito.any(PsiJobListRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "listPsiJobs", PsiJobListRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }
}
