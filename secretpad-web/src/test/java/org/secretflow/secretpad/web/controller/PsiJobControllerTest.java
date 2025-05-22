package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.errorcode.JobErrorCode;
import org.secretflow.secretpad.common.errorcode.SystemErrorCode;
import org.secretflow.secretpad.common.errorcode.DataErrorCode;
import org.secretflow.secretpad.common.errorcode.PsiJobErrorCode;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.common.util.UserContext;
import org.secretflow.secretpad.service.PsiJobService;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.service.model.data.DownloadInfo;
import org.secretflow.secretpad.service.model.psi.*;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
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
    private static final String TEST_DOMAIN_DATA_ID_AS_JOB_ID = "psi-result-job-123";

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
                ApiResourceCodeConstants.PSI_JOB_RESTART,
                ApiResourceCodeConstants.PSI_JOB_DELETE,
                ApiResourceCodeConstants.PSI_JOB_LOGS,
                ApiResourceCodeConstants.PSI_JOB_DETAIL_LOGS,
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
            
            Mockito.when(psiJobService.createPsiJob(any(CreatePsiJobRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "createPsiJob", CreatePsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void createPsiJobWithInvalidParams() throws Exception {
        // 测试参数校验失败
        assertErrorCode(() -> {
            CreatePsiJobRequest request = CreatePsiJobRequest.builder()
                .name("test-job-name")
                // 省略其他必要参数
                .partnerNodeId(TEST_PARTNER_NODE_ID)
                .initiatorDatatableId("test-initiator-datatable-id")
                .partnerDatatableId("test-partner-datatable-id")
                .nodeInfo(PsiNodeInfo.builder().build())
                .receiverParties(List.of("test-receiver-party-id"))
                .build();

            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "createPsiJob", CreatePsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.VALIDATION_ERROR); // @Valid 失败通常返回 VALIDATION_ERROR
    }

    @Test
    void startPsiJob() throws Exception {
        assertResponse(() -> {
            StartPsiJobRequest request = new StartPsiJobRequest();
            request.setJobId(TEST_JOB_ID);
            request.setNodeId(TEST_NODE_ID);
            request.setJobName("test-job-name"); // 确保设置了 jobName
            
            StartCommonJobVO response = new StartCommonJobVO();
            response.setJobId(TEST_JOB_ID);
            response.setTaskId(TEST_TASK_ID);
            
            Mockito.when(psiJobService.startPsiJob(any(StartPsiJobRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "startPsiJob", StartPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void startPsiJobWithInvalidJobId() throws Exception {
        // 测试业务逻辑错误，例如 Job 不存在
        assertErrorCode(() -> {
            StartPsiJobRequest request = new StartPsiJobRequest();
            request.setJobId("invalid-job-id"); // 使用无效ID
            request.setNodeId(TEST_NODE_ID);
            request.setJobName("test-job-name");
            
            // 模拟 Service 层抛出 Job 不存在的异常
            Mockito.when(psiJobService.startPsiJob(any(StartPsiJobRequest.class)))
                    .thenThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS)); // 使用静态工厂方法
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "startPsiJob", StartPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS); // 期望捕获到业务异常对应的错误码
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
            
            // 构建一个包含数据的响应
            PsiJobListVO.PsiJobItemVO item = PsiJobListVO.PsiJobItemVO.builder().jobId(TEST_JOB_ID).jobName("job1").build();
            PsiJobListVO response = PsiJobListVO.builder()
                .psiJobs(List.of(item))
                .total(1)
                .build();
            
            Mockito.when(psiJobService.listPsiJobs(any(PsiJobListRequest.class)))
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

            List<PsiListDatatableVO> responseList = new ArrayList<>();
            responseList.add(PsiListDatatableVO.builder()
                .datatableId("table1_id")
                .datatableName("table1_name")
                .nodeId(TEST_NODE_ID)
                .schema(List.of(DatatableDTO.TableColumnDTO.builder().colName("id").colType("string").build()))
                .build());

            Mockito.when(psiJobService.listPsiDatatables(any(PsiJobDatatablesRequest.class)))
                    .thenReturn(responseList);

            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "listPsiDatatables", PsiJobDatatablesRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void listPsiDatatablesWithError() throws Exception {
        assertErrorCode(() -> {
            PsiJobDatatablesRequest request = PsiJobDatatablesRequest.builder()
                    .nodeId(TEST_NODE_ID)
                    .build();

            // 模拟 Service 层抛出异常，例如节点不存在或查询失败
            Mockito.when(psiJobService.listPsiDatatables(any(PsiJobDatatablesRequest.class)))
                    .thenThrow(SecretpadException.of(SystemErrorCode.UNKNOWN_ERROR)); // 使用静态工厂方法

            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "listPsiDatatables", PsiJobDatatablesRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.UNKNOWN_ERROR); // 期望捕获到对应的错误码
    }

    @Test
    void getPsiJobStatus() throws Exception {
        assertResponse(() -> {
            PsiJobStatusRequest request = PsiJobStatusRequest.builder()
                .jobIds(List.of(TEST_JOB_ID))
                .build();
            
            PsiJobStatusVO.TaskStatus taskStatus = PsiJobStatusVO.TaskStatus.builder()
                .jobId(TEST_JOB_ID)
                .taskId(TEST_TASK_ID)
                .status("Running")
                .build();
            PsiJobStatusVO response = PsiJobStatusVO.builder()
                .taskStatusList(List.of(taskStatus))
                .build();
            
            Mockito.when(psiJobService.getPsiJobStatus(any(PsiJobStatusRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "getPsiJobStatus", PsiJobStatusRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void getPsiJobStatusWithEmptyIds() throws Exception {
        // 测试参数校验失败 (jobIds 不能为空)
        assertErrorCode(() -> {
            PsiJobStatusRequest request = PsiJobStatusRequest.builder()
                .jobIds(List.of()) // 空列表
                .build();
            
            // @NotEmpty 会先校验
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "getPsiJobStatus", PsiJobStatusRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, SystemErrorCode.VALIDATION_ERROR);
    }

    @Test
    void cancelPsiJob() throws Exception {
        assertResponseWithEmptyData(() -> {
            CancelPsiJobRequest request = CancelPsiJobRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            Mockito.doNothing().when(psiJobService).cancelPsiJob(any(CancelPsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "cancelPsiJob", CancelPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void cancelPsiJobWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            CancelPsiJobRequest request = CancelPsiJobRequest.builder()
                    .jobId("invalid-job-id")
                    .nodeId(TEST_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS))
                    .when(psiJobService).cancelPsiJob(any(CancelPsiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "cancelPsiJob", CancelPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
    }

    @Test
    void stopPsiJob() throws Exception {
        assertResponseWithEmptyData(() -> {
            StopPsiJobRequest request = StopPsiJobRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            Mockito.doNothing().when(psiJobService).stopPsiJob(any(StopPsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "stopPsiJob", StopPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void stopPsiJobWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            StopPsiJobRequest request = StopPsiJobRequest.builder()
                    .jobId("invalid-job-id")
                    .nodeId(TEST_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS))
                    .when(psiJobService).stopPsiJob(any(StopPsiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "stopPsiJob", StopPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
    }

    @Test
    void restartPsiJob() throws Exception {
        assertResponseWithEmptyData(() -> {
            RestartPsiJobRequest request = RestartPsiJobRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            Mockito.doNothing().when(psiJobService).restartPsiJob(any(RestartPsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "restartPsiJob", RestartPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void restartPsiJobWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            RestartPsiJobRequest request = RestartPsiJobRequest.builder()
                    .jobId("invalid-job-id")
                    .nodeId(TEST_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS))
                    .when(psiJobService).restartPsiJob(any(RestartPsiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "restartPsiJob", RestartPsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
    }

    @Test
    void deletePsiJob() throws Exception {
        assertResponseWithEmptyData(() -> {
            DeletePsiJobRequest request = DeletePsiJobRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            Mockito.doNothing().when(psiJobService).deletePsiJob(any(DeletePsiJobRequest.class));
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "deletePsiJob", DeletePsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void deletePsiJobWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            DeletePsiJobRequest request = DeletePsiJobRequest.builder()
                    .jobId("invalid-job-id")
                    .nodeId(TEST_NODE_ID)
                    .build();

            doThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS))
                    .when(psiJobService).deletePsiJob(any(DeletePsiJobRequest.class));

            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "deletePsiJob", DeletePsiJobRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
    }

    @Test
    void getPsiJobLogs() throws Exception {
        assertResponse(() -> {
            GetPsiJobLogsRequest request = GetPsiJobLogsRequest.builder()
                .jobId(TEST_JOB_ID)
                .nodeId(TEST_NODE_ID)
                .build();
            
            List<PsiJobLogVO> response = new ArrayList<>();
            response.add(PsiJobLogVO.builder().logMessage("Test log content").logLevel("INFO").build());
            
            Mockito.when(psiJobService.getPsiJobLogs(any(GetPsiJobLogsRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "getPsiJobLogs", GetPsiJobLogsRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }

    @Test
    void getPsiJobLogsWithInvalidId() throws Exception {
        assertErrorCode(() -> {
            GetPsiJobLogsRequest request = GetPsiJobLogsRequest.builder()
                    .jobId("invalid-job-id")
                    .nodeId(TEST_NODE_ID)
                    .build();

            Mockito.when(psiJobService.getPsiJobLogs(any(GetPsiJobLogsRequest.class)))
                    .thenThrow(SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS)); // 使用静态工厂方法并传递 ErrorCode

            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "getPsiJobLogs", GetPsiJobLogsRequest.class))
                    .content(JsonUtils.toJSONString(request));
        }, JobErrorCode.PROJECT_JOB_NOT_EXISTS);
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
                .psiJobs(new ArrayList<>())
                .total(0)
                .build();
            
            Mockito.when(psiJobService.listPsiJobs(any(PsiJobListRequest.class)))
                    .thenReturn(response);
            
            return MockMvcRequestBuilders
                    .post(getMappingUrl(PsiJobController.class, "listPsiJobs", PsiJobListRequest.class))
                    .content(JsonUtils.toJSONString(request));
        });
    }
}
