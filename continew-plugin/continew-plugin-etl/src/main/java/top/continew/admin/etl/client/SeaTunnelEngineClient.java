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

package top.continew.admin.etl.client;

import cn.hutool.core.map.MapUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import top.continew.admin.etl.config.EtlPluginProperties;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SeaTunnel 引擎客户端
 *
 * <p>
 * 封装 SeaTunnel Engine REST API 的提交、查询、停止和连接器规则查询操作。 统一处理超时与 HTTP 错误，不向上层暴露引擎原始异常。
 * </p>
 *
 * @author continew
 * @since 2026/7/21
 */
@Slf4j
@Component
public class SeaTunnelEngineClient {

    /**
     * 已完成作业列表单页条数
     */
    private static final int FINISHED_JOB_PAGE_SIZE = 200;

    /**
     * 已完成作业列表最大翻页数，限制兜底查询的请求成本
     */
    private static final int FINISHED_JOB_MAX_PAGES = 10;

    private final RestTemplate restTemplate;
    private final EtlPluginProperties properties;

    /**
     * 构造 SeaTunnel 引擎客户端
     *
     * @param restTemplate ETL 专用 RestTemplate
     * @param properties   ETL 插件配置属性
     */
    public SeaTunnelEngineClient(@Qualifier("etlRestTemplate") RestTemplate restTemplate,
        EtlPluginProperties properties) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    /**
     * 提交任务到 SeaTunnel 引擎
     *
     * @param renderedConfigJson 渲染后的配置 JSON
     * @return 引擎任务 ID
     */
    public String submitJob(String renderedConfigJson) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> response = restTemplate.postForObject(buildUrl(properties.getEngine()
            .getSubmitPath()), new HttpEntity<>(renderedConfigJson, headers), Map.class);
        if (response == null) {
            throw new IllegalStateException("SeaTunnel 引擎未返回提交结果");
        }
        Object jobId = response.get("jobId");
        return jobId == null ? null : String.valueOf(jobId);
    }

    /**
     * 查询任务信息
     *
     * @param jobId 引擎任务 ID
     * @return 任务信息
     */
    public Map<String, Object> queryJob(String jobId) {
        return restTemplate.getForObject(buildUrl(properties.getEngine()
            .getJobInfoPath()
            .replace("{jobId}", jobId)), Map.class);
    }

    /**
     * 停止运行中的任务
     *
     * @param jobId 引擎任务 ID
     * @return 引擎响应，调用方据此判断停止是否被引擎接受
     */
    public Map<String, Object> stopJob(String jobId) {
        return restTemplate.postForObject(buildUrl(properties.getEngine().getStopPath()), MapUtil
            .of("jobId", jobId), Map.class);
    }

    /**
     * 查询连接器规则
     *
     * @param pluginType 连接器类型
     * @param pluginName 连接器名称
     * @return 连接器规则
     */
    public Map<String, Object> queryOptionRules(String pluginType, String pluginName) {
        String url =
            UriComponentsBuilder
                .fromUriString(buildUrl(properties.getEngine().getOptionRulesPath()))
                .queryParam("type", pluginType)
                .queryParam("plugin", pluginName)
                .build()
                .toUriString();
        return restTemplate.getForObject(url, Map.class);
    }

    /**
     * 查询运行中的作业列表
     *
     * @param page 页码
     * @param size 每页条数
     * @return 运行中作业列表
     */
    public Map<String, Object> listRunningJobs(Integer page, Integer size) {
        String url = UriComponentsBuilder.fromUriString(buildUrl("/running-jobs"))
            .queryParam("page", page)
            .queryParam("rows", size)
            .build()
            .toUriString();
        return restTemplate.getForObject(url, Map.class);
    }

    /**
     * 查询已结束的作业列表
     *
     * @param state 作业状态
     * @param page  页码
     * @param size  每页条数
     * @return 已结束作业列表
     */
    public Map<String, Object> listFinishedJobs(String state, Integer page, Integer size) {
        String url = UriComponentsBuilder.fromUriString(buildUrl("/finished-jobs/" + state))
            .queryParam("page", page)
            .queryParam("rows", size)
            .build()
            .toUriString();
        return restTemplate.getForObject(url, Map.class);
    }

    /**
     * 从已完成作业列表中查找指定任务
     * <p>
     * 当 /job-info/{jobId} 返回空对象时（任务已不在运行列表），依次查询 FINISHED、FAILED、CANCELED
     * 三种终态的已完成作业列表，查找匹配的 jobId。列表按页遍历，避免只查首页导致较早完成的作业永远找不到。
     *
     * @param jobId 引擎任务 ID
     * @return 任务信息（包含 jobStatus 和 metrics），未找到时返回 null
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> findFinishedJob(String jobId) {
        String[] terminalStates = {"FINISHED", "FAILED", "CANCELED"};
        for (String state : terminalStates) {
            for (int page = 1; page <= FINISHED_JOB_MAX_PAGES; page++) {
                Map<String, Object> result;
                try {
                    result = listFinishedJobs(state, page, FINISHED_JOB_PAGE_SIZE);
                } catch (Exception e) {
                    log.warn("查询已完成作业列表 {} 第 {} 页失败：{}", state, page, e.getMessage());
                    break;
                }
                if (result == null) {
                    break;
                }
                // SeaTunnel /finished-jobs/{state} 返回 {"data":[...],"total":N}
                Object finishedJobsObj = result.get("data");
                if (!(finishedJobsObj instanceof List<?> finishedJobs) || finishedJobs.isEmpty()) {
                    break;
                }
                for (Object job : finishedJobs) {
                    if (job instanceof Map<?, ?> jobMap) {
                        Object finishedJobId = jobMap.get("jobId");
                        if (finishedJobId != null && String.valueOf(finishedJobId).equals(jobId)) {
                            return (Map<String, Object>) job;
                        }
                    }
                }
                // 本页未命中：不足一页或已翻完 total 时结束该状态的遍历
                if (finishedJobs.size() < FINISHED_JOB_PAGE_SIZE
                    || page * FINISHED_JOB_PAGE_SIZE >= parseTotal(result.get("total"))) {
                    break;
                }
            }
        }
        log.warn("已完成作业列表（FINISHED/FAILED/CANCELED）中未找到 engineJobId={}，可能已超出保留范围", jobId);
        return null;
    }

    /**
     * 解析分页总数
     *
     * @param total 引擎返回的 total 字段
     * @return 总数，无法解析时返回 0
     */
    private long parseTotal(Object total) {
        if (total == null) {
            return 0L;
        }
        try {
            return Long.parseLong(String.valueOf(total));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /**
     * 检查 SeaTunnel 引擎是否可达
     * <p>
     * 向 /running-jobs?page=1&amp;rows=0 发送轻量 GET 请求测试连通性，捕获所有异常并返回 reachable=false。
     * </p>
     *
     * @return 引擎连通性结果，包含 engineUrl、reachable、message、timestamp 字段
     */
    public Map<String, Object> checkEngineHealth() {
        String baseUrl = properties.getEngine().getBaseUrl();
        String healthUrl = buildUrl("/running-jobs") + "?page=1&rows=0";
        try {
            restTemplate.getForObject(healthUrl, String.class);
            Map<String, Object> result = new HashMap<>();
            result.put("engineUrl", baseUrl);
            result.put("reachable", true);
            result.put("message", "引擎连接正常");
            result.put("timestamp", LocalDateTime.now().toString());
            return result;
        } catch (Exception e) {
            String errorMsg =
                e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            if (errorMsg.length() > 200) {
                errorMsg = errorMsg.substring(0, 200);
            }
            Map<String, Object> result = new HashMap<>();
            result.put("engineUrl", baseUrl);
            result.put("reachable", false);
            result.put("message", "连接失败：" + errorMsg);
            result.put("timestamp", LocalDateTime.now().toString());
            return result;
        }
    }

    /**
     * 构建完整请求地址
     *
     * @param path 引擎路径
     * @return 完整地址
     */
    private String buildUrl(String path) {
        return properties.getEngine().getBaseUrl() + path;
    }
}
