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

package top.continew.admin.etl.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.constant.EtlConstants;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.req.EtlJobScheduleReq;
import top.continew.admin.etl.service.EtlScheduleBridgeService;
import top.continew.admin.schedule.enums.JobBlockStrategyEnum;
import top.continew.admin.schedule.enums.JobRouteStrategyEnum;
import top.continew.admin.schedule.enums.JobStatusEnum;
import top.continew.admin.schedule.enums.JobTaskTypeEnum;
import top.continew.admin.schedule.enums.JobTriggerTypeEnum;
import top.continew.admin.schedule.model.query.JobQuery;
import top.continew.admin.schedule.model.req.JobReq;
import top.continew.admin.schedule.model.req.JobStatusReq;
import top.continew.admin.schedule.model.resp.JobResp;
import top.continew.admin.schedule.service.JobService;
import top.continew.starter.extension.crud.model.resp.PageResp;

import java.util.List;

/**
 * ETL 调度桥接业务实现
 *
 * <p>
 * 通过复用 continew-plugin-schedule 的 JobService 实现 ETL 任务的定时调度。 当调度插件未启用时，桥接方法会抛出 IllegalStateException。
 * </p>
 *
 * @author continew
 * @since 2026/7/21
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class EtlScheduleBridgeServiceImpl implements EtlScheduleBridgeService {

    private final ObjectProvider<JobService> jobServiceProvider;
    private final EtlPluginProperties properties;

    @Override
    public Long createOrUpdate(EtlJobDO job, EtlJobScheduleReq req) {
        JobService jobService = requireJobService();
        JobReq jobReq = buildJobReq(job, req);
        if (job.getScheduleJobId() != null) {
            try {
                jobReq.setId(job.getScheduleJobId());
                jobService.update(jobReq, job.getScheduleJobId());
                return job.getScheduleJobId();
            } catch (Exception e) {
                // 调度任务可能已被删除（孤儿状态），降级为重新创建
                log.warn("更新调度任务 [{}] 失败，降级为重新创建：{}", job.getScheduleJobId(), e.getMessage());
                return createAndQueryId(jobService, jobReq, job);
            }
        } else {
            return createAndQueryId(jobService, jobReq, job);
        }
    }

    /**
     * 创建调度任务并查询返回的调度任务 ID
     *
     * <p>
     * SnailJob create API 不返回任务 ID，创建后通过分页查询按 jobName 精确匹配获取。
     * 内部封装了 create + queryJobIdByJobName 两步。
     * </p>
     *
     * @param jobService 调度任务服务
     * @param jobReq     调度任务请求参数
     * @param job        ETL 任务实体（用于取 jobCode 作为 jobName）
     * @return 新创建的调度任务 ID
     */
    private Long createAndQueryId(JobService jobService, JobReq jobReq, EtlJobDO job) {
        jobReq.setId(null);
        jobService.create(jobReq);
        return queryJobIdByJobName(job.getJobCode());
    }

    @Override
    public void disable(Long scheduleJobId) {
        if (scheduleJobId == null) {
            return;
        }
        JobService jobService = requireJobService();
        JobStatusReq statusReq = new JobStatusReq();
        statusReq.setJobStatus(JobStatusEnum.DISABLED);
        jobService.updateStatus(statusReq, scheduleJobId);
    }

    @Override
    public void delete(Long scheduleJobId) {
        if (scheduleJobId == null) {
            return;
        }
        JobService jobService = requireJobService();
        // SnailJob 不允许删除启用状态的任务，先关闭再删除
        try {
            JobStatusReq statusReq = new JobStatusReq();
            statusReq.setJobStatus(JobStatusEnum.DISABLED);
            jobService.updateStatus(statusReq, scheduleJobId);
        } catch (Exception ignored) {
            // 任务可能已经是关闭状态，忽略
        }
        jobService.delete(scheduleJobId);
    }

    /**
     * 构建 SnailJob 任务请求参数
     *
     * @param job ETL 任务实体
     * @param req 调度请求参数
     * @return SnailJob 任务请求参数
     */
    private JobReq buildJobReq(EtlJobDO job, EtlJobScheduleReq req) {
        JobReq jobReq = new JobReq();
        jobReq.setGroupName(properties.getSchedule().getGroupName());
        jobReq.setJobName(job.getJobCode());
        jobReq.setDescription(req.getDescription());
        jobReq.setTriggerType(JobTriggerTypeEnum.CRON);
        jobReq.setTriggerInterval(req.getCron());
        jobReq.setTaskType(JobTaskTypeEnum.CLUSTER);
        jobReq.setExecutorInfo(properties.getSchedule().getExecutorInfo());
        jobReq.setArgsStr(EtlConstants.SCHEDULE_ARGS_PREFIX + job.getId());
        jobReq.setRouteKey(JobRouteStrategyEnum.POLLING);
        jobReq.setBlockStrategy(JobBlockStrategyEnum.DISCARD);
        jobReq.setExecutorTimeout(300);
        jobReq.setMaxRetryTimes(0);
        jobReq.setRetryInterval(1);
        jobReq.setParallelNum(1);
        jobReq.setJobStatus(JobStatusEnum.ENABLED);
        return jobReq;
    }

    /**
     * 通过任务名称查询 SnailJob 任务 ID
     *
     * @param jobName 任务名称（ETL 任务编码）
     * @return SnailJob 任务 ID，未找到时返回 null
     */
    private Long queryJobIdByJobName(String jobName) {
        JobService jobService = requireJobService();
        JobQuery query = new JobQuery();
        query.setGroupName(properties.getSchedule().getGroupName());
        query.setJobName(jobName);
        PageResp<JobResp> page = jobService.page(query);
        List<JobResp> list = page == null ? null : page.getList();
        if (list != null && !list.isEmpty()) {
            return list.get(0).getId();
        }
        return null;
    }

    /**
     * 获取 JobService，若调度插件未启用则抛出异常
     *
     * @return JobService 实例
     */
    private JobService requireJobService() {
        JobService jobService = jobServiceProvider.getIfAvailable();
        if (jobService == null) {
            throw new IllegalStateException("调度插件未启用，无法操作调度任务");
        }
        return jobService;
    }
}
