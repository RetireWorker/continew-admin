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

package top.continew.admin.etl.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * ETL 同步统计 API
 *
 * @author continew
 * @since 2026/7/21
 */
@Tag(name = "ETL 同步统计 API")
@RestController
@ConditionalOnEnabledEtl
@RequiredArgsConstructor
@RequestMapping("/etl/statistics")
public class EtlStatisticsController {

    private final EtlJobInstanceMapper instanceMapper;
    private final SeaTunnelEngineClient seaTunnelEngineClient;

    /**
     * 总览统计
     *
     * @return 总览统计数据
     */
    @Operation(summary = "总览统计", description = "查询同步总览统计数据")
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/overview")
    public Map<String, Object> overview() {
        Map<String, Object> result = new HashMap<>();
        LocalDateTime todayStart = LocalDateTime.now().toLocalDate().atStartOfDay();

        Long total = instanceMapper.selectCount(Wrappers.lambdaQuery(EtlJobInstanceDO.class));
        Long todayCount = instanceMapper.selectCount(Wrappers.lambdaQuery(EtlJobInstanceDO.class)
            .ge(EtlJobInstanceDO::getCreateTime, todayStart));
        Long successCount = instanceMapper.selectCount(Wrappers.lambdaQuery(EtlJobInstanceDO.class)
            .eq(EtlJobInstanceDO::getStatus, EtlInstanceStatusEnum.SUCCESS));
        Long failedCount = instanceMapper.selectCount(Wrappers.lambdaQuery(EtlJobInstanceDO.class)
            .eq(EtlJobInstanceDO::getStatus, EtlInstanceStatusEnum.FAILED));
        Long runningCount = instanceMapper.selectCount(Wrappers.lambdaQuery(EtlJobInstanceDO.class)
            .eq(EtlJobInstanceDO::getStatus, EtlInstanceStatusEnum.RUNNING));

        result.put("total", total);
        result.put("todayCount", todayCount);
        result.put("successCount", successCount);
        result.put("failedCount", failedCount);
        result.put("runningCount", runningCount);
        result.put("successRate", total > 0 ? Math.round(successCount * 100.0 / total) : 0);
        return result;
    }

    /**
     * 按任务统计
     *
     * @param jobId 任务 ID
     * @return 任务统计数据
     */
    @Operation(summary = "按任务统计", description = "查询指定任务的统计数据")
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/job/{jobId}")
    public Map<String, Object> jobStatistics(@PathVariable Long jobId) {
        Map<String, Object> result = new HashMap<>();
        List<EtlJobInstanceDO> instances =
            instanceMapper.selectList(Wrappers.lambdaQuery(EtlJobInstanceDO.class)
                .eq(EtlJobInstanceDO::getJobId, jobId)
                .orderByDesc(EtlJobInstanceDO::getCreateTime)
                .last("LIMIT 100"));

        long total = instances.size();
        long success =
            instances.stream().filter(i -> EtlInstanceStatusEnum.SUCCESS == i.getStatus()).count();
        long failed =
            instances.stream().filter(i -> EtlInstanceStatusEnum.FAILED == i.getStatus()).count();
        long totalSource = instances.stream()
            .filter(i -> i.getSourceCount() != null)
            .mapToLong(EtlJobInstanceDO::getSourceCount)
            .sum();
        long totalSink = instances.stream()
            .filter(i -> i.getSinkCount() != null)
            .mapToLong(EtlJobInstanceDO::getSinkCount)
            .sum();

        result.put("total", total);
        result.put("success", success);
        result.put("failed", failed);
        result.put("totalSource", totalSource);
        result.put("totalSink", totalSink);
        result.put("successRate", total > 0 ? Math.round(success * 100.0 / total) : 0);
        return result;
    }

    /**
     * 趋势统计
     *
     * @return 最近 7 天同步趋势
     */
    @Operation(summary = "趋势统计", description = "查询最近7天的同步趋势")
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/trend")
    public List<Map<String, Object>> trend() {
        LocalDateTime weekStart = LocalDateTime.now().minusDays(7);
        List<EtlJobInstanceDO> instances =
            instanceMapper.selectList(Wrappers.lambdaQuery(EtlJobInstanceDO.class)
                .ge(EtlJobInstanceDO::getCreateTime, weekStart)
                .orderByAsc(EtlJobInstanceDO::getCreateTime));

        Map<String, Map<String, Object>> dailyStats = new TreeMap<>();
        for (EtlJobInstanceDO inst : instances) {
            String day = inst.getCreateTime().toLocalDate().toString();
            dailyStats.computeIfAbsent(day, k -> {
                Map<String, Object> m = new HashMap<>();
                m.put("date", k);
                m.put("total", 0);
                m.put("success", 0);
                m.put("failed", 0);
                m.put("sourceCount", 0L);
                m.put("sinkCount", 0L);
                return m;
            });
            Map<String, Object> dayStat = dailyStats.get(day);
            dayStat.put("total", (int) dayStat.get("total") + 1);
            if (EtlInstanceStatusEnum.SUCCESS == inst.getStatus()) {
                dayStat.put("success", (int) dayStat.get("success") + 1);
            }
            if (EtlInstanceStatusEnum.FAILED == inst.getStatus()) {
                dayStat.put("failed", (int) dayStat.get("failed") + 1);
            }
            if (inst.getSourceCount() != null) {
                dayStat.put("sourceCount",
                    (Long) dayStat.get("sourceCount") + inst.getSourceCount());
            }
            if (inst.getSinkCount() != null) {
                dayStat.put("sinkCount", (Long) dayStat.get("sinkCount") + inst.getSinkCount());
            }
        }
        return new ArrayList<>(dailyStats.values());
    }

    /**
     * SeaTunnel 引擎状态监控
     *
     * @return 引擎连通性、运行中作业数、已完成作业数、失败作业数
     */
    @Operation(summary = "引擎状态监控", description = "查询 SeaTunnel 引擎连通性与作业统计")
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/engine")
    public Map<String, Object> engineOverview() {
        Map<String, Object> result = new HashMap<>();
        // 引擎连通性检查
        Map<String, Object> health = seaTunnelEngineClient.checkEngineHealth();
        result.putAll(health);
        // 如果引擎可达，查询作业统计
        if (Boolean.TRUE.equals(health.get("reachable"))) {
            try {
                Map<String, Object> runningJobs = seaTunnelEngineClient.listRunningJobs(1, 1);
                if (runningJobs != null) {
                    Object runningTotal = runningJobs.get("total");
                    result.put("runningCount", runningTotal != null ? runningTotal : 0);
                }
            } catch (Exception e) {
                result.put("runningCount", 0);
            }
            try {
                Map<String, Object> finishedJobs =
                    seaTunnelEngineClient.listFinishedJobs("FINISHED", 1, 1);
                if (finishedJobs != null) {
                    Object finishedTotal = finishedJobs.get("total");
                    result.put("finishedCount", finishedTotal != null ? finishedTotal : 0);
                }
            } catch (Exception e) {
                result.put("finishedCount", 0);
            }
            try {
                Map<String, Object> failedJobs =
                    seaTunnelEngineClient.listFinishedJobs("FAILED", 1, 1);
                if (failedJobs != null) {
                    Object failedTotal = failedJobs.get("total");
                    result.put("failedCount", failedTotal != null ? failedTotal : 0);
                }
            } catch (Exception e) {
                result.put("failedCount", 0);
            }
        } else {
            result.put("runningCount", 0);
            result.put("finishedCount", 0);
            result.put("failedCount", 0);
        }
        return result;
    }
}
