/*
 * Copyright (c) 2022-present Charles7c Authors. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package top.continew.admin.etl.job;

import com.aizuda.snailjob.client.job.core.annotation.JobExecutor;
import com.aizuda.snailjob.client.job.core.dto.JobArgs;
import com.aizuda.snailjob.common.log.SnailJobLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.constant.EtlConstants;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;
import top.continew.admin.etl.service.EtlJobService;
import top.continew.admin.schedule.annotation.ConditionalOnEnabledScheduleJob;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

/**
 * ETL 任务定时调度执行器
 *
 * <p>
 * 通过 SnailJob 定时触发 ETL 任务执行。SnailJob 在调度时间到达时调用此执行器，
 * 执行器从 JobArgs 中解析 etlJobId，然后调用 EtlJobService.trigger() 执行任务。
 * </p>
 *
 * @author continew
 * @since 2026/7/22
 */
@Slf4j
@Component
@ConditionalOnEnabledEtl
@ConditionalOnEnabledScheduleJob
@RequiredArgsConstructor
public class EtlJobExecutor {

    private final EtlJobService etlJobService;

    /**
     * 定时触发 ETL 任务执行
     *
     * @param jobArgs 调度参数，包含 etlJobId=xxx
     */
    @JobExecutor(name = "etlJobExecutor")
    public void execute(JobArgs jobArgs) {
        // SnailJob 线程没有租户上下文，忽略租户隔离
        TenantContextHolder.setIgnore(true);
        try {
            doExecute(jobArgs);
        } finally {
            TenantContextHolder.setIgnore(false);
        }
    }

    /**
     * 实际执行 ETL 任务触发
     *
     * @param jobArgs 调度参数
     */
    private void doExecute(JobArgs jobArgs) {
        String argsStr = String.valueOf(jobArgs.getJobParams());
        SnailJobLog.REMOTE.info("ETL 定时调度触发，参数：{}", argsStr);
        if (argsStr == null || !argsStr.startsWith(EtlConstants.SCHEDULE_ARGS_PREFIX)) {
            SnailJobLog.REMOTE.error("ETL 调度参数格式错误：{}", argsStr);
            return;
        }
        try {
            Long jobId =
                Long.parseLong(argsStr.substring(EtlConstants.SCHEDULE_ARGS_PREFIX.length()));
            etlJobService.trigger(jobId, EtlTriggerTypeEnum.SCHEDULED);
            SnailJobLog.REMOTE.info("ETL 任务 [{}] 定时触发完成", jobId);
        } catch (Exception e) {
            SnailJobLog.REMOTE.error("ETL 任务定时触发失败：{}", e.getMessage());
            throw e;
        }
    }
}
