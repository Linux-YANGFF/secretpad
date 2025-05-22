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

package org.secretflow.secretpad.service.impl;

import org.secretflow.secretpad.common.constant.DatabaseConstants;
import org.secretflow.secretpad.common.constant.DomainDatasourceConstants;
import org.secretflow.secretpad.common.constant.ProjectConstants;
import org.secretflow.secretpad.common.enums.DataTableTypeEnum;
import org.secretflow.secretpad.common.enums.PlatformTypeEnum;
import org.secretflow.secretpad.common.enums.ProjectStatusEnum;
import org.secretflow.secretpad.common.enums.UserOwnerTypeEnum;
import org.secretflow.secretpad.common.errorcode.*;
import org.secretflow.secretpad.common.exception.SecretpadException;
import org.secretflow.secretpad.common.util.*;
import org.secretflow.secretpad.kuscia.v1alpha1.service.impl.KusciaGrpcClientAdapter;
import org.secretflow.secretpad.manager.integration.datatable.AbstractDatatableManager;
import org.secretflow.secretpad.manager.integration.datatablegrant.AbstractDatatableGrantManager;
import org.secretflow.secretpad.manager.integration.job.AbstractJobManager;
import org.secretflow.secretpad.manager.integration.job.JobManager;
import org.secretflow.secretpad.manager.integration.model.DatatableDTO;
import org.secretflow.secretpad.manager.integration.node.AbstractNodeManager;
import org.secretflow.secretpad.manager.integration.noderoute.AbstractNodeRouteManager;
import org.secretflow.secretpad.persistence.entity.*;
import org.secretflow.secretpad.persistence.model.*;
import org.secretflow.secretpad.persistence.projection.CountProjection;
import org.secretflow.secretpad.persistence.projection.ProjectInstProjection;
import org.secretflow.secretpad.persistence.projection.ProjectNodeProjection;
import org.secretflow.secretpad.persistence.repository.*;
import org.secretflow.secretpad.service.DatatableService;
import org.secretflow.secretpad.service.ProjectService;
import org.secretflow.secretpad.service.constant.DemoConstants;
import org.secretflow.secretpad.service.enums.VoteSyncTypeEnum;
import org.secretflow.secretpad.service.enums.VoteTypeEnum;
import org.secretflow.secretpad.service.graph.converter.KusciaTeeDataManagerConverter;
import org.secretflow.secretpad.service.model.approval.VoteRequestBody;
import org.secretflow.secretpad.service.model.approval.VoteRequestMessage;
import org.secretflow.secretpad.service.model.datasync.vote.DbSyncRequest;
import org.secretflow.secretpad.service.model.datasync.vote.TeeNodeDatatableManagementSyncRequest;
import org.secretflow.secretpad.service.model.datatable.PushDatatableToTeeRequest;
import org.secretflow.secretpad.service.model.datatable.TableColumnConfigVO;
import org.secretflow.secretpad.service.model.datatable.TeeJob;
import org.secretflow.secretpad.service.model.graph.GraphDetailVO;
import org.secretflow.secretpad.service.model.graph.GraphEdge;
import org.secretflow.secretpad.service.model.graph.GraphNodeDetail;
import org.secretflow.secretpad.service.model.graph.GraphNodeTaskLogsVO;
import org.secretflow.secretpad.service.model.message.PartyVoteStatus;
import org.secretflow.secretpad.service.model.node.NodeSimpleInfo;
import org.secretflow.secretpad.service.model.project.*;
import org.secretflow.secretpad.service.util.DbSyncUtil;
import org.secretflow.secretpad.service.model.datatable.AddPsiDatatableGrantRequest;
import org.secretflow.secretpad.service.model.datatable.DeletePsiDatatableRequest;
import org.secretflow.secretpad.service.DatatableAuthService;
import org.secretflow.secretpad.persistence.datasync.producer.AbstractDataSyncProducerTemplate;
import org.secretflow.secretpad.persistence.datasync.listener.EntityChangeListener;
import org.secretflow.secretpad.service.FiDatatableAuthService;
import org.secretflow.secretpad.service.model.datatable.AddFiDatatableGrantRequest;
import org.secretflow.secretpad.service.model.datatable.DeleteFiDatatableRequest;
import org.secretflow.secretpad.service.log.ExternalLogService;
import org.secretflow.secretpad.service.log.AdminLogParams;

import com.google.common.base.Strings;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import jakarta.annotation.Resource;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.compress.utils.Sets;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.sql.Update;
import org.secretflow.v1alpha1.kusciaapi.Job;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static org.secretflow.secretpad.common.constant.DomainDatasourceConstants.DEFAULT_DATASOURCE;
import static org.secretflow.secretpad.service.constant.Constants.TEE_PROJECT_MODE;
import static org.secretflow.secretpad.service.constant.DomainDataConstants.SYSTEM_DOMAIN_ID;

/**
 * Project service implementation class
 *
 * @author yansi
 * @date 2023/5/4
 */
@Slf4j
@Service
public class ProjectServiceImpl implements ProjectService {

    private final static Logger LOGGER = LoggerFactory.getLogger(JobManager.class);
    @Resource
    ProjectGraphDomainDatasourceServiceImpl projectGraphDomainDatasourceService;
    @Autowired
    private InstRepository instRepository;
    @Autowired
    private NodeRepository nodeRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ProjectInstRepository projectInstRepository;
    @Autowired
    private ProjectNodeRepository projectNodeRepository;
    @Autowired
    private ProjectDatatableRepository projectDatatableRepository;
    @Autowired
    private ProjectJobTaskLogRepository jobTaskLogRepository;
    @Autowired
    private AbstractDatatableManager datatableManager;
    @Autowired
    private AbstractNodeManager nodeManager;
    @Autowired
    private AbstractNodeRouteManager nodeRouteManager;
    @Autowired
    private AbstractJobManager jobManager;
    @Autowired
    private KusciaTeeDataManagerConverter teeJobConverter;
    @Autowired
    private AbstractDatatableGrantManager datatableGrantManager;
    @Autowired
    private ProjectJobRepository projectJobRepository;
    @Autowired
    private ProjectResultRepository projectResultRepository;
    @Autowired
    private ProjectGraphRepository projectGraphDORepository;
    @Autowired
    private ProjectGraphRepository graphRepository;
    @Autowired
    private TeeNodeDatatableManagementRepository teeNodeDatatableManagementRepository;
    @Autowired
    private KusciaGrpcClientAdapter kusciaGrpcClientAdapter;
    @Autowired
    private DatatableService datatableService;
    @Resource
    private ProjectApprovalConfigRepository projectApprovalConfigRepository;
    @Resource
    private VoteRequestRepository voteRequestRepository;
    @Resource
    private ProjectFeatureTableRepository projectFeatureTableRepository;
    @Resource
    private FeatureTableRepository featureTableRepository;
    @Value("${tee.domain-id:tee}")
    private String teeNodeId;
    @Value("${secretpad.gateway}")
    private String kusciaLiteGateway;
    @Value("${secretpad.center-platform-service}")
    private String routeHeader;
    @Value("${secretpad.node-id}")
    private String nodeId;
    @Value("${secretpad.platform-type}")
    private String plaformType;
    @Autowired
    private ProjectGraphNodeRepository projectGraphNodeRepository;
    @Autowired
    private ProjectScheduleJobRepository projectScheduleJobRepository;
    @Autowired
    private PsiDatatableRepository psiDatatableRepository;
    @Autowired
    private PsiFeatureDatatableRepository psiFeatureDatatableRepository;
    @Autowired
    private FiDatatableRepository fiDatatableRepository;
    @Autowired
    private FiDatatableAuthService fiDatatableAuthService;
    @Autowired
    private FiFeatureDatatableRepository fiFeatureDatatableRepository;
    @Autowired
    private DatatableAuthService datatableAuthService;
    @Autowired
    private AbstractDataSyncProducerTemplate dataSyncProducerTemplate;
    @Autowired
    private ExternalLogService externalLogService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String createProject(final CreateProjectRequest request) {
        if (ProjectConstants.ComputeModeEnum.TEE.name().equals(request.getComputeMode())) {
            final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
            final Set<ConstraintViolation<Object>> set = validator.validate(CreateProjectRequest.class, Update.class);
            if (!CollectionUtils.isEmpty(set)) {
                externalLogService.adminLog(
                    "项目创建",
                    "project.create", 
                    AdminLogParams.failed(AdminLogParams.OperationType.CREATE, AdminLogParams.Module.PROJECT)
                        .addRequestParam("name", request.getName())
                        .addRequestParam("description", request.getDescription())
                        .addRequestParam("computeMode", request.getComputeMode())
                );
                
                throw SecretpadException.of(SystemErrorCode.VALIDATION_ERROR, set.iterator().next().getMessage());
            }
        }
        final ProjectDO projectDO =
                ProjectDO.Factory.newProject(request.getName(), request.getDescription(), request.getComputeMode(), ProjectInfoDO.builder().teeDomainId(request.getTeeNodeId()).build(), UserContext.getUser().getOwnerId());
        projectRepository.save(projectDO);
        final String projectId = projectDO.getProjectId();
        addInstToProject(new AddInstToProjectRequest(projectId, DemoConstants.DEMO_ALICE_INST_ID));
        addInstToProject(new AddInstToProjectRequest(projectId, DemoConstants.DEMO_BOB_INST_ID));
        // add the current user node to the project
        if (UserOwnerTypeEnum.EDGE.equals(UserContext.getUser().getOwnerType())) {
            addNodeToProject(AddNodeToProjectRequest.builder().projectId(projectId).nodeId(UserContext.getUser().getOwnerId()).build());
        }
        externalLogService.adminLog(
                "项目创建",
                "project.create", 
                AdminLogParams.success(AdminLogParams.OperationType.CREATE, AdminLogParams.Module.PROJECT)
                    .addRequestParam("projectId", projectId)
                    .addRequestParam("name", request.getName())
                    .addRequestParam("description", request.getDescription())
                    .addRequestParam("computeMode", request.getComputeMode())
        );
        return projectId;
    }

    @Override
    public List<ProjectVO> listProject() {
        List<ProjectDO> projects;

        // filter edge user list project
        if (UserOwnerTypeEnum.EDGE.equals(UserContext.getUser().getOwnerType())) {
            final List<ProjectNodeDO> projectNodeDOList = projectNodeRepository.findByNodeId(UserContext.getUser().getOwnerId());
            if (CollectionUtils.isEmpty(projectNodeDOList)) {
                return Collections.emptyList();
            }
            projects = projectRepository.findAllById(projectNodeDOList.stream().map(pn -> pn.getUpk().getProjectId()).collect(Collectors.toSet()));
        } else {
            projects = projectRepository.findAll();
        }
        // TODO: merge find.
        return projects.stream().map(projectDO -> {
            final List<ProjectNodeProjection> pnps =
                    projectNodeRepository.findProjectionByProjectId(projectDO.getProjectId());
            final Integer graphCount = projectGraphDORepository.countByProjectId(projectDO.getProjectId());
            final Integer jobCount = projectJobRepository.countByProjectId(projectDO.getProjectId());
            return ProjectVO.builder().projectId(projectDO.getProjectId()).projectName(projectDO.getName())
                    .description(projectDO.getDescription()).computeMode(projectDO.getComputeMode())
                    .teeNodeId(ObjectUtils.isEmpty(projectDO.getProjectInfo()) ? null : projectDO.getProjectInfo().getTeeDomainId())
                    .nodes(pnps.stream().map(it -> ProjectNodeVO.from(it, null)).collect(Collectors.toList()))
                    .graphCount(graphCount).jobCount(jobCount).gmtCreate(DateTimes.toRfc3339(projectDO.getGmtCreate()))
                    .build();
        }).collect(Collectors.toList());
    }

    @Override
    public ProjectVO getProject(final String projectId) {
        final ProjectDO project = openProject(projectId);
        final List<ProjectNodeProjection> pnps = projectNodeRepository.findProjectionByProjectId(project.getProjectId());
        // autonomy project nodes may be deleted when project is archived, need to query
        if (CollectionUtils.isEmpty(pnps) && UserContext.getUser().getPlatformType().equals(PlatformTypeEnum.AUTONOMY)) {
            final List<ProjectNodeDO> deletedProjectNodes = projectNodeRepository.findDeletedProjectNodesByProjectId(project.getProjectId());
            if (!CollectionUtils.isEmpty(deletedProjectNodes)) {
                final List<NodeDO> nodes = nodeRepository.findByNodeIdIn(deletedProjectNodes.stream().map(ProjectNodeDO::getNodeId).toList());
                pnps.addAll(deletedProjectNodes.stream().map(t -> new ProjectNodeProjection(ProjectNodeDO.builder().upk(t.getUpk()).build(),
                        nodes.stream().filter(node -> StringUtils.equals(node.getNodeId(), t.getNodeId())).toList().get(0).getName(),
                        nodes.stream().filter(node -> StringUtils.equals(node.getNodeId(), t.getNodeId())).toList().get(0).getType())).toList());
            }
        }
        final Map<DatatableDTO.NodeDatatableId, DatatableDTO> dtoMap = getProjectDatatableDtos(projectId);
        final Map<String, List<DatatableDTO>> nodeDtos =
                dtoMap.values().stream().collect(Collectors.groupingBy(DatatableDTO::getNodeId));
        return ProjectVO.builder().projectId(project.getProjectId()).projectName(project.getName())
                .description(project.getDescription()).computeMode(project.getComputeMode())
                .teeNodeId(ObjectUtils.isEmpty(project.getProjectInfo()) ? "" : project.getProjectInfo().getTeeDomainId())
                .nodes(pnps.stream()
                        .map(it -> ProjectNodeVO.from(it, nodeDtos.get(it.getProjectNodeDO().getUpk().getNodeId())))
                        .collect(Collectors.toList()))
                .build();
    }


    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateProject(final UpdateProjectRequest request) {
        final ProjectDO project = openProject(request.getProjectId());
        if (!Strings.isNullOrEmpty(request.getName())) {
            project.setName(request.getName());
        }
        if (!Strings.isNullOrEmpty(request.getDescription())) {
            project.setDescription(request.getDescription());
        }
        projectRepository.save(project);
        externalLogService.adminLog(
            "项目更新",
            "project.update", 
            AdminLogParams.success(AdminLogParams.OperationType.UPDATE, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", request.getProjectId())
                .addRequestParam("name", request.getName())
                .addRequestParam("description", request.getDescription())
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateP2PProject(final UpdateProjectRequest request) {
        final ProjectDO project = openProject(request.getProjectId());
        if (!StringUtils.equals(UserContext.getUser().getOwnerId(), project.getOwnerId())) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_UPDATE_FAIL);
        }
        if (!Strings.isNullOrEmpty(request.getName())) {
            project.setName(request.getName());
        }
        if (!Strings.isNullOrEmpty(request.getDescription())) {
            project.setDescription(request.getDescription());
        }
        projectRepository.save(project);
        externalLogService.adminLog(
            "项目更新",
            "project.update", 
            AdminLogParams.success(AdminLogParams.OperationType.UPDATE, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", request.getProjectId())
                .addRequestParam("name", request.getName())
                .addRequestParam("description", request.getDescription())
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteProject(final String projectId) {
        openProject(projectId);
        if (graphRepository.countByProjectId(projectId) != 0) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_GRAPH_NOT_EMPTY);
        }
        projectRepository.deleteById(projectId);
        // delete all project_node
        projectNodeRepository.deleteByUpkProjectId(projectId);
        externalLogService.adminLog(
            "项目删除",
            "project.delete", 
            AdminLogParams.success(AdminLogParams.OperationType.DELETE, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", projectId)
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addInstToProject(final AddInstToProjectRequest request) {
        openProject(request.getProjectId());
        openInst(request.getInstId());
        // Note: we don't check whether inst is in project, so this operation is idempotent.
        projectInstRepository.save(ProjectInstDO.Factory.newProjectInst(request.getProjectId(), request.getInstId()));
        externalLogService.adminLog(
            "项目添加实例",
            "project.add_inst", 
            AdminLogParams.success(AdminLogParams.OperationType.ADD, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", request.getProjectId())
                .addRequestParam("instId", request.getInstId())
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addNodeToProject(final AddNodeToProjectRequest request) {
        final ProjectDO projectDO = openProject(request.getProjectId());
        // openProjectInst(request.getProjectId(), xxx)  // TODO: check inst id
        openNode(request.getNodeId());
        // Note: we don't check whether node is in project, so this operation is idempotent.
        projectNodeRepository.save(ProjectNodeDO.Factory.newProjectNode(request.getProjectId(), request.getNodeId()));
        projectDO.setGmtModified(LocalDateTime.now());
        projectRepository.save(projectDO);
        externalLogService.adminLog(
            "项目添加节点",
            "project.add_node", 
            AdminLogParams.success(AdminLogParams.OperationType.ADD, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", request.getProjectId())
                .addRequestParam("nodeId", request.getNodeId())
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addDatatableToProject(final AddProjectDatatableRequest request) {
        final ProjectDO project = openProject(request.getProjectId());
        openProjectNode(request.getProjectId(), request.getNodeId());
        final String datasourceId = StringUtils.isBlank(request.getDatasourceId()) ? DEFAULT_DATASOURCE : request.getDatasourceId();
        final Map<String, TableColumnConfigParam> configs = Maps.newHashMap();
        if (!CollectionUtils.isEmpty(request.getConfigs())) {
            request.getConfigs().forEach(
                    it -> configs.put(it.getColName(), it)
            );
        }
        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            final FeatureTableDO featureTableDO = openFeatureTable(request.getNodeId(), request.getDatatableId());
            final ProjectFeatureTableDO projectFeatureTableDO = ProjectFeatureTableDO.Factory.newProjectFeatureTable(
                    request.getProjectId(), request.getNodeId(), request.getDatatableId(),
                    featureTableDO.getColumns().stream().map(c ->
                                    ProjectDatatableDO.TableColumnConfig.from(
                                            new ProjectDatatableDO.TableColumn(c.getColName(), c.getColType(), c.getColComment()),
                                            configs.containsKey(c.getColName()) && configs.get(c.getColName()).isAssociateKey(),
                                            configs.containsKey(c.getColName()) && configs.get(c.getColName()).isGroupKey(),
                                            configs.containsKey(c.getColName()) && configs.get(c.getColName()).isLabelKey(),
                                            configs.containsKey(c.getColName()) && configs.get(c.getColName()).isProtection()
                                    ))
                            .collect(Collectors.toList()), request.getDatasourceId());
            projectFeatureTableDO.setFeatureTable(featureTableDO);
            projectFeatureTableRepository.save(projectFeatureTableDO);
            return;
        }
        // Note: we don't check whether datatable is in project, so this operation is idempotent.
        final DatatableDTO datatable = openDatatable(request.getNodeId(), request.getDatatableId());
        // create grant to other nodes
        List<String> nodeIdList;
        final List<ProjectNodeDO> projectNodeDOList = projectNodeRepository.findByProjectId(request.getProjectId());
        if (!CollectionUtils.isEmpty(projectNodeDOList)) {
            nodeIdList = projectNodeDOList.stream().map(ProjectNodeDO::getUpk)
                    .map(ProjectNodeDO.UPK::getNodeId).filter(nodeId -> !StringUtils.equalsIgnoreCase(nodeId, request.getNodeId())).toList();
            if (!CollectionUtils.isEmpty(nodeIdList)) {
                nodeIdList.forEach(nodeId -> {
                    checkOrCreateDomainDataGrant(request.getNodeId(), nodeId, datatable.getDatatableId());
                });
            }
        }
        // auth to tee node if project is tee project
        // TODO: add when need test
        if (StringUtils.endsWithIgnoreCase(project.getComputeMode(), TEE_PROJECT_MODE)) {
            // teeNodeId and datasourceId maybe blank
            final String teeDomainId = StringUtils.isBlank(request.getTeeNodeId()) ? teeNodeId : request.getTeeNodeId();
            // check node route
            nodeRouteManager.checkRouteNotExistInDB(request.getNodeId(), teeDomainId);
            nodeRouteManager.checkRouteNotExistInDB(teeDomainId, request.getNodeId());
            final String datatableId = teeJobConverter.buildTeeDatatableId(teeDomainId, request.getDatatableId());
            // check if the file is pushed to tee
            // query last push to tee job
            final Optional<TeeNodeDatatableManagementDO> pushOptional = teeNodeDatatableManagementRepository
                    .findFirstByNodeIdAndTeeNodeIdAndDatatableIdAndKind(request.getNodeId(), teeDomainId, datatableId, TeeJobKind.Push);
            // if push to tee job is empty or failed, create push to tee job
            if (pushOptional.isEmpty() || pushOptional.get().getStatus().equals(TeeJobStatus.FAILED)) {
                datatableService.pushDatatableToTeeNode(PushDatatableToTeeRequest.builder()
                        .nodeId(request.getNodeId())
                        .datatableId(request.getDatatableId()).build());
            }
            final Map<String, String> authToTeeMap = new HashMap<>(1);
            authToTeeMap.put(TeeJob.PROJECT_ID, request.getProjectId());
            // save push datatable to Tee node job
            final TeeNodeDatatableManagementDO authToTeeDO = TeeNodeDatatableManagementDO.builder()
                    .upk(TeeNodeDatatableManagementDO.UPK.builder().nodeId(request.getNodeId()).datatableId(datatableId)
                            .teeNodeId(teeDomainId).jobId(UUIDUtils.random(4)).build())
                    .datasourceId(datasourceId)
                    .status(TeeJobStatus.RUNNING)
                    .kind(TeeJobKind.Auth)
                    .operateInfo(JsonUtils.toJSONString(authToTeeMap)).build();
            if (PlatformTypeEnum.EDGE.equals(PlatformTypeEnum.valueOf(plaformType))) {
                LOGGER.info("this is edge , tee datatable push to center");
                // is the edge, do not drop the library, send HTTP requests to the center, synchronize data
                final TeeNodeDatatableManagementSyncRequest syncRequest = TeeNodeDatatableManagementSyncRequest.parse2VO(authToTeeDO);
                final DbSyncRequest dbSyncRequest = DbSyncRequest.builder().syncDataType(VoteSyncTypeEnum.TEE_NODE_DATATABLE_MANAGEMENT.name()).projectNodesInfo(syncRequest).build();
                DbSyncUtil.dbDataSyncToCenter(dbSyncRequest);
            } else {
                teeNodeDatatableManagementRepository.save(authToTeeDO);
            }
            // node cert of datatable owner
            final String nodeCert = "";
            final List<String> authNodeIds = Lists.newArrayList(SYSTEM_DOMAIN_ID);
            // system node cert
            final String systemNodeCert = nodeManager.getCert(SYSTEM_DOMAIN_ID);
            LOGGER.info("masterNodeId = {}, masterCert = {}", SYSTEM_DOMAIN_ID, systemNodeCert);
            final List<String> authNodeCerts = Lists.newArrayList(systemNodeCert);
            // build tee job model, auth party is one party
            final TeeJob teeJob = TeeJob.genTeeJob(authToTeeDO, List.of(request.getNodeId()), nodeCert, authNodeIds, authNodeCerts);
            // build push datatable to Tee node input config
            final Job.CreateJobRequest createJobRequest = teeJobConverter.converter(teeJob);
            // create job
            jobManager.createJob(createJobRequest);
        }

        // for column that not exist in table, just ignore
        // TODO: LOGGER.info("add datatable, configs={}, datatable={}", JsonUtils.toJSONString(configs), JsonUtils.toJSONString(datatable));
        final ProjectDatatableDO projectDatatable = ProjectDatatableDO.Factory.newProjectDatatable(
                request.getProjectId(), request.getNodeId(), request.getDatatableId(),
                datatable.getSchema().stream().map(c ->
                                ProjectDatatableDO.TableColumnConfig.from(
                                        new ProjectDatatableDO.TableColumn(c.getColName(), c.getColType(), c.getColComment()),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isAssociateKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isGroupKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isLabelKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isProtection()
                                ))
                        .collect(Collectors.toList()));
        projectDatatableRepository.save(projectDatatable);
        externalLogService.adminLog(
            "项目添加数据表",
            "project.add_datatable", 
            AdminLogParams.success(AdminLogParams.OperationType.ADD, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", request.getProjectId())
                .addRequestParam("nodeId", request.getNodeId())
                .addRequestParam("datatableId", request.getDatatableId())
        );
    }

    @Override
    public ProjectDatatableVO getProjectDatatable(final GetProjectDatatableRequest request) {
        openProject(request.getProjectId());
        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            final ProjectFeatureTableDO projectFeatureTableDO = openProjectFeatureTable(request.getProjectId(), request.getNodeId(), request.getDatatableId());
            final FeatureTableDO featureTableDO = openFeatureTable(request.getNodeId(), request.getDatatableId());
            return new ProjectDatatableVO(projectFeatureTableDO.getUpk().getFeatureTableId(), featureTableDO.getFeatureTableName(),
                    projectFeatureTableDO.getTableConfig().stream().map(TableColumnConfigVO::from).collect(Collectors.toList()));
        }
        final ProjectDatatableDO projectDatatable = openProjectDatatable(request.getProjectId(), request.getNodeId(), request.getDatatableId());
        final DatatableDTO datatableDto = openDatatable(request.getNodeId(), request.getDatatableId(), request.getProjectId());
        return new ProjectDatatableVO(datatableDto.getDatatableId(), datatableDto.getDatatableName(),
                projectDatatable.getTableConfig().stream().map(TableColumnConfigVO::from).collect(Collectors.toList()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDatatableToProject(final DeleteProjectDatatableRequest request) {
        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            openProjectFeatureTable(request.getProjectId(), request.getNodeId(), request.getDatatableId());
            projectFeatureTableRepository.deleteById(new ProjectFeatureTableDO.UPK(request.getProjectId(), request.getNodeId(), request.getDatatableId(), DomainDatasourceConstants.DEFAULT_HTTP_DATASOURCE_ID));
            return;
        }
        openProjectDatatable(request.getProjectId(), request.getNodeId(), request.getDatatableId());
        projectDatatableRepository.deleteById(new ProjectDatatableDO.UPK(request.getProjectId(), request.getNodeId(), request.getDatatableId()));
        externalLogService.adminLog(
            "项目删除数据表",
            "project.delete_datatable", 
            AdminLogParams.success(AdminLogParams.OperationType.DELETE, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", request.getProjectId())
                .addRequestParam("nodeId", request.getNodeId())
                .addRequestParam("datatableId", request.getDatatableId())
        );
    }

    @Override
    public PageResponse<ProjectJobSummaryVO> listProjectJob(final ListProjectJobRequest request) {
        final Page<ProjectJobDO> page = Strings.isNullOrEmpty(request.getGraphId()) ?
                projectJobRepository.pageByProjectId(request.getProjectId(),
                        PageRequest.of(request.getPageNum() - 1, request.getPageSize(), Sort.Direction.DESC, DatabaseConstants.GMT_CREATE))
                : projectJobRepository.pageByProjectIdAndGraphId(request.getProjectId(), request.getGraphId(),
                PageRequest.of(request.getPageNum() - 1, request.getPageSize(), Sort.Direction.DESC, DatabaseConstants.GMT_CREATE));
        if (Objects.isNull(page) || page.getSize() == 0) {
            return PageResponse.of(1, request.getPageSize(), Collections.emptyList());
        }
        final List<String> jobIds = page.get().map(it -> it.getUpk().getJobId()).collect(Collectors.toList());
        final Map<String, Long> jobFedTableCounts = CountProjection.toMap(projectResultRepository.countByJobIds(request.getProjectId(), jobIds, ResultKind.FedTable));
        final Map<String, Long> jobModelCounts = CountProjection.toMap(projectResultRepository.countByJobIds(request.getProjectId(), jobIds, ResultKind.Model));
        final Map<String, Long> jobRuleCounts = CountProjection.toMap(projectResultRepository.countByJobIds(request.getProjectId(), jobIds, ResultKind.Rule));
        final Map<String, Long> reportRuleCounts = CountProjection.toMap(projectResultRepository.countByJobIds(request.getProjectId(), jobIds, ResultKind.Report));
        final Map<String, Long> finishedTaskCounts = CountProjection.toMap(projectJobRepository.countTasksByJobIds(request.getProjectId(), jobIds, GraphNodeTaskStatus.SUCCEED));
        final Map<String, Long> taskCounts = CountProjection.toMap(projectJobRepository.countTasksByJobIds(request.getProjectId(), jobIds));
        final List<ProjectJobSummaryVO> data = page.get().map(it ->
                ProjectJobSummaryVO.of(it,
                        jobFedTableCounts.getOrDefault(it.getUpk().getJobId(), 0L),
                        jobModelCounts.getOrDefault(it.getUpk().getJobId(), 0L),
                        jobRuleCounts.getOrDefault(it.getUpk().getJobId(), 0L),
                        reportRuleCounts.getOrDefault(it.getUpk().getJobId(), 0L),
                        finishedTaskCounts.getOrDefault(it.getUpk().getJobId(), 0L),
                        taskCounts.getOrDefault(it.getUpk().getJobId(), 0L)
                )
        ).collect(Collectors.toList());
        return PageResponse.of(page.getTotalPages(), request.getPageSize(), data);
    }

    @Override
    public ProjectJobVO getProjectJob(final String projectId, final String jobId) {
        openProject(projectId);
        final ProjectJobDO job = openProjectJob(projectId, jobId);
        final List<ProjectResultDO> projectResultDOS = projectResultRepository.findByProjectJobId(projectId, jobId);
        LOGGER.info("getProjectJob projectResultDOS ={}", projectResultDOS);
        final List<MergedProjectResult> results = MergedProjectResult.of(projectResultDOS);
        final Map<String, List<MergedProjectResult>> taskResults = results.stream().collect(Collectors.groupingBy(MergedProjectResult::getTaskId));
        final GraphDetailVO detailVO = GraphDetailVO.builder()
                .projectId(job.getUpk().getProjectId())
                .graphId(job.getGraphId())
                .name(job.getName())
                .edges(CollectionUtils.isEmpty(job.getEdges()) ? Collections.emptyList() : job.getEdges().stream().map(GraphEdge::fromDO).collect(Collectors.toList()))
                .nodes(CollectionUtils.isEmpty(job.getTasks()) ? Collections.emptyList() : job.getTasks().values().stream().map(it -> GraphNodeDetail.fromDO(
                                        it.getGraphNode(), it.getStatus(), taskResults.get(it.getUpk().getTaskId()))
                                .withJobTask(it.getUpk().getJobId(), it.getUpk().getTaskId())
                                .withJobParties(getParties(it.getParties(), nodeRepository))
                                .withTaskProgress(it.getExtraInfo().getProgress())
                        )
                        .collect(Collectors.toList()))
                .build();
        return ProjectJobVO.from(job, detailVO);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void stopProjectJob(final StopProjectJobTaskRequest request) {
        openProject(request.getProjectId());
        final ProjectJobDO job = openProjectJob(request.getProjectId(), request.getJobId());
        // check project graph owner
        final Optional<ProjectGraphDO> graphOptional = graphRepository.findById(new ProjectGraphDO.UPK(request.getProjectId(), job.getGraphId()));
        if (graphOptional.isEmpty()) {
            throw SecretpadException.of(GraphErrorCode.GRAPH_NOT_EXISTS);
        }
        final ProjectGraphDO graphDO = graphOptional.get();
        final String ownerId = UserContext.getUser().getOwnerId();
        if (!StringUtils.equals(ownerId, graphDO.getOwnerId())) {
            throw SecretpadException.of(GraphErrorCode.NON_OUR_CREATION_CAN_VIEWED);
        }
        job.stop();
        // TODO: we don't check the status, because of we can't know error reason. For job not found, should be treat as success now.
        kusciaGrpcClientAdapter.stopJob(Job.StopJobRequest.newBuilder().setJobId(job.getUpk().getJobId()).build());
        projectJobRepository.save(job);
        externalLogService.adminLog(
            "项目停止任务",
            "project.stop_job", 
            AdminLogParams.success(AdminLogParams.OperationType.STOP, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", request.getProjectId())
                .addRequestParam("jobId", request.getJobId())
        );
    }

    @Override
    public GraphNodeTaskLogsVO getProjectJobTaskLogs(final GetProjectJobTaskLogRequest request) {
        openProject(request.getProjectId());
        final ProjectJobDO job = openProjectJob(request.getProjectId(), request.getJobId());
        final GraphNodeTaskLogsVO graphNodeTaskLogsVO = new GraphNodeTaskLogsVO(job.getTasks().get(request.getTaskId()).getStatus(),
                jobTaskLogRepository.findAllByJobTaskId(request.getJobId(), request.getTaskId())
                        .stream().map(ProjectJobTaskLogDO::getLog).collect(Collectors.toList()));
        final String logPrefix = String.format("INFO the jobId=%s, taskId=%s", request.getJobId(), request.getTaskId());
        LOGGER.info("log de duplication matching， {}", logPrefix);
        distinctLogs(graphNodeTaskLogsVO, logPrefix + " start");
        distinctLogs(graphNodeTaskLogsVO, logPrefix + " succeed");
        return graphNodeTaskLogsVO;
    }

    @Override
    public boolean checkOwnerInProject(final String projectId, final String ownerId) {
        if (PlatformTypeEnum.AUTONOMY.name().equals(plaformType)) {
            return projectInstRepository.findById(new ProjectInstDO.UPK(projectId, ownerId)).isPresent();
        } else {
            return projectNodeRepository.findById(new ProjectNodeDO.UPK(projectId, ownerId)).isPresent();
        }
    }


    @Override
    public boolean checkNodeArchive(final String projectId) {
        final List<String> nodeIds = projectNodeRepository.findProjectNodesByProjectId(projectId);
        return !CollectionUtils.isEmpty(nodeIds);
    }

    @Override
    public String createP2PProject(final CreateProjectRequest request) {
        final String ownerId = UserContext.getUser().getOwnerId();
        final ProjectDO projectDO =
                ProjectDO.Factory.newP2PProject(request.getName(), request.getDescription(), request.getComputeMode(), request.getComputeFunc(), ProjectInfoDO.builder().teeDomainId(request.getTeeNodeId()).build(), ownerId);
        projectRepository.save(projectDO);
        return projectDO.getProjectId();
    }

    @Override
    public List<ProjectVO> listP2PProject() {
        //approved project
        final List<ProjectInstDO> projectInstDOList = projectInstRepository.findByInstId(UserContext.getUser().getOwnerId());
        final Set<String> approvedProjectIds = new HashSet<>();
        if (!CollectionUtils.isEmpty(projectInstDOList)) {
            approvedProjectIds.addAll(projectInstDOList.stream().map(pi -> pi.getUpk().getProjectId()).collect(Collectors.toSet()));
        }
        //archived and reviewing project
        final List<ProjectApprovalConfigDO> projectApprovalConfigDOS = projectApprovalConfigRepository.listProjectApprovalConfigByType(VoteTypeEnum.PROJECT_CREATE.name());
        final Set<String> notApprovedProjectIds = projectApprovalConfigDOS.stream().map(ProjectApprovalConfigDO::getProjectId).collect(Collectors.toSet());
        approvedProjectIds.addAll(notApprovedProjectIds);
        final List<ProjectDO> projects = projectRepository.findAllById(approvedProjectIds);
        final List<ProjectApprovalConfigDO> allProjectVote = projectApprovalConfigRepository.findByType(VoteTypeEnum.PROJECT_CREATE.name());
        final Map<String, String> projectIdVoteId = allProjectVote.stream().collect(Collectors.toMap(ProjectApprovalConfigDO::getProjectId, ProjectApprovalConfigDO::getVoteID));
        final List<VoteRequestDO> voteRequestDOS = voteRequestRepository.findAllById(projectIdVoteId.values());
        final Map<String, Set<VoteRequestDO.PartyVoteInfo>> voteIdPartyInfoMap = voteRequestDOS.stream().collect(Collectors.toMap(VoteRequestDO::getVoteID, VoteRequestDO::getPartyVoteInfos));
        // TODO: merge find.
        return projects.stream().map(projectDO -> {
            final String projectId = projectDO.getProjectId();
            final List<ProjectNodeProjection> pnps =
                    projectNodeRepository.findProjectionByProjectId(projectId);
            final List<ProjectInstProjection> pips =
                    projectInstRepository.findProjectionByProjectId(projectDO.getProjectId());
            final Integer graphCount = projectGraphDORepository.countByProjectId(projectId);
            final Integer jobCount = projectJobRepository.countByProjectId(projectId);
            if (!projectIdVoteId.containsKey(projectId)) {
                throw SecretpadException.of(VoteErrorCode.PROJECT_VOTE_NOT_EXISTS, projectDO.getName());
            }
            final Set<VoteRequestDO.PartyVoteInfo> partyVoteInfos = voteIdPartyInfoMap.get(projectIdVoteId.get(projectId));
            Set<PartyVoteInfoVO> partyVoteInfoVOS = JsonUtils.toJavaSet(partyVoteInfos, PartyVoteInfoVO.class);
            final List<String> instIds = partyVoteInfoVOS.stream().map(PartyVoteInfoVO::getPartyId).collect(Collectors.toList());
            final Map<String, String> instMap = instRepository.findByInstIdIn(instIds).stream().collect(Collectors.toMap(InstDO::getInstId, InstDO::getName));
            partyVoteInfoVOS = partyVoteInfoVOS.stream().filter(e -> !StringUtils.equals(e.getPartyId(), projectDO.getOwnerId())).collect(Collectors.toSet());
            partyVoteInfoVOS.forEach(e -> e.setPartyName(instMap.get(e.getPartyId())));
            return ProjectVO.builder().projectId(projectId).projectName(projectDO.getName())
                    .description(projectDO.getDescription()).computeMode(projectDO.getComputeMode())
                    .teeNodeId(ObjectUtils.isEmpty(projectDO.getProjectInfo()) ? null : projectDO.getProjectInfo().getTeeDomainId())
                    .nodes(pnps.stream().map(it -> ProjectNodeVO.from(it, null)).collect(Collectors.toList()))
                    .insts(pips.stream().map(ProjectInstVO::from).collect(Collectors.toList()))
                    .graphCount(graphCount).jobCount(jobCount).gmtCreate(DateTimes.toRfc3339(projectDO.getGmtCreate()))
                    .status(ProjectStatusEnum.parse(projectDO.getStatus()))
                    .initiator(projectDO.getOwnerId())
                    .initiatorName(instMap.get(projectDO.getOwnerId()))
                    .partyVoteInfos(partyVoteInfoVOS)
                    .computeFunc(projectDO.getComputeFunc())
                    .voteId(projectIdVoteId.get(projectId))
                    .build();
        }).sorted(Comparator.comparing(ProjectVO::getGmtCreate).reversed()).collect(Collectors.toList());
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void archiveProject(final ArchiveProjectRequest archiveProjectRequest) {
        final Optional<ProjectDO> projectDOOptional = projectRepository.findById(archiveProjectRequest.getProjectId());
        if (projectDOOptional.isEmpty()) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_NOT_EXISTS);
        }
        final String ownerId = projectDOOptional.get().getOwnerId();
        if (!StringUtils.equals(ownerId, UserContext.getUser().getOwnerId())) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_ARCHIVE_FAIL);
        }
        if (!ProjectStatusEnum.REVIEWING.getCode().equals(projectDOOptional.get().getStatus())) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_CAN_NOT_ARCHIVE);
        }
        projectInstRepository.deleteByUpkProjectId(archiveProjectRequest.getProjectId());
        projectNodeRepository.deleteByUpkProjectId(archiveProjectRequest.getProjectId());
        final ProjectDO projectDO = projectDOOptional.get();
        projectDO.setStatus(ProjectStatusEnum.ARCHIVED.getCode());
        projectRepository.save(projectDO);
        externalLogService.adminLog(
            "项目归档",
            "project.archive", 
            AdminLogParams.success(AdminLogParams.OperationType.ARCHIVE, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", archiveProjectRequest.getProjectId())
        );
    }

    /**
     * Open the project information by projectId
     *
     * @param projectId target projectId
     * @return project data object
     */
    public ProjectDO openProject(final String projectId) {
        final Optional<ProjectDO> projectOpt = projectRepository.findById(projectId);
        if (projectOpt.isEmpty()) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_NOT_EXISTS);
        }
        return projectOpt.get();
    }

    /**
     * project_graph_node  outputs fix derived fields for chexian
     *
     * @param projectId project resource ID
     * @param graphId   project graphId
     * @return ProjectOutputVO
     */
    @Override
    public ProjectOutputVO getProjectAllOutTable(final String projectId, final String graphId) {
        final ProjectDO project = openProject(projectId);
        final List<ProjectGraphNodeDO> projectGraphNodeDOS = projectGraphNodeRepository.findByProjectIdAndGraphId(projectId, graphId);
        return ProjectOutputVO.builder().projectId(project.getProjectId()).projectName(project.getName())
                .description(project.getDescription()).computeMode(project.getComputeMode())
                .nodes(projectGraphNodeDOS.stream().map(ProjectGraphOutputVO::from).collect(Collectors.toList()))
                .build();
    }

    @Override
    public void updateProjectTableConfig(final AddProjectDatatableRequest request) {
        final Map<String, TableColumnConfigParam> configs = Maps.newHashMap();
        if (!CollectionUtils.isEmpty(request.getConfigs())) {
            request.getConfigs().forEach(
                    it -> configs.put(it.getColName(), it)
            );
        }
        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            final ProjectFeatureTableDO projectFeatureTableDO = openProjectFeatureTable(request.getProjectId(), request.getNodeId(), request.getDatatableId());
            projectFeatureTableDO.setTableConfig(
                    projectFeatureTableDO.getTableConfig().stream().map(c ->
                                    ProjectDatatableDO.TableColumnConfig.from(
                                            new ProjectDatatableDO.TableColumn(c.getColName(), c.getColType(), c.getColComment()),
                                            configs.containsKey(c.getColName()) && configs.get(c.getColName()).isAssociateKey(),
                                            configs.containsKey(c.getColName()) && configs.get(c.getColName()).isGroupKey(),
                                            configs.containsKey(c.getColName()) && configs.get(c.getColName()).isLabelKey(),
                                            configs.containsKey(c.getColName()) && configs.get(c.getColName()).isProtection()
                                    ))
                            .collect(Collectors.toList())
            );
            projectFeatureTableRepository.save(projectFeatureTableDO);
            return;
        }
        final List<ProjectDatatableDO> datatableDOS = projectDatatableRepository.findByDatableId(request.getProjectId(), request.getDatatableId());
        if (CollectionUtils.isEmpty(datatableDOS)) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_DATATABLE_NOT_EXISTS);
        }

        final ProjectDatatableDO projectDatatableDO = datatableDOS.get(0);
        // for column that not exist in table, just ignore
        projectDatatableDO.setTableConfig(
                projectDatatableDO.getTableConfig().stream().map(c ->
                                ProjectDatatableDO.TableColumnConfig.from(
                                        new ProjectDatatableDO.TableColumn(c.getColName(), c.getColType(), c.getColComment()),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isAssociateKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isGroupKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isLabelKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isProtection()
                                ))
                        .collect(Collectors.toList())
        );
        projectDatatableRepository.save(projectDatatableDO);
        externalLogService.adminLog(
            "项目更新数据表配置",
            "project.update_datatable_config", 
            AdminLogParams.success(AdminLogParams.OperationType.UPDATE, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectId", request.getProjectId())
                .addRequestParam("nodeId", request.getNodeId())
                .addRequestParam("datatableId", request.getDatatableId())
        );
    }


    @Override
    public Set<ProjectGraphDomainDataSourceVO> getProjectGraphDomainDataSource(final GetProjectGraphDomainDataSourceRequest request) {
        openProject(request.getProjectId());
        final Set<ProjectGraphDomainDataSourceVO> result = Sets.newHashSet();
        final Set<String> controlNodeIds = projectGraphDomainDatasourceService.getControlNodeIds(request.getProjectId());
        if (!CollectionUtils.isEmpty(controlNodeIds)) {
            controlNodeIds.forEach(n -> {
                final NodeDO nodeDO = nodeRepository.findByNodeId(n);
                result.add(ProjectGraphDomainDataSourceVO.builder()
                        .nodeId(n)
                        .nodeName(ObjectUtils.isEmpty(nodeDO) ? n : nodeDO.getName())
                        .dataSources(projectGraphDomainDatasourceService.getDomainDataSourcesByProjectAndComputeMode(request.getProjectId(), n))
                        .build());
            });
        }
        return result;
    }

    @Override
    public ProjectParticipantsDetailVO getProjectParticipants(final ProjectParticipantsRequest request) {
        final String voteId = request.getVoteId();
        final Optional<VoteRequestDO> voteRequestDOOptional = voteRequestRepository.findById(voteId);
        if (voteRequestDOOptional.isEmpty()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        final VoteRequestDO voteRequestDO = voteRequestDOOptional.get();
        final String requestMsg = voteRequestDO.getRequestMsg();
        final VoteRequestMessage voteRequestMessage = JsonUtils.toJavaObject(requestMsg, VoteRequestMessage.class);
        final String voteRequestMessageBodyBase64 = voteRequestMessage.getBody();
        final VoteRequestBody voteRequestBody = JsonUtils.toJavaObject(new String(Base64Utils.decode(voteRequestMessageBodyBase64)), VoteRequestBody.class);
        final Set<VoteRequestDO.PartyVoteInfo> partyVoteInfos = voteRequestDO.getPartyVoteInfos();
        final List<PartyVoteStatus> partyVoteStatusList = new ArrayList<>();
        final List<InstDO> instDOS = instRepository.findByInstIdIn(partyVoteInfos.stream().map(VoteRequestDO.PartyVoteInfo::getPartyId).collect(Collectors.toList()));
        final Map<String, String> instMap = instDOS.stream().collect(Collectors.toMap(InstDO::getInstId, InstDO::getName));
        for (final VoteRequestDO.PartyVoteInfo partyVoteInfo : partyVoteInfos) {
            final PartyVoteStatus partyVoteStatus = PartyVoteStatus.builder()
                    .reason(partyVoteInfo.getReason())
                    .action(partyVoteInfo.getAction())
                    .participantID(partyVoteInfo.getPartyId())
                    .participantName(instMap.get(partyVoteInfo.getPartyId()))
                    .build();
            partyVoteStatusList.add(partyVoteStatus);
        }
        final Optional<ProjectApprovalConfigDO> projectApprovalConfigDOOptional = projectApprovalConfigRepository.findById(voteId);
        if (projectApprovalConfigDOOptional.isEmpty()) {
            throw SecretpadException.of(VoteErrorCode.VOTE_NOT_EXISTS);
        }
        final ProjectApprovalConfigDO projectApprovalConfigDO = projectApprovalConfigDOOptional.get();
        //Obtain the corresponding relationship between each node of the created project
        final List<ParticipantNodeInstVO> participantNodeInstVOS = projectApprovalConfigDO.getParticipantNodeInfo();
        for (final ParticipantNodeInstVO participantNodeInstVO : participantNodeInstVOS) {
            participantNodeInstVO.setInitiatorNodeName(nodeRepository.findByNodeId(participantNodeInstVO.getInitiatorNodeId()).getName());
            for (final ParticipantNodeInstVO.NodeInstVO invitee : participantNodeInstVO.getInvitees()) {
                final NodeDO nodeDO = nodeRepository.findByNodeId(invitee.getInviteeId());
                final InstDO instDO = instRepository.findByInstId(nodeDO.getInstId());
                invitee.setInstId(instDO.getInstId());
                invitee.setInstName(instDO.getName());
                invitee.setInviteeName(nodeDO.getName());
            }
        }
        final String projectId = projectApprovalConfigDO.getProjectId();
        final Optional<ProjectDO> projectDOOptional = projectRepository.findById(projectId);
        if (projectDOOptional.isEmpty()) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_NOT_EXISTS);
        }
        final ProjectDO projectDO = projectDOOptional.get();
        final String projectName = projectDO.getName();
        return ProjectParticipantsDetailVO.builder()
                .initiatorId(voteRequestBody.getInitiator())
                .initiatorName(instRepository.findByInstId(voteRequestBody.getInitiator()).getName())
                .projectName(projectName)
                .partyVoteStatuses(partyVoteStatusList)
                .participantNodeInstVOS(participantNodeInstVOS)
                .computeFunc(projectDO.getComputeFunc())
                .computeMode(projectDO.getComputeMode())
                .projectDesc(projectDO.getDescription())
                .gmtCreated(DateTimes.toRfc3339(projectDO.getGmtCreate()))
                .build();
    }


    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addDatatablePsiToProject(final AddPsiDatatableGrantRequest request) {
        // 验证数据表是否存在
        if (request == null || request.getGrantNodeId().isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.QUERY_DATATABLE_GRANT_FAILED, "Invalid request parameters");
        }
        
        // 处理列配置
        final Map<String, TableColumnConfigParam> configs = Maps.newHashMap();
        if (!CollectionUtils.isEmpty(request.getConfigs())) {
            request.getConfigs().forEach(
                    it -> configs.put(it.getColName(), it)
            );
        }
    
        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            handlePsiHttpDatatableGrant(request, configs);
        } else {
            handleNormalDatatableGrant(request, configs);
        }
        externalLogService.adminLog(
            "授权数据表到PSI项目",
            "project.add_datatable_psi", 
            AdminLogParams.success(AdminLogParams.OperationType.GRANT, AdminLogParams.Module.PROJECT)
                .addRequestParam("projectType", request.getProjectType())
                .addRequestParam("nodeId", request.getGrantNodeId())
                .addRequestParam("datatableId", request.getDatatableId())
        );
    }

    /**
     * Query project datatable data transfer object list by projectId then collect to a map
     *
     * @param projectId target projectId
     * @return Map of node datatableId and datatable data transfer object
     */
    private Map<DatatableDTO.NodeDatatableId, DatatableDTO> getProjectDatatableDtos(final String projectId) {
        final List<ProjectDatatableDO.UPK> pdUpks = projectDatatableRepository.findUpkByProjectId(projectId,
                ProjectDatatableDO.ProjectDatatableSource.IMPORTED);
        log.info("getProjectDatatableDtos pdUpks {}", pdUpks);
        final List<DatatableDTO.NodeDatatableId> nodeDatatableIds = pdUpks.stream()
                .map(upk -> DatatableDTO.NodeDatatableId.from(upk.getNodeId(), upk.getDatatableId()))
                .collect(Collectors.toList());
        log.info("getProjectDatatableDtos nodeDatatableIds {}", nodeDatatableIds);
        return datatableManager.findByIdsFromProjectConfig(nodeDatatableIds, (currentNodeId, extra) -> nodeManager.getTargetNodeId(currentNodeId, projectId));
    }

    /**
     * Check domain data grant, if not exists then create
     *
     * @param nodeId       domain id
     * @param grantNodeId  grant domain id
     * @param domainDataId domain data id
     */
    private void checkOrCreateDomainDataGrant(final String nodeId, final String grantNodeId, final String domainDataId) {
        final String domainDataGrantId = domainDataId + "-" + grantNodeId;
        try {
            datatableGrantManager.queryDomainGrant(nodeId, domainDataGrantId);
            // domain data grant exists
            return;
        } catch (final Exception e) {
            LOGGER.info("domain data grant not exists, nodeId = {}, domainDataGrantId = {}", nodeId, domainDataGrantId);
        }
        // create domain data grant
        datatableGrantManager.createDomainGrant(nodeId, grantNodeId, domainDataId, domainDataGrantId);
    }

    private List<NodeSimpleInfo> getParties(final List<String> parties, final NodeRepository nodeRepository) {
        return nodeRepository.findByNodeIdIn(parties).stream().map(e -> {
            final NodeSimpleInfo build = NodeSimpleInfo.builder().nodeName(e.getName()).nodeId(e.getNodeId()).build();
            return build;
        }).collect(Collectors.toList());
    }

    /**
     * Open the institution information by institutionId
     *
     * @param instId target institutionId
     * @return institution data object
     */
    private InstDO openInst(final String instId) {
        final Optional<InstDO> instOpt = instRepository.findById(instId);
        if (instOpt.isEmpty()) {
            throw SecretpadException.of(InstErrorCode.INST_NOT_EXISTS);
        }
        return instOpt.get();
    }

    /**
     * Open the node information by nodeId
     *
     * @param nodeId target nodeId
     * @return node data object
     */
    private NodeDO openNode(final String nodeId) {
        final Optional<NodeDO> nodeOpt = nodeRepository.findById(nodeId);
        if (nodeOpt.isEmpty()) {
            throw SecretpadException.of(NodeErrorCode.NODE_NOT_EXIST_ERROR);
        }
        return nodeOpt.get();
    }

    /**
     * Open the project node information by nodeId
     *
     * @param projectId target projectId
     * @param nodeId    target nodeId
     * @return project node data object
     */
    private ProjectNodeDO openProjectNode(final String projectId, final String nodeId) {
        final Optional<ProjectNodeDO> projectNodeDOopt = projectNodeRepository.findById(new ProjectNodeDO.UPK(projectId, nodeId));
        if (projectNodeDOopt.isEmpty()) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_NODE_NOT_EXISTS);
        }
        return projectNodeDOopt.get();
    }


    /**
     * Open the project datatable information by projectId, nodeId and datatableId
     *
     * @param projectId   target projectId
     * @param nodeId      target nodeId
     * @param datatableId target datatableId
     * @return project datatable data object
     */
    private ProjectDatatableDO openProjectDatatable(final String projectId, final String nodeId, final String datatableId) {
        final Optional<ProjectDatatableDO> projectDatatableOpt = projectDatatableRepository.findById(
                new ProjectDatatableDO.UPK(projectId, nodeId, datatableId));
        if (projectDatatableOpt.isEmpty()) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_DATATABLE_NOT_EXISTS);
        }
        return projectDatatableOpt.get();
    }

    /**
     * Open the project feature table information by projectId, nodeId and featureTableId
     *
     * @param projectId      target projectId
     * @param nodeId         target nodeId
     * @param featureTableId target featureTableId
     * @return project datatable data object
     */
    private ProjectFeatureTableDO openProjectFeatureTable(final String projectId, final String nodeId, final String featureTableId) {
        final Optional<ProjectFeatureTableDO> projectFeatureTableDOOptional = projectFeatureTableRepository.findById(
                new ProjectFeatureTableDO.UPK(projectId, nodeId, featureTableId, DomainDatasourceConstants.DEFAULT_HTTP_DATASOURCE_ID));
        if (projectFeatureTableDOOptional.isEmpty()) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_FEATURE_TABLE_NOT_EXISTS);
        }
        return projectFeatureTableDOOptional.get();
    }

    /**
     * Open the project feature table information by projectId, nodeId and featureTableId
     *
     * @param nodeId         target nodeId
     * @param featureTableId target featureTableId
     * @return project datatable data object
     */
    private FeatureTableDO openFeatureTable(final String nodeId, final String featureTableId) {
        final Optional<FeatureTableDO> featureTableDOOptional = featureTableRepository.findById(new FeatureTableDO.UPK(featureTableId, nodeId, DomainDatasourceConstants.DEFAULT_HTTP_DATASOURCE_ID));
        if (featureTableDOOptional.isEmpty()) {
            throw SecretpadException.of(ProjectErrorCode.PROJECT_FEATURE_TABLE_NOT_EXISTS);
        }
        return featureTableDOOptional.get();
    }

    /**
     * Open the project job information by projectId and jobId
     *
     * @param projectId target projectId
     * @param jobId     target jobId
     * @return project job data object
     */
    private ProjectJobDO openProjectJob(final String projectId, final String jobId) {
        Optional<ProjectJobDO> jobOpt = projectJobRepository.findById(new ProjectJobDO.UPK(projectId, jobId));
        if (jobOpt.isEmpty()) {
            final Optional<ProjectScheduleJobDO> projectScheduleJobDOOptional = projectScheduleJobRepository.findById(new ProjectScheduleJobDO.UPK(projectId, jobId));
            if (projectScheduleJobDOOptional.isEmpty()) {
                throw SecretpadException.of(JobErrorCode.PROJECT_JOB_NOT_EXISTS);
            } else {
                jobOpt = Optional.of(ProjectScheduleJobDO.convertToProjectJobDO(projectScheduleJobDOOptional.get()));
            }

        }
        return jobOpt.get();
    }

    /**
     * Open the datatable information by nodeId and datatableId
     *
     * @param nodeId      target nodeId
     * @param datatableId target datatableId
     * @return datatable data transfer object
     */
    private DatatableDTO openDatatable(final String nodeId, final String datatableId) {
        final Optional<DatatableDTO> datatableOpt = datatableManager.findById(DatatableDTO.NodeDatatableId.from(nodeId, datatableId));
        if (datatableOpt.isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.DATATABLE_NOT_EXISTS);
        }
        return datatableOpt.get();
    }

    /**
     * if input node is not local inst , find a related local node
     */
    private DatatableDTO openDatatable(final String nodeId, final String datatableId, final String projectId) {
        final DatatableDTO.NodeDatatableId query = DatatableDTO.NodeDatatableId.from(nodeManager.getTargetNodeId(nodeId, projectId), datatableId);
        final Optional<DatatableDTO> datatableOpt = datatableManager.findById(query);
        if (datatableOpt.isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.DATATABLE_NOT_EXISTS);
        }
        return datatableOpt.get();
    }

    private List<String> distinctLogs(final GraphNodeTaskLogsVO graphNodeTaskLogsVO, final String index) {
        final List<String> logs = graphNodeTaskLogsVO.getLogs();
        final List<String> uniqueList = new ArrayList<>();
        boolean flag = false;
        for (final String str : logs) {
            if (str.contains(index) && !str.contains("failed")) {
                if (!flag) {
                    uniqueList.add(str);
                } else {
                    LOGGER.info("remove log {}", str);
                }
                flag = true;
            } else {
                uniqueList.add(str);
            }
        }
        graphNodeTaskLogsVO.setLogs(uniqueList);
        return uniqueList;
    }
    
    private void handlePsiHttpDatatableGrant(AddPsiDatatableGrantRequest request, Map<String, TableColumnConfigParam> configs) {
        
        final String psiGrantNodeId = request.getGrantNodeId();
        final FeatureTableDO featureTableDO = openFeatureTable(request.getNodeId(), request.getDatatableId());
        List<CommonDatatableConfigDO.TableColumnConfig> columnConfigs = featureTableDO.getColumns().stream().map(c ->
                                        CommonDatatableConfigDO.TableColumnConfig.from(
                                        new CommonDatatableConfigDO.TableColumn(c.getColName(), c.getColType(), c.getColComment()),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isAssociateKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isGroupKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isLabelKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isProtection()
                                ))
                        .collect(Collectors.toList());
        
        datatableAuthService.updatePsiFeatureDatatableGrant(
            request.getDatatableId(), 
            request.getNodeId(), 
            psiGrantNodeId,
            columnConfigs,
            request.getDatasourceId()
        );
    }
    
    private void handleNormalDatatableGrant(AddPsiDatatableGrantRequest request, Map<String, TableColumnConfigParam> configs) {

        final String grantNodeId = request.getGrantNodeId();
        final DatatableDTO datatable = openDatatable(request.getNodeId(), request.getDatatableId());
        
        // 为所有被授权节点创建数据授权
        if (!grantNodeId.isEmpty()) {
            checkOrCreateDomainDataGrant(request.getNodeId(), grantNodeId, datatable.getDatatableId());
        }

        List<CommonDatatableConfigDO.TableColumnConfig> columnConfigs = datatable.getSchema().stream().map(c ->
                                        CommonDatatableConfigDO.TableColumnConfig.from(
                                        new CommonDatatableConfigDO.TableColumn(c.getColName(), c.getColType(), c.getColComment()),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isAssociateKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isGroupKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isLabelKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isProtection()
                                ))
                        .collect(Collectors.toList());
        
        datatableAuthService.updateDatatableGrant(
            request.getDatatableId(),
            request.getNodeId(),
            grantNodeId,
            columnConfigs
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDatatableFromPsiProject(final DeletePsiDatatableRequest request) {
        // 如果授权节点ID为空，直接返回
        if (request.getGrantNodeId() == null) {
            log.warn("grantNodeId is null, skip delete datatable from psi project");
            return;
        }

        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            // 检查是否还有其他项目使用该特征表
            boolean hasOtherAuths = checkHasOtherFeatureTableAuths(
                request.getNodeId(), 
                request.getDatatableId(), 
                request.getGrantNodeId()
            );
            
            // 如果没有其他授权,则同步删除被授权方的数据
            if (!hasOtherAuths) {
                // 创建删除事件并同步到被授权节点
                syncDeleteFeatureTableToGrantNode(request.getNodeId(), request.getDatatableId(), request.getGrantNodeId());
                log.info("No other auths found, synced delete feature table to grant node: {}", 
                    request.getGrantNodeId());
            }
            // 处理HTTP类型数据表
            datatableAuthService.openPsiFeatureDatatable(request.getNodeId(), request.getDatatableId(), request.getGrantNodeId());
            
            // 删除PSI特征表授权
            PsiFeatureDatatableDO psiFeatureTable = psiFeatureDatatableRepository.findById(
                new PsiFeatureDatatableDO.UPK(request.getNodeId(), request.getDatatableId(), request.getGrantNodeId(), request.getDatasourceId())
            ).orElseThrow(() -> SecretpadException.of(DatatableErrorCode.QUERY_DATATABLE_GRANT_FAILED));
            
            psiFeatureDatatableRepository.delete(psiFeatureTable);
        } else {
            // 检查是否还有其他项目使用该数据表
            boolean hasOtherAuths = checkHasOtherDatatableAuths(
                request.getNodeId(), 
                request.getDatatableId(), 
                request.getGrantNodeId()
            );
            
            // 如果没有其他授权,则同步删除被授权方的数据
            if (!hasOtherAuths) {
                // 创建删除事件并同步到被授权节点
                syncDeleteDatatableToGrantNode(request.getNodeId(), request.getDatatableId(), request.getGrantNodeId());
                log.info("No other auths found, synced delete datatable to grant node: {}", 
                    request.getGrantNodeId());
            }

            // 处理普通数据表
            datatableAuthService.openPsiDatatable(request.getNodeId(), request.getDatatableId(), request.getGrantNodeId());

            // 删除PSI数据表授权
            PsiDatatableDO psiDatatable = psiDatatableRepository.findById(
                new PsiDatatableDO.UPK(request.getDatatableId(), request.getNodeId(), request.getGrantNodeId())
            ).orElseThrow(() -> SecretpadException.of(DatatableErrorCode.QUERY_DATATABLE_GRANT_FAILED));
            
            psiDatatableRepository.delete(psiDatatable);
        }
    }
    
    /**
     * 检查是否还有其他项目使用该数据表
     */
    private boolean checkHasOtherDatatableAuths(String nodeId, String datatableId, String grantNodeId) {
        // 查询是否还有其他授权记录
        List<PsiDatatableDO> otherPsiAuths = psiDatatableRepository.findOtherAuths(
            datatableId, nodeId, grantNodeId
        );

        // 查询是否还有其他授权记录
        List<FiDatatableDO> otherFiAuths = fiDatatableRepository.findOtherAuths(
            datatableId, nodeId, grantNodeId
        );
        
        // TODO: 后续添加其他项目类型的检查
        
        return !CollectionUtils.isEmpty(otherPsiAuths) || !CollectionUtils.isEmpty(otherFiAuths);
    }
    
    /**
     * 检查是否还有其他项目使用该特征表
     */
    private boolean checkHasOtherFeatureTableAuths(String nodeId, String featureTableId, String grantNodeId) {
        // 查询是否还有其他授权记录
        List<PsiFeatureDatatableDO> otherPsiAuths = psiFeatureDatatableRepository.findOtherFeatureAuths(
            featureTableId, nodeId, grantNodeId
        );

        // 查询是否还有其他授权记录
        List<FiFeatureDatatableDO> otherFiAuths = fiFeatureDatatableRepository.findOtherFeatureAuths(
            featureTableId, nodeId, grantNodeId
        );
        
        // TODO: 后续添加其他项目类型的检查
        
        return !CollectionUtils.isEmpty(otherPsiAuths) || !CollectionUtils.isEmpty(otherFiAuths);
    }
    
    /**
     * 同步删除数据表到被授权节点
     */
    private void syncDeleteDatatableToGrantNode(String nodeId, String datatableId, String grantNodeId) {
        // 收集需要接收同步消息的节点ID
        List<String> nodeIds = new ArrayList<>();
        nodeIds.add(nodeId);
        nodeIds.add(grantNodeId);
        
        // 创建删除事件
        EntityChangeListener.DbChangeEvent<BaseAggregationRoot> deleteEvent = new EntityChangeListener.DbChangeEvent<>();
        deleteEvent.setAction(DbChangeAction.REMOVE.getVal());
        deleteEvent.setNodeIds(nodeIds);
        deleteEvent.setDType(CommonDatatableConfigDO.class.getTypeName());
        
        // 直接使用正常的数据实体作为删除源
        CommonDatatableConfigDO config = new CommonDatatableConfigDO();
        config.setUpk(new CommonDatatableConfigDO.UPK(
            datatableId,
            nodeId
        ));
        
        // 设置为事件源
        deleteEvent.setSource(config);
        
        // 发送同步事件
        dataSyncProducerTemplate.push(deleteEvent);
    }
    
    /**
     * 同步删除特征表到被授权节点
     */
    private void syncDeleteFeatureTableToGrantNode(String nodeId, String featureTableId, String grantNodeId) {
        // 创建删除事件
        EntityChangeListener.DbChangeEvent<BaseAggregationRoot> deleteEvent = new EntityChangeListener.DbChangeEvent<>();
        deleteEvent.setAction(DbChangeAction.REMOVE.getVal());
        
        List<String> instIds = new ArrayList<>();
        instIds.add(nodeId);
        instIds.add(grantNodeId);
        deleteEvent.setNodeIds(instIds);
        deleteEvent.setDType(CommonFeatureDatatableConfigDO.class.getTypeName());
        
        // 直接使用正常的数据实体作为删除源
        CommonFeatureDatatableConfigDO config = new CommonFeatureDatatableConfigDO();
        config.setUpk(new CommonFeatureDatatableConfigDO.UPK(
            featureTableId,
            nodeId,
            grantNodeId
        ));
        
        // 设置为事件源
        deleteEvent.setSource(config);
        
        // 发送同步事件
        dataSyncProducerTemplate.push(deleteEvent);
    }

    @Override
    public void updatePsiDatatableConfig(final AddPsiDatatableGrantRequest request) {
        // 验证数据表是否存在
        if (request == null || request.getGrantNodeId().isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.QUERY_DATATABLE_GRANT_FAILED, "Invalid request parameters");
        }
        
        // 处理列配置
        final Map<String, TableColumnConfigParam> configs = Maps.newHashMap();
        if (!CollectionUtils.isEmpty(request.getConfigs())) {
            request.getConfigs().forEach(
                    it -> configs.put(it.getColName(), it)
            );
        }
    
        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            handlePsiHttpDatatableGrant(request, configs);
        } else {
            handleNormalDatatableGrant(request, configs);
        }
    }

    /**
     * 添加联合预测数据表授权
     *
     * @param request 添加请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void addDatatableFiToProject(final AddFiDatatableGrantRequest request) {
        // 验证数据表是否存在
        if (request == null || request.getGrantNodeId().isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.QUERY_DATATABLE_GRANT_FAILED, "Invalid request parameters");
        }
        
        // 处理列配置
        final Map<String, TableColumnConfigParam> configs = new HashMap<>();
        if (!CollectionUtils.isEmpty(request.getConfigs())) {
            request.getConfigs().forEach(
                    it -> configs.put(it.getColName(), it)
            );
        }

        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            handleFiHttpDatatableGrant(request, configs);
        } else {
            handleFiNormalDatatableGrant(request, configs);
        }
        externalLogService.adminLog(
            "授权数据表到联合预测项目",
            "project.add_datatable_fi", 
            AdminLogParams.success(AdminLogParams.OperationType.GRANT, AdminLogParams.Module.PROJECT)
                .addRequestParam("nodeId", request.getGrantNodeId())
                .addRequestParam("datatableId", request.getDatatableId())
        );
    }

    /**
     * 处理HTTP类型的联合预测数据表授权
     */
    private void handleFiHttpDatatableGrant(AddFiDatatableGrantRequest request, Map<String, TableColumnConfigParam> configs) {
        final String fiGrantNodeId = request.getGrantNodeId();
        final FeatureTableDO featureTableDO = openFeatureTable(request.getNodeId(), request.getDatatableId());
        List<CommonDatatableConfigDO.TableColumnConfig> columnConfigs = featureTableDO.getColumns().stream().map(c ->
                                        CommonDatatableConfigDO.TableColumnConfig.from(
                                        new CommonDatatableConfigDO.TableColumn(c.getColName(), c.getColType(), c.getColComment()),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isAssociateKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isGroupKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isLabelKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isProtection()
                                ))
                        .collect(Collectors.toList());
        
        fiDatatableAuthService.updateFiFeatureDatatableGrant(
            request.getDatatableId(), 
            request.getNodeId(), 
            fiGrantNodeId,
            columnConfigs,
            request.getDatasourceId()
        );
    }

    /**
     * 处理普通类型的联合预测数据表授权
     */
    private void handleFiNormalDatatableGrant(AddFiDatatableGrantRequest request, Map<String, TableColumnConfigParam> configs) {
        final String grantNodeId = request.getGrantNodeId();
        final DatatableDTO datatable = openDatatable(request.getNodeId(), request.getDatatableId());
        
        // 为所有被授权节点创建数据授权
        if (!grantNodeId.isEmpty()) {
            checkOrCreateDomainDataGrant(request.getNodeId(), grantNodeId, datatable.getDatatableId());
        }

        List<CommonDatatableConfigDO.TableColumnConfig> columnConfigs = datatable.getSchema().stream().map(c ->
                                        CommonDatatableConfigDO.TableColumnConfig.from(
                                        new CommonDatatableConfigDO.TableColumn(c.getColName(), c.getColType(), c.getColComment()),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isAssociateKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isGroupKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isLabelKey(),
                                        configs.containsKey(c.getColName()) && configs.get(c.getColName()).isProtection()
                                ))
                        .collect(Collectors.toList());
        
        fiDatatableAuthService.updateDatatableGrant(
            request.getDatatableId(),
            request.getNodeId(),
            grantNodeId,
            columnConfigs
        );
    }

    /**
     * 从联合预测项目中删除数据表
     *
     * @param request 删除请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteDatatableFromFiProject(final DeleteFiDatatableRequest request) {
        // 如果授权节点ID为空，直接返回
        if (request.getGrantNodeId() == null) {
            log.warn("grantNodeId is null, skip delete datatable from fi project");
            return;
        }

        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            // 检查是否还有其他项目使用该特征表
            boolean hasOtherAuths = checkHasOtherFeatureTableAuths(
                request.getNodeId(), 
                request.getDatatableId(), 
                request.getGrantNodeId()
            );
            
            // 删除FI特征表授权
            fiDatatableAuthService.deleteFeatureDatatableGrant(
                request.getDatatableId(),
                request.getNodeId(),
                request.getGrantNodeId(),
                request.getDatasourceId()
            );
            
            // 如果没有其他授权，则考虑删除配置
            if (!hasOtherAuths) {
                syncDeleteFeatureTableToGrantNode(request.getNodeId(), request.getDatatableId(), request.getGrantNodeId());
            }
        } else {
            // 检查是否还有其他项目使用该数据表
            boolean hasOtherAuths = checkHasOtherDatatableAuths(
                request.getNodeId(), 
                request.getDatatableId(),
                request.getGrantNodeId()
            );
            
            // 删除FI数据表授权
            fiDatatableAuthService.deleteDatatableGrant(
                request.getDatatableId(),
                request.getNodeId(),
                request.getGrantNodeId()
            );
            
            // 如果没有其他授权，则考虑删除配置
            if (!hasOtherAuths) {
                syncDeleteDatatableToGrantNode(request.getNodeId(), request.getDatatableId(), request.getGrantNodeId());
            }
        }
    }

    /**
     * 更新联合预测数据表配置
     *
     * @param request 更新请求
     */
    public void updateFiDatatableConfig(final AddFiDatatableGrantRequest request) {
        // 验证数据表是否存在
        if (request == null || request.getGrantNodeId().isEmpty()) {
            throw SecretpadException.of(DatatableErrorCode.QUERY_DATATABLE_GRANT_FAILED, "Invalid request parameters");
        }
        
        // 处理列配置
        final Map<String, TableColumnConfigParam> configs = new HashMap<>();
        if (!CollectionUtils.isEmpty(request.getConfigs())) {
            request.getConfigs().forEach(
                    it -> configs.put(it.getColName(), it)
            );
        }

        if (DataTableTypeEnum.HTTP.name().equals(request.getType())) {
            handleFiHttpDatatableGrant(request, configs);
        } else {
            handleFiNormalDatatableGrant(request, configs);
        }
    }
}
