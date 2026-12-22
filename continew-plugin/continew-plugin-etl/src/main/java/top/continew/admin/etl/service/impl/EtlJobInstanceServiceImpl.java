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

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.model.query.EtlJobInstanceQuery;
import top.continew.admin.etl.model.req.EtlCallbackReq;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.admin.etl.service.EtlAlertService;
import top.continew.admin.etl.service.EtlJobInstanceService;
import top.continew.admin.etl.service.EtlJobRetryService;
import top.continew.admin.etl.service.EtlJobService;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ETL 任务实例业务实现
 *
 * @author continew
 * @since 2026/7/21
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EtlJobInstanceServiceImpl implements EtlJobInstanceService {

    /**
     * 终态实例状态值集合
     * <p>
     * 历史清理仅允许删除这些状态的实例，运行中实例永不清理。
     * </p>
     */
    private static final List<String> TERMINAL_STATUS_VALUES = List.of(
        EtlInstanceStatusEnum.SUCCESS.getValue(), EtlInstanceStatusEnum.FAILED.getValue(),
        EtlInstanceStatusEnum.STOPPED.getValue(), EtlInstanceStatusEnum.CANCELED.getValue());

    private final EtlJobInstanceMapper baseMapper;
    private final EtlJobMapper etlJobMapper;
    private final SeaTunnelEngineClient seaTunnelClient;
    private final EtlJobService etlJobService;
    private final EtlJobRetryService retryService;
    private final EtlAlertService alertService;
    private final EtlPluginProperties properties;

    @Override
    public PageResp<EtlJobInstanceResp> page(EtlJobInstanceQuery query, PageQuery pageQuery) {
        Page<EtlJobInstanceDO> page = new Page<>(pageQuery.getPage(), pageQuery.getSize());
        Page<EtlJobInstanceDO> result = baseMapper.selectPage(page,
            Wrappers.lambdaQuery(EtlJobInstanceDO.class)
                .eq(query.getJobId() != null, EtlJobInstanceDO::getJobId, query.getJobId())
                .eq(query.getStatus() != null, EtlJobInstanceDO::getStatus, query.getStatus())
                .eq(query.getTriggerType() != null, EtlJobInstanceDO::getTriggerType,
                    query.getTriggerType())
                .ge(query.getStartTimeStart() != null, EtlJobInstanceDO::getStartTime,
                    query.getStartTimeStart())
                .le(query.getStartTimeEnd() != null, EtlJobInstanceDO::getStartTime,
                    query.getStartTimeEnd())
                .orderByDesc(EtlJobInstanceDO::getCreateTime));
        PageResp<EtlJobInstanceResp> pageResp = new PageResp<>();
        List<EtlJobInstanceResp> list =
            BeanUtil.copyToList(result.getRecords(), EtlJobInstanceResp.class);
        // 批量填充关联的任务名称和任务编码
        fillJobInfo(list);
        pageResp.setList(list);
        pageResp.setTotal(result.getTotal());
        return pageResp;
    }

    /**
     * 批量填充实例列表关联的任务名称和任务编码
     *
     * <p>
     * 一次查询本页所有 jobId 对应的 EtlJobDO，在内存中按 id 映射回填 jobName/jobCode，避免 N+1 查询。
     * </p>
     *
     * @param list 实例响应列表
     */
    private void fillJobInfo(List<EtlJobInstanceResp> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> jobIds = list.stream()
            .map(EtlJobInstanceResp::getJobId)
            .filter(java.util.Objects::nonNull)
            .collect(java.util.stream.Collectors.toSet());
        if (jobIds.isEmpty()) {
            return;
        }
        Map<Long, EtlJobDO> jobMap = etlJobMapper.selectBatchIds(jobIds)
            .stream()
            .collect(java.util.stream.Collectors.toMap(EtlJobDO::getId, j -> j, (a, b) -> a));
        for (EtlJobInstanceResp resp : list) {
            EtlJobDO job = jobMap.get(resp.getJobId());
            if (job != null) {
                resp.setJobName(job.getJobName());
                resp.setJobCode(job.getJobCode());
            }
        }
    }

    @Override
    public EtlJobInstanceResp get(Long id) {
        EtlJobInstanceDO instance = baseMapper.selectById(id);
        if (instance == null) {
            throw new BadRequestException("实例不存在");
        }
        return BeanUtil.toBean(instance, EtlJobInstanceResp.class);
    }

    @Override
    public EtlJobInstanceResp stop(Long id) {
        EtlJobInstanceDO instance = baseMapper.selectById(id);
        if (instance == null) {
            throw new BadRequestException("实例不存在");
        }
        if (EtlInstanceStatusEnum.RUNNING != instance.getStatus()
            && EtlInstanceStatusEnum.SUBMITTING != instance
                .getStatus()) {
            throw new BadRequestException("当前实例状态不支持停止");
        }
        if (StrUtil.isBlank(instance.getEngineJobId())) {
            // 尚未获得引擎作业 ID，没有可停止的引擎作业，直接进入终态
            instance.setStatus(EtlInstanceStatusEnum.STOPPED);
            markEnd(instance);
            baseMapper.updateById(instance);
            return BeanUtil.toBean(instance, EtlJobInstanceResp.class);
        }
        Map<String, Object> stopResult;
        try {
            stopResult = seaTunnelClient.stopJob(instance.getEngineJobId());
        } catch (Exception e) {
            // 引擎调用失败时保持原状态，避免实例卡在「停止中」而引擎仍在运行
            throw new BadRequestException("调用引擎停止任务失败：" + e.getMessage());
        }
        Object resultStatus = stopResult == null ? null : stopResult.get("status");
        if (resultStatus != null && "fail".equalsIgnoreCase(String.valueOf(resultStatus))) {
            Object message = stopResult.get("message");
            throw new BadRequestException("引擎拒绝停止任务：" + (message == null ? "未知原因" : message));
        }
        // 停止是异步过程：仅标记 STOPPING，endTime 待轮询确认终态（或停止超时）后再写入
        instance.setStatus(EtlInstanceStatusEnum.STOPPING);
        baseMapper.updateById(instance);
        return BeanUtil.toBean(instance, EtlJobInstanceResp.class);
    }

    @Override
    public EtlJobInstanceResp rerun(Long id) {
        EtlJobInstanceDO instance = baseMapper.selectById(id);
        if (instance == null) {
            throw new BadRequestException("实例不存在");
        }
        return etlJobService.trigger(instance.getJobId(), EtlTriggerTypeEnum.RERUN);
    }

    @Override
    public void updateByCallback(EtlCallbackReq req) {
        if (StrUtil.isBlank(req.getEngineJobId())) {
            throw new BadRequestException("引擎任务 ID 不能为空");
        }
        EtlInstanceStatusEnum mappedStatus = mapEngineStatus(req.getStatus());
        if (mappedStatus == null) {
            throw new BadRequestException("无法识别的引擎状态：" + req.getStatus());
        }
        // 通过引擎任务 ID 查询最近的实例
        List<EtlJobInstanceDO> instances =
            baseMapper.selectList(Wrappers.lambdaQuery(EtlJobInstanceDO.class)
                .eq(EtlJobInstanceDO::getEngineJobId, req.getEngineJobId())
                .orderByDesc(EtlJobInstanceDO::getCreateTime)
                .last("LIMIT 1"));
        if (instances.isEmpty()) {
            throw new BadRequestException("未找到引擎任务对应的实例：" + req.getEngineJobId());
        }
        EtlJobInstanceDO instance = instances.get(0);
        // 记录变更前状态，用于避免重复回调导致的重复重跑/告警
        EtlInstanceStatusEnum previousStatus = instance.getStatus();
        if (isTerminalStatus(previousStatus)) {
            if (previousStatus == mappedStatus) {
                // 幂等：重复的终态回调不重复写指标、不重复告警
                log.info("实例 {} 已处于终态 {}，忽略重复回调", instance.getId(), previousStatus
                    .getValue());
                return;
            }
            throw new BadRequestException("实例已结束（" + previousStatus.getValue() + "），拒绝用回调状态 "
                + mappedStatus.getValue() + " 覆盖");
        }
        if (EtlInstanceStatusEnum.STOPPING == previousStatus
            && EtlInstanceStatusEnum.RUNNING == mappedStatus) {
            // 停止中不允许被运行回调打回运行中，停止超时由轮询兜底
            log.info("实例 {} 正在停止，忽略 RUNNING 回调", instance.getId());
            return;
        }
        instance.setStatus(mappedStatus);
        instance.setEngineStatus(req.getStatus());
        if (req.getSourceCount() != null) {
            instance.setSourceCount(req.getSourceCount());
        }
        if (req.getSinkCount() != null) {
            instance.setSinkCount(req.getSinkCount());
        }
        if (StrUtil.isNotBlank(req.getMetricsJson())) {
            instance.setMetricsJson(req.getMetricsJson());
        }
        if (StrUtil.isNotBlank(req.getErrorMessage())) {
            instance.setErrorMessage(StrUtil.sub(req.getErrorMessage(), 0, 500));
        }
        // 终态设置结束时间和耗时
        if (isTerminalStatus(mappedStatus) && instance.getEndTime() == null) {
            markEnd(instance);
        }
        baseMapper.updateById(instance);
        // 终态后置处理：运行期失败重跑判定 + 告警通知
        handleTerminalStatus(instance, previousStatus);
    }

    @Override
    public void handleTerminalStatus(EtlJobInstanceDO instance,
        EtlInstanceStatusEnum previousStatus) {
        if (instance == null || instance.getStatus() == null) {
            return;
        }
        EtlInstanceStatusEnum status = instance.getStatus();
        if (!isTerminalStatus(status)) {
            return;
        }
        // 状态未发生变化（如引擎重复回调同一终态），不重复触发重跑与告警
        if (previousStatus == status) {
            return;
        }
        if (status == EtlInstanceStatusEnum.FAILED) {
            // 失败：先尝试登记自动重跑；已登记则不告警，等重跑结果再判定
            if (retryService.scheduleRetry(instance)) {
                return;
            }
        }
        alertService.notifyInstanceFinished(instance, status);
    }

    @Override
    public int delete(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return 0;
        }
        List<EtlJobInstanceDO> instances = baseMapper.selectBatchIds(ids);
        List<Long> inFlight = instances.stream()
            .filter(item -> !isTerminalStatus(item.getStatus()))
            .map(EtlJobInstanceDO::getId)
            .toList();
        if (!inFlight.isEmpty()) {
            throw new BadRequestException("存在未结束的执行实例，请先停止后再删除：" + inFlight);
        }
        if (instances.isEmpty()) {
            return 0;
        }
        return baseMapper.physicalDeleteByIds(instances.stream()
            .map(EtlJobInstanceDO::getId)
            .toList(), TERMINAL_STATUS_VALUES);
    }

    @Override
    public int cleanup(Integer retentionDays) {
        int days = retentionDays != null
            ? retentionDays
            : properties.getCleanup().getRetentionDays();
        if (days < 0) {
            throw new BadRequestException("保留天数不能为负数");
        }
        LocalDateTime before = LocalDateTime.now().minusDays(days);
        return baseMapper.physicalDeleteTerminalBefore(TERMINAL_STATUS_VALUES, before);
    }

    /**
     * 定时清理过期实例历史
     *
     * <p>
     * 按配置 {@code continew.plugin.etl.cleanup} 的保留天数清理终态实例，
     * 避免 etl_job_instance 随执行次数无限膨胀。
     * </p>
     */
    @Scheduled(cron = "${continew.plugin.etl.cleanup.cron:0 0 4 * * ?}")
    public void scheduledCleanup() {
        EtlPluginProperties.Cleanup cleanup = properties.getCleanup();
        if (cleanup == null || !cleanup.isEnabled()) {
            return;
        }
        // 后台定时任务没有租户上下文，忽略租户隔离（跨租户统一清理）
        TenantContextHolder.setIgnore(true);
        try {
            int deleted = cleanup(cleanup.getRetentionDays());
            if (deleted > 0) {
                log.info("ETL 实例历史自动清理完成：保留 {} 天，清理 {} 条", cleanup
                    .getRetentionDays(), deleted);
            }
        } catch (Exception e) {
            log.error("ETL 实例历史自动清理失败", e);
        } finally {
            TenantContextHolder.setIgnore(false);
        }
    }

    /**
     * 将 SeaTunnel 引擎状态映射为 ETL 实例状态
     * <p>
     * 无法识别的状态返回 null，由调用方拒绝处理，避免把未知状态默认当成 RUNNING 而复活终态实例。
     * </p>
     *
     * @param engineStatus 引擎状态字符串
     * @return ETL 实例状态枚举，无法识别时为 null
     */
    private EtlInstanceStatusEnum mapEngineStatus(String engineStatus) {
        if (StrUtil.isBlank(engineStatus)) {
            return null;
        }
        return switch (engineStatus.toUpperCase()) {
            case "RUNNING" -> EtlInstanceStatusEnum.RUNNING;
            case "FINISHED" -> EtlInstanceStatusEnum.SUCCESS;
            case "FAILED", "FINISHED_WITH_ERRORS" -> EtlInstanceStatusEnum.FAILED;
            case "CANCELED", "STOPPED" -> EtlInstanceStatusEnum.CANCELED;
            default -> null;
        };
    }

    /**
     * 写入结束时间与执行耗时
     *
     * @param instance 实例
     */
    private void markEnd(EtlJobInstanceDO instance) {
        LocalDateTime endTime = LocalDateTime.now();
        instance.setEndTime(endTime);
        if (instance.getStartTime() != null) {
            instance.setDurationMs(java.time.Duration.between(instance.getStartTime(), endTime)
                .toMillis());
        }
    }

    /**
     * 判断是否为终态状态
     *
     * @param status 实例状态
     * @return 是否终态
     */
    private boolean isTerminalStatus(EtlInstanceStatusEnum status) {
        return status == EtlInstanceStatusEnum.SUCCESS || status == EtlInstanceStatusEnum.FAILED
            || status == EtlInstanceStatusEnum.CANCELED || status == EtlInstanceStatusEnum.STOPPED;
    }
}
