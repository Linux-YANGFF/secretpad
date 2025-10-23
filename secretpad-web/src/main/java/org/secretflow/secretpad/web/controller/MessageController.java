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
import org.secretflow.secretpad.common.annotation.AdminLog;
import org.secretflow.secretpad.common.constant.AdminLogCodeConstants;
import org.secretflow.secretpad.common.constant.resource.ApiResourceCodeConstants;
import org.secretflow.secretpad.common.enums.DataResourceTypeEnum;
import org.secretflow.secretpad.common.util.JsonUtils;
import org.secretflow.secretpad.service.MessageService;
import org.secretflow.secretpad.service.model.common.SecretPadResponse;
import org.secretflow.secretpad.service.model.message.*;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * MessageController.
 *
 * @author cml
 * @date 2023/09/20
 */
@RestController
@RequestMapping(value = "/api/v1alpha1/message")
@Tag(name = "消息管理", description = "系统消息和审批流程管理，包括投票审批、消息通知等功能")
public class MessageController {

    private final static Logger LOGGER = LoggerFactory.getLogger(MessageController.class);
    private final MessageService messageService;

    public MessageController(MessageService messageService) {
        this.messageService = messageService;
    }

    /**
     * vote invite reply
     *
     * @param voteReplyRequest
     * @return
     */
    @PostMapping(value = "/reply", consumes = "application/json")
    @Operation(summary = "回复投票邀请")
    @ApiResource(code = ApiResourceCodeConstants.MESSAGE_REPLY)
    @DataResource(field = "voteParticipantId", resourceType = DataResourceTypeEnum.NODE_ID)
    @AdminLog(value = AdminLogCodeConstants.VOTE_REPLY, messageParams = {"action", "voteId"})
    public SecretPadResponse<Object> reply(@Valid @RequestBody VoteReplyRequest voteReplyRequest) {
        messageService.reply(voteReplyRequest.getAction(), voteReplyRequest.getReason(), voteReplyRequest.getVoteParticipantId(), voteReplyRequest.getVoteId());
        return SecretPadResponse.success();
    }

    /**
     * vote info list
     *
     * @param request
     * @return
     */
    @PostMapping(value = "/list", consumes = "application/json")
    @Operation(summary = "获取消息列表")
    @ApiResource(code = ApiResourceCodeConstants.MESSAGE_LIST)
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    public SecretPadResponse<MessageListVO> list(@Valid @RequestBody MessageListRequest request) {
        LOGGER.info("params = {}", JsonUtils.toJSONString(request));
        MessageListVO messageListVO = messageService.list(request.getIsInitiator(), request.getOwnerId(), request.getType(), request.getKeyWord(), request.getIsProcessed(), request.of());
        return SecretPadResponse.success(messageListVO);
    }

    /**
     * vote detail
     *
     * @param messageDetailRequest
     * @return
     */
    @PostMapping(value = "/detail", consumes = "application/json")
    @Operation(summary = "获取消息详情")
    @ApiResource(code = ApiResourceCodeConstants.MESSAGE_DETAIL)
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    public SecretPadResponse<MessageDetailVO> detail(@Valid @RequestBody MessageDetailRequest messageDetailRequest) {
        MessageDetailVO messageDetailVO = messageService.detail(messageDetailRequest.getIsInitiator(), messageDetailRequest.getOwnerId(), messageDetailRequest.getVoteId(), messageDetailRequest.getVoteType());
        return SecretPadResponse.success(messageDetailVO);
    }

    /**
     * the count of vote ,waiting for reply
     *
     * @param messagePendingCountRequest
     * @return
     */
    @PostMapping(value = "/pending", consumes = "application/json")
    @Operation(summary = "获取待处理消息数量")
    @ApiResource(code = ApiResourceCodeConstants.MESSAGE_PENDING)
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    public SecretPadResponse<Long> pending(@Valid @RequestBody MessagePendingCountRequest messagePendingCountRequest) {
        Long pendingCount = messageService.pendingCount(messagePendingCountRequest.getOwnerId());
        return SecretPadResponse.success(pendingCount);
    }

    /**
     * 获取任务详情，用于审批时查看任务信息
     *
     * @param request 任务详情请求
     * @return 任务详情信息
     */
    @PostMapping(value = "/job/detail", consumes = "application/json")
    @Operation(summary = "获取任务详情")
    @ApiResource(code = ApiResourceCodeConstants.MESSAGE_JOB_DETAIL)
    @DataResource(field = "ownerId", resourceType = DataResourceTypeEnum.NODE_ID)
    public SecretPadResponse<MessageJobDetailVO> getJobDetail(@Valid @RequestBody MessageJobDetailRequest request) {
        LOGGER.info("获取任务详情请求: {}", JsonUtils.toJSONString(request));
        MessageJobDetailVO jobDetail = messageService.getJobDetail(request);
        return SecretPadResponse.success(jobDetail);
    }

}
