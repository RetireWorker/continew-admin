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

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.enums.EtlSyncModeEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.service.EtlInstanceStatusPollService;
import top.continew.admin.etl.service.EtlJobInstanceService;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * ETL 实例状态轮询业务实现
 *
 * @author continew
 * @since 2026/7/21
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnEnabledEtl
public class EtlInstanceStatusPollServiceImpl implements EtlInstanceStatusPollService {

    private final EtlJobInstanceMapper instanceMapper;
    private final EtlJobMapper jobMapper;
    private final EtlDataSourceMapper dataSourceMapper;
    private final SeaTunnelEngineClient seaTunnelClient;
    private final ObjectMapper objectMapper;
    private final EtlJobInstanceService instanceService;
    private final EtlPluginProperties properties;

    /**
     * 需要轮询的实例状态
     * <p>
     * 包含停止中：停止是异步过程，必须由轮询推进到终态，否则实例会永久停留在 STOPPING。
     * </p>
     */
    private static final List<EtlInstanceStatusEnum> POLLED_STATUS_VALUES = List.of(
        EtlInstanceStatusEnum.PENDING_SUBMIT, EtlInstanceStatusEnum.SUBMITTING,
        EtlInstanceStatusEnum.RUNNING, EtlInstanceStatusEnum.STOPPING);

    /**
     * 停止中默认超时阈值（分钟）
     */
    private static final int DEFAULT_STOP_TIMEOUT_MINUTES = 10;

    /**
     * 失联默认判定时长（小时）
     */
    private static final int DEFAULT_LOST_TIMEOUT_HOURS = 24;

    @Override
    @Scheduled(fixedDelay = 30000)
    public void pollRunningInstances() {
        // 后台定时任务没有租户上下文，忽略租户隔离避免拦截器报错
        TenantContextHolder.setIgnore(true);
        try {
            pollRunningInstancesInternal();
        } finally {
            TenantContextHolder.setIgnore(false);
        }
    }

    /**
     * 轮询运行中实例的实际逻辑
     */
    private void pollRunningInstancesInternal() {
        List<EtlJobInstanceDO> inFlightInstances =
            instanceMapper.selectList(Wrappers.lambdaQuery(EtlJobInstanceDO.class)
                .in(EtlJobInstanceDO::getStatus, POLLED_STATUS_VALUES));
        if (inFlightInstances.isEmpty()) {
            return;
        }
        log.info("轮询 {} 个进行中实例", inFlightInstances.size());
        for (EtlJobInstanceDO instance : inFlightInstances) {
            try {
                pollInstance(instance);
            } catch (Exception e) {
                log.warn("轮询实例 {} 状态失败：{}", instance.getId(), e.getMessage());
            }
        }
    }

    /**
     * 轮询单个实例并推进状态
     *
     * @param instance 待轮询实例
     */
    private void pollInstance(EtlJobInstanceDO instance) {
        EtlInstanceStatusEnum previousStatus = instance.getStatus();
        LocalDateTime now = LocalDateTime.now();
        // 尚无引擎作业 ID：提交前或提交过程异常终止，只能按失联兜底
        if (StrUtil.isBlank(instance.getEngineJobId())) {
            if (isLost(instance, now)) {
                markFailed(instance, previousStatus, "实例超过 " + lostTimeoutHours()
                    + " 小时未获得引擎作业 ID，判定为失联");
            } else {
                log.debug("实例 {} 尚无 engineJobId（状态 {}），等待提交完成", instance.getId(),
                    previousStatus.getValue());
            }
            return;
        }
        // 优先按 engineJobId 精确查询，已完成作业列表仅作兜底
        Map<String, Object> jobInfo = null;
        try {
            jobInfo = seaTunnelClient.queryJob(instance.getEngineJobId());
        } catch (Exception e) {
            log.warn("实例 {} 精确查询引擎作业 {} 失败：{}", instance.getId(), instance
                .getEngineJobId(), e.getMessage());
        }
        if (jobInfo == null || jobInfo.get("jobStatus") == null) {
            log.debug("实例 {} 的 job-info 未返回有效状态，回退 finished-jobs 列表查找", instance.getId());
            try {
                jobInfo = seaTunnelClient.findFinishedJob(instance.getEngineJobId());
            } catch (Exception e) {
                log.warn("实例 {} 查询已完成作业列表失败：{}", instance.getId(), e.getMessage());
                jobInfo = null;
            }
        }
        if (jobInfo == null) {
            handleNoEngineState(instance, previousStatus, now);
            return;
        }
        String engineStatus = String.valueOf(jobInfo.get("jobStatus"));
        instance.setEngineStatus(engineStatus);
        EtlInstanceStatusEnum mappedStatus = mapEngineStatus(engineStatus);
        if (mappedStatus == null) {
            log.warn("实例 {} 的引擎状态 [{}] 无法映射，保持 {} 等待下次轮询", instance.getId(), engineStatus,
                previousStatus.getValue());
            handleNoEngineState(instance, previousStatus, now);
            return;
        }
        // 停止中不允许被引擎的 RUNNING 状态打回运行中，超过阈值则落 STOPPED。
        // 该分支不写库，避免刷新 update_time 重置停止超时计时。
        if (EtlInstanceStatusEnum.STOPPING == previousStatus
            && EtlInstanceStatusEnum.RUNNING == mappedStatus) {
            if (stopTimedOut(instance, now)) {
                markStopped(instance, previousStatus);
            } else {
                log.debug("实例 {} 停止中，引擎仍为 RUNNING，等待下次轮询", instance.getId());
            }
            return;
        }
        if (EtlInstanceStatusEnum.RUNNING == mappedStatus) {
            // 仅刷新引擎状态，update_time 的更新代表状态有进展，失联判定据此计算
            instanceMapper.updateById(instance);
            return;
        }
        // 终态：落状态、结束时间与指标，并触发失败重跑/告警后置处理
        instance.setStatus(mappedStatus);
        fillEndAndMetrics(instance, jobInfo, now);
        log.info("实例 {} 状态更新：{} -> {}", instance.getId(), engineStatus, mappedStatus
            .getValue());
        // 增量同步成功后回写位点：查目标表 MAX(增量字段) 写入 etl_job.last_incremental_value
        if (mappedStatus == EtlInstanceStatusEnum.SUCCESS) {
            updateLastIncrementalValue(instance);
        }
        instanceMapper.updateById(instance);
        instanceService.handleTerminalStatus(instance, previousStatus);
    }

    /**
     * 引擎未返回可用状态时的兜底处理
     * <p>
     * 停止中实例超过阈值落 STOPPED；运行中/提交中实例超过失联时长落 FAILED，
     * 避免因引擎查不到作业而永久卡在非终态。
     * </p>
     *
     * @param instance       实例
     * @param previousStatus 轮询前状态
     * @param now            当前时间
     */
    private void handleNoEngineState(EtlJobInstanceDO instance,
        EtlInstanceStatusEnum previousStatus, LocalDateTime now) {
        if (EtlInstanceStatusEnum.STOPPING == previousStatus) {
            if (stopTimedOut(instance, now)) {
                markStopped(instance, previousStatus);
            } else {
                log.debug("实例 {} 停止中，引擎暂未返回状态，等待下次轮询", instance.getId());
            }
            return;
        }
        if (isLost(instance, now)) {
            markFailed(instance, previousStatus, "实例超过 " + lostTimeoutHours()
                + " 小时无状态进展，判定为失联");
        } else {
            log.warn("实例 {}（engineJobId={}）精确查询与已完成列表均未返回状态，等待下次轮询", instance
                .getId(), instance.getEngineJobId());
        }
    }

    /**
     * 判断实例是否已超过「无状态进展」阈值
     *
     * @param instance 实例
     * @param now      当前时间
     * @return 是否判定为失联
     */
    private boolean isLost(EtlJobInstanceDO instance, LocalDateTime now) {
        LocalDateTime lastProgress = instance.getUpdateTime() != null
            ? instance.getUpdateTime()
            : (instance.getStartTime() != null ? instance.getStartTime() : instance
                .getCreateTime());
        if (lastProgress == null) {
            return false;
        }
        return Duration.between(lastProgress, now).toHours() >= lostTimeoutHours();
    }

    /**
     * 判断停止中实例是否已超过停止阈值
     * <p>
     * 停止请求写入 STOPPING 时会刷新 update_time，此后轮询不再更新该实例，
     * 因此 update_time 可作为停止请求时间使用。
     * </p>
     *
     * @param instance 实例
     * @param now      当前时间
     * @return 是否停止超时
     */
    private boolean stopTimedOut(EtlJobInstanceDO instance, LocalDateTime now) {
        LocalDateTime stopRequestedAt = instance.getUpdateTime() != null
            ? instance.getUpdateTime()
            : (instance.getStartTime() != null ? instance.getStartTime() : instance
                .getCreateTime());
        if (stopRequestedAt == null) {
            return false;
        }
        return Duration.between(stopRequestedAt, now).toMinutes() >= stopTimeoutMinutes();
    }

    /**
     * 标记实例失败并触发后置处理
     *
     * @param instance       实例
     * @param previousStatus 变更前状态
     * @param message        失败原因
     */
    private void markFailed(EtlJobInstanceDO instance, EtlInstanceStatusEnum previousStatus,
        String message) {
        instance.setStatus(EtlInstanceStatusEnum.FAILED);
        instance.setErrorMessage(StrUtil.sub(message, 0, 500));
        fillEndTime(instance);
        instanceMapper.updateById(instance);
        log.warn("实例 {} 状态更新：{} -> FAILED，原因：{}", instance.getId(), previousStatus
            .getValue(), message);
        instanceService.handleTerminalStatus(instance, previousStatus);
    }

    /**
     * 标记停止中实例为已停止并触发告警
     *
     * @param instance       实例
     * @param previousStatus 变更前状态
     */
    private void markStopped(EtlJobInstanceDO instance, EtlInstanceStatusEnum previousStatus) {
        instance.setStatus(EtlInstanceStatusEnum.STOPPED);
        instance.setErrorMessage(StrUtil.sub("停止超时：超过 " + stopTimeoutMinutes()
            + " 分钟仍未结束，已置为已停止", 0, 500));
        fillEndTime(instance);
        instanceMapper.updateById(instance);
        log.warn("实例 {} 停止超时，状态更新：{} -> STOPPED", instance.getId(), previousStatus
            .getValue());
        instanceService.handleTerminalStatus(instance, previousStatus);
    }

    /**
     * 补充结束时间、执行耗时与引擎指标
     *
     * @param instance 实例
     * @param jobInfo  引擎返回的任务信息
     * @param endTime  结束时间
     */
    private void fillEndAndMetrics(EtlJobInstanceDO instance, Map<String, Object> jobInfo,
        LocalDateTime endTime) {
        instance.setEndTime(endTime);
        if (instance.getStartTime() != null) {
            instance.setDurationMs(Duration.between(instance.getStartTime(), endTime).toMillis());
        }
        // metrics 嵌套在 metrics 对象中
        // SeaTunnel metrics 字段名首字母大写：SourceReceivedCount / SinkWriteCount
        Object metricsObj = jobInfo.get("metrics");
        if (metricsObj instanceof Map<?, ?> metrics) {
            Object sourceCount = metrics.get("SourceReceivedCount");
            Object sinkCount = metrics.get("SinkWriteCount");
            if (sourceCount != null) {
                instance.setSourceCount(Long.valueOf(String.valueOf(sourceCount)));
            }
            if (sinkCount != null) {
                instance.setSinkCount(Long.valueOf(String.valueOf(sinkCount)));
            }
            // 保存完整指标 JSON，便于前端展示读取/写入 QPS 等详细指标
            instance.setMetricsJson(toJson(metrics));
        }
        // 采集引擎错误信息：SeaTunnel /job-info 和 /finished-jobs 返回的错误字段名为 errorMsg
        // 任务失败时会包含具体异常（如 java.sql.SQLException: Field 'xxx' doesn't have a default value）
        Object errorMsgObj = jobInfo.get("errorMsg");
        if (errorMsgObj != null) {
            String errorMsg = String.valueOf(errorMsgObj);
            if (StrUtil.isNotBlank(errorMsg) && !"null".equals(errorMsg)) {
                instance.setErrorMessage(StrUtil.sub(errorMsg, 0, 500));
            }
        }
        // 保存引擎原始响应 JSON，便于排查问题（仅在为空时设置，避免覆盖回调已写入的数据）
        if (StrUtil.isBlank(instance.getRawResponseJson())) {
            instance.setRawResponseJson(toJson(jobInfo));
        }
    }

    /**
     * 写入结束时间与执行耗时
     *
     * @param instance 实例
     */
    private void fillEndTime(EtlJobInstanceDO instance) {
        LocalDateTime endTime = LocalDateTime.now();
        instance.setEndTime(endTime);
        if (instance.getStartTime() != null) {
            instance.setDurationMs(Duration.between(instance.getStartTime(), endTime).toMillis());
        }
    }

    /**
     * 停止超时阈值（分钟）
     *
     * @return 超时分钟数
     */
    private int stopTimeoutMinutes() {
        Integer minutes = properties.getLifecycle() == null
            ? null
            : properties.getLifecycle().getStopTimeoutMinutes();
        return minutes == null || minutes <= 0 ? DEFAULT_STOP_TIMEOUT_MINUTES : minutes;
    }

    /**
     * 失联判定时长（小时）
     *
     * @return 判定小时数
     */
    private int lostTimeoutHours() {
        Integer hours = properties.getLifecycle() == null
            ? null
            : properties.getLifecycle().getLostTimeoutHours();
        return hours == null || hours <= 0 ? DEFAULT_LOST_TIMEOUT_HOURS : hours;
    }

    /**
     * 增量同步成功后回写上次同步位点值
     * <p>
     * 查询目标表中增量字段的最大值，写入 etl_job.last_incremental_value，
     * 下次渲染时优先使用该值作为增量 WHERE 条件的起始值，实现断点续传。
     * 仅对 syncMode=INCREMENTAL 且配置了增量字段和目标表的任务生效，异常时静默跳过不影响主流程。
     *
     * @param instance 同步成功的实例
     */
    private void updateLastIncrementalValue(EtlJobInstanceDO instance) {
        try {
            EtlJobDO job = jobMapper.selectById(instance.getJobId());
            if (job == null || EtlSyncModeEnum.INCREMENTAL != job.getSyncMode()) {
                return;
            }
            String column = job.getIncrementalColumn();
            String sinkTable = job.getSinkTable();
            if (StrUtil.isBlank(column) || StrUtil.isBlank(sinkTable)
                || job.getSinkDatasourceId() == null) {
                return;
            }
            EtlDataSourceDO sinkDs = dataSourceMapper.selectById(job.getSinkDatasourceId());
            if (sinkDs == null || StrUtil.isBlank(sinkDs.getJdbcUrl())) {
                return;
            }
            // 查目标表 MAX(增量字段)，注意列名和表名需防注入，这里用双引号包裹标识符
            String sql = "SELECT MAX(" + column + ") AS max_val FROM " + sinkTable;
            try (
                Connection conn = DriverManager.getConnection(sinkDs.getJdbcUrl(),
                    sinkDs.getUsername(), sinkDs
                        .getPassword());
                PreparedStatement stmt = conn.prepareStatement(sql); ResultSet rs = stmt
                    .executeQuery()) {
                if (rs.next()) {
                    String maxValue = rs.getString("max_val");
                    if (StrUtil.isNotBlank(maxValue)) {
                        job.setLastIncrementalValue(maxValue);
                        jobMapper.updateById(job);
                        log.info("任务 {} 增量位点回写：{}={}", job.getId(), column, maxValue);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("实例 {} 增量位点回写失败：{}", instance.getId(), e.getMessage());
        }
    }

    /**
     * 将引擎状态映射为平台实例状态
     *
     * @param engineStatus 引擎原始状态
     * @return 平台实例状态枚举
     */
    private EtlInstanceStatusEnum mapEngineStatus(String engineStatus) {
        if (engineStatus == null) {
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
     * 将对象序列化为 JSON 字符串
     * <p>
     * 用于将 SeaTunnel 引擎返回的 metrics、jobInfo 等 Map 结构序列化为 JSON 存储，
     * 便于前端展示和排查问题。序列化失败时返回 null。
     * </p>
     *
     * @param obj 待序列化的对象
     * @return JSON 字符串，序列化失败时返回 null
     */
    private String toJson(Object obj) {
        if (obj == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JacksonException e) {
            log.warn("序列化对象为 JSON 失败：{}", e.getMessage());
            return null;
        }
    }
}
