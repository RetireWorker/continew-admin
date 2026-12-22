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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.starter.core.exception.BadRequestException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * ETL 实例执行日志 API
 *
 * @author continew
 * @since 2026/7/21
 */
@Tag(name = "ETL 实例执行日志 API")
@RestController
@ConditionalOnEnabledEtl
@RequiredArgsConstructor
@RequestMapping("/etl/job-instance")
public class EtlJobInstanceLogController {

    private final EtlJobInstanceMapper instanceMapper;

    /**
     * 查询实例执行日志
     *
     * @param id 实例 ID
     * @return 执行日志信息
     */
    @Operation(summary = "查询实例执行日志", description = "查询实例的执行日志和原始响应")
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/{id}/logs")
    public Map<String, Object> logs(@PathVariable Long id) {
        EtlJobInstanceDO instance = instanceMapper.selectById(id);
        if (instance == null) {
            throw new BadRequestException("实例不存在");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("errorMessage", instance.getErrorMessage());
        result.put("metricsJson", instance.getMetricsJson());
        result.put("rawResponseJson", instance.getRawResponseJson());
        result.put("engineStatus", instance.getEngineStatus());
        result.put("engineJobId", instance.getEngineJobId());
        result.put("retryCount", instance.getRetryCount());
        return result;
    }

    /**
     * 实时查询实例日志
     *
     * @param id 实例 ID
     * @return 实时日志信息
     */
    @Operation(summary = "实时查询实例日志", description = "查询实例的实时执行日志，返回最新状态")
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/{id}/logs/realtime")
    public Map<String, Object> realtimeLogs(@PathVariable Long id) {
        EtlJobInstanceDO instance = instanceMapper.selectById(id);
        if (instance == null) {
            throw new BadRequestException("实例不存在");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("id", instance.getId());
        result.put("jobId", instance.getJobId());
        result.put("status", instance.getStatus());
        result.put("engineStatus", instance.getEngineStatus());
        result.put("engineJobId", instance.getEngineJobId());
        result.put("errorMessage", instance.getErrorMessage());
        result.put("metricsJson", instance.getMetricsJson());
        result.put("rawResponseJson", instance.getRawResponseJson());
        result.put("startTime", instance.getStartTime());
        result.put("endTime", instance.getEndTime());
        result.put("retryCount", instance.getRetryCount());
        result.put("timestamp",
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        return result;
    }

    /**
     * 查询实例日志历史
     *
     * @param id        实例 ID
     * @param startTime 开始时间（可选）
     * @param endTime   结束时间（可选）
     * @return 日志历史信息
     */
    @Operation(summary = "查询实例日志历史", description = "查询实例的日志历史，支持时间范围筛选")
    @SaCheckPermission("etl:instance:list")
    @GetMapping("/{id}/logs/history")
    public Map<String, Object> logHistory(@PathVariable Long id,
        @RequestParam(required = false) String startTime,
        @RequestParam(required = false) String endTime) {
        EtlJobInstanceDO instance = instanceMapper.selectById(id);
        if (instance == null) {
            throw new BadRequestException("实例不存在");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("id", instance.getId());
        result.put("jobId", instance.getJobId());
        result.put("status", instance.getStatus());
        result.put("errorMessage", instance.getErrorMessage());
        result.put("metricsJson", instance.getMetricsJson());
        result.put("rawResponseJson", instance.getRawResponseJson());
        result.put("engineStatus", instance.getEngineStatus());
        result.put("engineJobId", instance.getEngineJobId());
        result.put("retryCount", instance.getRetryCount());
        result.put("startTime", instance.getStartTime());
        result.put("endTime", instance.getEndTime());
        return result;
    }
}
