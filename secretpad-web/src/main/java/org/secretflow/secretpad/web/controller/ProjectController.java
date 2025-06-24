/*
 * Copyright 2023 Ant Group Co., Ltd.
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

package org.secretflow.secretpad.web.controller;

import org.secretflow.secretpad.common.annotation.resource.ApiResource;
import org.secretflow.secretpad.common.annotation.resource.DataResource;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.service.GraphService;
import org.secretflow.secretpad.service.NodeService;
import org.secretflow.secretpad.service.ProjectService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.datatable.*;
import org.secretflow.secretpad.service.model.graph.GraphNodeOutputVO;
import org.secretflow.secretpad.service.model.graph.GraphNodeTaskLogsVO;
import org.secretflow.secretpad.service.model.node.NodeVO;
import org.secretflow.secretpad.service.model.project.*;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

/**
 * Project controller
 *
 * @author xiaonan
 * @date 2023/6/15
 */
@RestController
@RequestMapping(value = "/api/v1alpha1/project")
@Tag(name = "项目管理", description = "隐私计算项目的全生命周期管理，包括项目创建、参与方管理、数据授权、任务调度等功能")
public class ProjectController {
    @Autowired
    private ProjectService projectService;
    @Autowired
    private GraphService graphService;

    @Autowired
    private NodeService nodeService;

    /**
     * Create a new project api
     *
     * @param request create project request
     * @return successful SecretPadResponse with create project view object
     */
    @ResponseBody
    @ApiResource(code = ApiResourceCodeConstants.PRJ_CREATE)
    @PostMapping(value = "/create", consumes = "application/json")
    @Operation(summary = "创建新项目", description = "创建新的隐私计算项目，支持PSI、联合学习、联合预测等多种计算类型")
    public SecretPadResponse<CreateProjectVO> createProject(@Valid @RequestBody CreateProjectRequest request) {
        return SecretPadResponse.success(new CreateProjectVO(projectService.createProject(request)));
    }

    /**
     * List project api
     *
     * @return successful SecretPadResponse with project view object list
     */
    @ResponseBody
    @PostMapping(value = "/list", consumes = "application/json")
    @Operation(summary = "获取项目列表", description = "查询当前用户可访问的所有隐私计算项目列表")
    @ApiResource(code = ApiResourceCodeConstants.PRJ_LIST)
    public SecretPadResponse<List<ProjectVO>> listProject() {
        return SecretPadResponse.success(projectService.listProject());
    }

    /**
     * Query project detail api
     *
     * @param request get project request
     * @return successful SecretPadResponse with project view object
     */
    @ResponseBody
    @PostMapping(value = "/get", consumes = "application/json")
    @Operation(summary = "获取项目详情", description = "查询指定项目的详细信息，包括参与方、数据表、计算图等信息")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_GET)
    public SecretPadResponse<ProjectVO> getProject(@Valid @RequestBody GetProjectRequest request) {
        return SecretPadResponse.success(projectService.getProject(request.getProjectId()));
    }

    /**
     * Update project api
     *
     * @param request update project request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/update", consumes = "application/json")
    @Operation(summary = "更新项目信息", description = "更新项目的基本信息，如项目名称、描述等")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_UPDATE)
    public SecretPadResponse<Void> updateProject(@Valid @RequestBody UpdateProjectRequest request) {
        projectService.updateProject(request);
        return SecretPadResponse.success();
    }

    /**
     * Delete project api
     *
     * @param request delete project request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/delete", consumes = "application/json")
    @Operation(summary = "删除项目", description = "删除指定项目及其相关的所有数据，此操作不可恢复")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_DELETE)
    public SecretPadResponse<Void> deleteProject(@Valid @RequestBody GetProjectRequest request) {
        projectService.deleteProject(request.getProjectId());
        return SecretPadResponse.success();
    }

    /**
     * Add institution to the project api
     *
     * @param request add institution to project request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/inst/add")
    @Operation(summary = "添加机构到项目", description = "邀请其他机构加入当前项目参与隐私计算")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_ADD_INST)
    public SecretPadResponse<Object> addProjectInst(@Valid @RequestBody AddInstToProjectRequest request) {
        projectService.addInstToProject(request);
        return SecretPadResponse.success();
    }


    /**
     * Add node to the project api
     *
     * @param request add node to project request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/node/add")
    @Operation(summary = "添加节点到项目", description = "将计算节点添加到项目中，使其能够参与隐私计算任务")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_ADD_NODE)
    public SecretPadResponse<Object> addProjectNode(@Valid @RequestBody AddNodeToProjectRequest request) {
        projectService.addNodeToProject(request);
        return SecretPadResponse.success();
    }


    /**
     * Add datatable to the project api
     *
     * @param request add datatable to project request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/datatable/add")
    @Operation(summary = "添加数据表到项目", description = "将数据表添加到项目中并配置数据授权，使其可用于隐私计算")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_ADD_TABLE)
    public SecretPadResponse<Object> addProjectDatatable(@Valid @RequestBody AddProjectDatatableRequest request) {
        projectService.addDatatableToProject(request);
        return SecretPadResponse.success();
    }

    /**
     * Delete datatable and cancel datatable authorization in the project api
     *
     * @param request delete project datatable request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/datatable/delete")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_DATATABLE_DELETE)
    @Operation(summary = "从项目中移除数据表", description = "从项目中移除数据表并取消相关的数据授权")
    public SecretPadResponse<Object> deleteProjectDatatable(@Valid @RequestBody DeleteProjectDatatableRequest request) {
        projectService.deleteDatatableToProject(request);
        return SecretPadResponse.success();
    }

    /**
     * Query project datatable detail api
     *
     * @param request get project request
     * @return successful SecretPadResponse with project datatable view object
     */
    @ResponseBody
    @PostMapping(value = "/datatable/get")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_DATATABLE_GET)
    @Operation(summary = "获取项目数据表详情", description = "查询项目中指定数据表的详细信息和字段结构")
    public SecretPadResponse<Object> getProjectDatatable(@Valid @RequestBody GetProjectDatatableRequest request) {
        return SecretPadResponse.success(projectService.getProjectDatatable(request));
    }

    /**
     * Paging list project job list api
     *
     * @param request list project job request
     * @return successful SecretPadResponse with paging project job summary view object
     */
    @ResponseBody
    @PostMapping(value = "/job/list")
    @Operation(summary = "获取项目任务列表", description = "分页查询项目中的所有计算任务，包括PSI、联合学习等任务的执行历史")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_JOB_LIST)
    public SecretPadResponse<PageResponse<ProjectJobSummaryVO>> listJob(@Valid @RequestBody ListProjectJobRequest request) {
        return SecretPadResponse.success(projectService.listProjectJob(request));
    }

    /**
     * Query project job detail api
     *
     * @param request get project job request
     * @return successful SecretPadResponse with project job view object
     */
    @ResponseBody
    @PostMapping(value = "/job/get")
    @Operation(summary = "获取项目任务详情", description = "查询项目中指定任务的详细信息，包括任务配置、执行状态、结果等")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_JOB_GET)
    public SecretPadResponse<ProjectJobVO> getJob(@Valid @RequestBody GetProjectJobRequest request) {
        return SecretPadResponse.success(projectService.getProjectJob(request.getProjectId(), request.getJobId()));
    }

    /**
     * Stop project job api
     *
     * @param request stop project job task request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/job/stop")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_JOB_STOP)
    @Operation(summary = "停止项目任务", description = "停止正在执行的项目任务")
    public SecretPadResponse<Void> stopJob(@Valid @RequestBody StopProjectJobTaskRequest request) {
        projectService.stopProjectJob(request);
        return SecretPadResponse.success();
    }

    /**
     * Query project job task logs api
     *
     * @param request get project job task log request
     * @return successful SecretPadResponse with graph node task logs view object
     */
    @ResponseBody
    @PostMapping(value = "/job/task/logs")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_TASK_LOGS)
    @Operation(summary = "获取项目任务日志", description = "查询项目任务的执行日志，用于问题诊断和状态跟踪")
    public SecretPadResponse<GraphNodeTaskLogsVO> getJobLog(@Valid @RequestBody GetProjectJobTaskLogRequest request) {
        return SecretPadResponse.success(projectService.getProjectJobTaskLogs(request));
    }

    /**
     * Query project job task output api
     *
     * @param request get project job task output request
     * @return successful SecretPadResponse with graph node output view object
     */
    @ResponseBody
    @PostMapping(value = "/job/task/output")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_TASK_OUTPUT)
    @Operation(summary = "获取项目任务输出", description = "查询项目任务的计算结果和输出数据")
    public SecretPadResponse<GraphNodeOutputVO> getJobTaskOutput(@Valid @RequestBody GetProjectJobTaskOutputRequest request) {
        return SecretPadResponse.success(graphService.getGraphNodeTaskOutputVO(request));
    }

    /**
     * create project chose tee domain id ,this is for the chose list
     *
     * @return successful SecretPadResponse with tee node list view object
     */
    @PostMapping(value = "/tee/list")
    @Operation(summary = "获取TEE节点列表", description = "查询可用的可信执行环境(TEE)节点列表，用于创建项目时选择")
    public SecretPadResponse<List<NodeVO>> getTeeNodeList() {
        return SecretPadResponse.success(nodeService.listTeeNode());
    }

    /**
     * project_graph_node  outputs fix derived fields for chexian
     *
     * @param request projectId graphId
     * @return ProjectOutputVO
     */
    @PostMapping(value = "/getOutTable", consumes = "application/json")
    @Operation(summary = "获取项目输出表", description = "获取项目中所有计算图的输出数据表信息")
    public SecretPadResponse<ProjectOutputVO> getProjectAllOutTable(@Valid @RequestBody GetProjectGraphRequest request) {
        return SecretPadResponse.success(projectService.getProjectAllOutTable(request.getProjectId(), request.getGraphId()));
    }

    /**
     * Update project schema api
     *
     * @param request update project request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/update/tableConfig", consumes = "application/json")
    @Operation(summary = "更新项目数据表配置", description = "更新项目中数据表的字段配置和权限设置")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_UPDATE)
    public SecretPadResponse<Void> updateProjectTableConfig(@Valid @RequestBody AddProjectDatatableRequest request) {
        projectService.updateProjectTableConfig(request);
        return SecretPadResponse.success();
    }

    /**
     * Update project schema api
     *
     * @param request update project request
     * @return successful SecretPadResponse with null data
     */
    @ResponseBody
    @PostMapping(value = "/datasource/list", consumes = "application/json")
    @Operation(summary = "获取项目数据源列表", description = "查询项目参与方控制的数据源列表")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_GET)
    public SecretPadResponse<Set<ProjectGraphDomainDataSourceVO>> projectGraphDomainDataSourceList(@Valid @RequestBody GetProjectGraphDomainDataSourceRequest request) {
        return SecretPadResponse.success(projectService.getProjectGraphDomainDataSource(request));
    }

    @PostMapping("/datatable/add_psi_auth")
    @Operation(summary = "添加PSI数据表授权", description = "为PSI项目添加数据表授权，允许其他参与方在PSI计算中使用该数据表")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_PSI_ADD_TABLE)
    public SecretPadResponse<Void> addDatatablePsiToProject(@Valid @RequestBody AddPsiDatatableGrantRequest request) {
        projectService.addDatatablePsiToProject(request);
        return SecretPadResponse.success();
    }

    @PostMapping("/datatable/delete_psi_auth")
    @Operation(summary = "删除PSI数据表授权", description = "从PSI项目中删除数据表授权，取消其他参与方对该数据表的访问权限")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_PSI_DELETE_TABLE)
    public SecretPadResponse<Void> deleteDatatableFromPsiProject(@Valid @RequestBody DeletePsiDatatableRequest request) {
        projectService.deleteDatatableFromPsiProject(request);
        return SecretPadResponse.success();
    }

    @PostMapping("/datatable/update_psi_auth")
    @Operation(summary = "更新PSI数据表授权配置", description = "更新PSI项目中数据表的授权配置和字段权限")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.PRJ_PSI_UPDATE_TABLE)
    public SecretPadResponse<Void> updatePsiDatatableConfig(@Valid @RequestBody AddPsiDatatableGrantRequest request) {
        projectService.updatePsiDatatableConfig(request);
        return SecretPadResponse.success();
    }

    /**
     * 添加联合预测数据表授权
     *
     * @param request 添加请求
     * @return 响应
     */
    @PostMapping("/datatable/add_fi_auth")
    @Operation(summary = "添加联合预测数据表授权", description = "为联合预测项目添加数据表授权，允许在联合预测任务中使用该数据表")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_DATATABLE_GRANT)
    public SecretPadResponse<Void> grantDatatableToFiProject(
            @RequestBody @Valid @Parameter(description = "授权请求") AddFiDatatableGrantRequest request) {
        projectService.addDatatableFiToProject(request);
        return SecretPadResponse.success();
    }

    /**
     * 从联合预测项目中删除数据表授权
     *
     * @param request 删除请求
     * @return 响应
     */
    @PostMapping("/datatable/delete_fi_auth")
    @Operation(summary = "删除联合预测数据表授权", description = "从联合预测项目中移除数据表授权，取消对该数据表的访问权限")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_DATATABLE_DELETE)
    public SecretPadResponse<Void> deleteDatatableFromFiProject(
            @RequestBody @Valid @Parameter(description = "删除请求") DeleteFiDatatableRequest request) {
        projectService.deleteDatatableFromFiProject(request);
        return SecretPadResponse.success();
    }

    /**
     * 更新联合预测数据表配置
     *
     * @param request 更新请求
     * @return 响应
     */
    @PostMapping("/datatable/update_fi_auth")
    @Operation(summary = "更新联合预测数据表授权配置", description = "更新联合预测项目中数据表的授权配置和字段权限设置")
    @DataResource(field = "nodeId", resourceType = DataResourceTypeEnum.NODE_ID)
    @ApiResource(code = ApiResourceCodeConstants.FI_DATATABLE_CONFIG_UPDATE)
    public SecretPadResponse<Void> updateFiDatatableConfig(
            @RequestBody @Valid @Parameter(description = "更新请求") AddFiDatatableGrantRequest request) {
        projectService.updateFiDatatableConfig(request);
        return SecretPadResponse.success();
    }

}
