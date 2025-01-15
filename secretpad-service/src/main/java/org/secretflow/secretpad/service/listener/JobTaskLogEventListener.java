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

package org.secretflow.secretpad.service.listener;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.secretflow.secretpad.persistence.entity.ProjectJobDO;
import org.secretflow.secretpad.service.configuration.TaskLogConfig;
import org.secretflow.secretpad.service.JobTaskLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * Job task log event listener
*
* @author yansi
* @date 2023/6/12
*/
@Slf4j
@Service
@Component
public class JobTaskLogEventListener {
    @Autowired
    private JobTaskLogService jobTaskLogService;
    @Autowired
    private TaskLogConfig taskLogConfig;

    private ScheduledExecutorService executorService;

    @Autowired
    public JobTaskLogEventListener(JobTaskLogService jobTaskLogService, TaskLogConfig taskLogConfig) {
        this.jobTaskLogService = jobTaskLogService;
        this.taskLogConfig = taskLogConfig;
    }

    @PostConstruct
    public void init() {
        executorService = Executors.newScheduledThreadPool(1,
            new ThreadFactoryBuilder()
                .setNameFormat("job-log-checker-%d")
                .setDaemon(true)
                .build());

        executorService.scheduleAtFixedRate(
            () -> jobTaskLogService.checkAndProcessCompletedJobs(),
            taskLogConfig.getInitialDelay(),
            taskLogConfig.getCheckInterval(),
            TimeUnit.MILLISECONDS
        );
    }

    @PreDestroy
    public void destroy() {
        try {
            executorService.shutdown();
            if (!executorService.awaitTermination(60, TimeUnit.SECONDS)) {
                executorService.shutdownNow();
            }
        } catch (InterruptedException e) {
            executorService.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @EventListener
    public void onApplicationEvent(ProjectJobDO.TaskStatusTransformEvent event) {
        jobTaskLogService.processTaskStatusEvent(event);
    }
}