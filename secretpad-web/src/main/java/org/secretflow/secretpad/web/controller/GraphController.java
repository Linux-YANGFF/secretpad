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
import org.secretflow.secretpad.common.util.ProtoUtils;
import org.secretflow.secretpad.service.GraphService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.graph.*;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Graph controller
 *
 * @author yansi
 * @date 2023/5/24
 */
@RestController
@RequestMapping(value = "/api/v1alpha1")
@Tag(name = "计算图管理", description = "隐私计算任务的DAG图管理，包括组件配置、图构建、任务执行、结果查看等功能")
public class GraphController {

    @Autowired
    private GraphService graphService;

    /**
     * List component international config api
     *
     * @return successful SecretPadResponse with component international config
     */
    @PostMapping("/component/i18n")
    @Operation(summary = "获取组件国际化配置", description = "获取系统所有计算组件的多语言配置信息，用于前端界面显示")
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_COMM_I18N)
    public SecretPadResponse<Object> listComponentI18n() {
        return SecretPadResponse.success(graphService.listComponentI18n());
    }

    /**
     * List component api
     *
     * @return successful SecretPadResponse with component list view object
     */
    @PostMapping("/component/list")
    @Operation(summary = "获取计算组件列表", description = "查询系统支持的所有计算组件，包括数据处理、机器学习、统计分析等组件")
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_COMM_LIST)
    public SecretPadResponse<Map<String, CompListVO>> listComponents() {
        return SecretPadResponse.success(graphService.listComponents());
    }

    /**
     * Batch query component detail list api
     *
     * @param request get component request list
     * @return successful SecretPadResponse with component detail list
     */
    @Operation(summary = "批量获取组件详情", description = "批量查询指定组件的详细配置信息，包括输入输出参数、组件描述等")
    @PostMapping("/component/batch")
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_COMM_BATH)
    public SecretPadResponse<Object> batchGetComponent(@Valid @RequestBody List<GetComponentRequest> request) {
        return SecretPadResponse.success(ProtoUtils.protosToListMap(graphService.batchGetComponent(request)));
    }

    /**
     * Create a new graph api
     *
     * @param request create graph request
     * @return successful SecretPadResponse with create graph view object
     */
    @Operation(summary = "创建计算图", description = "在项目中创建新的DAG计算图，定义数据流和计算节点的执行顺序")
    @PostMapping("/graph/create")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_CREATE)
    public SecretPadResponse<CreateGraphVO> createGraph(@Valid @RequestBody CreateGraphRequest request) {
        return SecretPadResponse.success(graphService.createGraph(request));
    }

    /**
     * Delete graph api
     *
     * @param request delete graph request
     * @return successful SecretPadResponse with null data
     */
    @Operation(summary = "删除计算图", description = "删除指定的计算图及其相关数据，此操作不可恢复")
    @PostMapping("/graph/delete")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_DELETE)
    public SecretPadResponse deleteGraph(@Valid @RequestBody DeleteGraphRequest request) {
        graphService.deleteGraph(request);
        return SecretPadResponse.success();
    }

    /**
     * List graph api
     *
     * @param request list graph request
     * @return successful SecretPadResponse with graph meta view object list
     */
    @Operation(summary = "获取计算图列表", description = "查询项目中的所有计算图，包括图的基本信息和执行状态")
    @PostMapping("/graph/list")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_LIST)
    public SecretPadResponse<List<GraphMetaVO>> listGraph(@Valid @RequestBody ListGraphRequest request) {
        return SecretPadResponse.success(graphService.listGraph(request));
    }

    /**
     * Update graph meta information api
     *
     * @param request update graph meta request
     * @return successful SecretPadResponse with null data
     */
    @Operation(summary = "更新计算图元信息", description = "更新计算图的基本信息，如名称、描述等")
    @PostMapping("/graph/meta/update")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_META_UPDATE)
    public SecretPadResponse updateGraphMeta(@Valid @RequestBody UpdateGraphMetaRequest request) {
        graphService.updateGraphMeta(request);
        return SecretPadResponse.success();
    }

    /**
     * Fully update graph api
     *
     * @param request full update graph request
     * @return successful SecretPadResponse with null data
     */
    @Operation(summary = "完整更新计算图", description = "完整更新计算图的结构和配置，包括节点、连线、参数等所有信息")
    @PostMapping("/graph/update")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_UPDATE)
    public SecretPadResponse fullUpdateGraph(@Valid @RequestBody FullUpdateGraphRequest request) {
        graphService.fullUpdateGraph(request);
        return SecretPadResponse.success();
    }

    /**
     * Update graph node api
     *
     * @param request update graph node request
     * @return successful SecretPadResponse with null data
     */
    @Operation(summary = "更新计算图节点", description = "更新计算图中指定节点的配置参数和连接关系")
    @PostMapping("/graph/node/update")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_NODE_UPDATE)
    public SecretPadResponse<Void> updateGraphNode(@Valid @RequestBody UpdateGraphNodeRequest request) {
        graphService.updateGraphNode(request);
        return SecretPadResponse.success();
    }

    /**
     * Start graph api
     *
     * @param request start graph request
     * @return successful SecretPadResponse with start graph view object
     */
    @Operation(summary = "启动计算图", description = "启动计算图执行隐私计算任务，所有参与方确认后开始执行")
    @PostMapping("/graph/start")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_START)
    public SecretPadResponse<StartGraphVO> startGraph(@Valid @RequestBody StartGraphRequest request) {
        return SecretPadResponse.success(graphService.startGraph(request));
    }

    /**
     * List graph node status api
     *
     * @param request list graph node status request
     * @return successful SecretPadResponse with graph status
     */
    @Operation(summary = "获取计算图节点状态", description = "查询计算图中各个节点的执行状态和进度信息")
    @PostMapping("/graph/node/status")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_NODE_STATUS)
    public SecretPadResponse<GraphStatus> listGraphNodeStatus(@Valid @RequestBody ListGraphNodeStatusRequest request) {
        return SecretPadResponse.success(graphService.listGraphNodeStatus(request));
    }

    /**
     * Stop graph node api
     *
     * @param request stop graph node request
     * @return successful SecretPadResponse with null data
     */
    @Operation(summary = "停止计算图", description = "停止正在执行的计算图任务")
    @PostMapping("/graph/stop")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_STOP)
    public SecretPadResponse<Void> stopGraphNode(@Valid @RequestBody StopGraphNodeRequest request) {
        graphService.stopGraphNode(request);
        return SecretPadResponse.success();
    }

    /**
     * Query graph detail api
     *
     * @param request get graph detail request
     * @return successful SecretPadResponse with graph detail view object
     */
    @Operation(summary = "获取计算图详情", description = "查询计算图的完整配置信息，包括所有节点、连线和参数配置")
    @PostMapping("/graph/detail")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_DETAIL)
    public SecretPadResponse<GraphDetailVO> getGraphDetail(@Valid @RequestBody GetGraphRequest request) {
        return SecretPadResponse.success(graphService.getGraphDetail(request));
    }

    /**
     * Query graph node output api
     *
     * @param request query graph node output request
     * @return successful SecretPadResponse with graph node output view object
     */
    @Operation(summary = "获取计算图节点输出", description = "查询计算图节点的输出结果，包括数据表、模型、报告等")
    @PostMapping("/graph/node/output")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_NODE_OUTPUT)
    public SecretPadResponse<GraphNodeOutputVO> getGraphNodeOutput(@Valid @RequestBody GraphNodeOutputRequest request) {
        return SecretPadResponse.success(graphService.getGraphNodeOutput(request));
    }

    /**
     * Query graph node logs api
     *
     * @param request query graph node logs request
     * @return successful SecretPadResponse with graph node task logs view object
     */
    @Operation(summary = "获取计算图节点日志", description = "查询计算图节点的执行日志，用于任务监控和问题诊断")
    @PostMapping("/graph/node/logs")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_NODE_LOGS)
    public SecretPadResponse<GraphNodeTaskLogsVO> getGraphNodeLogs(@Valid @RequestBody GraphNodeLogsRequest request) {
        return SecretPadResponse.success(graphService.getGraphNodeLogs(request));
    }

    /**
     * Refresh  node max index api
     *
     * @param request update graph node request
     * @return successful SecretPadResponse with null data
     */
    @Operation(summary = "刷新节点最大索引", description = "刷新计算图中节点的最大索引值，用于新增节点时确定唯一标识")
    @PostMapping("/graph/node/max_index")
    @DataResource(field = "projectId", resourceType = DataResourceTypeEnum.PROJECT_ID)
    @ApiResource(code = ApiResourceCodeConstants.GRAPH_NODE_UPDATE)
    public SecretPadResponse<GraphNodeMaxIndexRefreshVO> graphNodeMaxIndexRefresh(@Valid @RequestBody GraphNodeMaxIndexRefreshRequest request) {
        GraphNodeMaxIndexRefreshVO vo = graphService.refreshNodeMaxIndex(request);
        return SecretPadResponse.success(vo);
    }
}
