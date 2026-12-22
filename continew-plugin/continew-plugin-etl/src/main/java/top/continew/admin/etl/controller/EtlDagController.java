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
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.model.entity.EtlJobDO;
import top.continew.admin.etl.model.resp.DagValidationResult;
import top.continew.admin.etl.service.DagConfigRenderService;
import top.continew.admin.etl.util.EtlSecretUtils;
import top.continew.starter.core.exception.BadRequestException;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DAG 画布配置 API
 *
 * <p>
 * 提供拖拽式 DAG 编辑器的后端接口：配置预览渲染、画布校验、插件列表查询。
 * 与 {@link EtlJobController}（向导模式任务管理）独立共存。
 * </p>
 *
 * @author continew
 * @since 2026/7/28
 */
@Tag(name = "ETL DAG 画布配置 API")
@RestController
@ConditionalOnEnabledEtl
@RequiredArgsConstructor
@RequestMapping("/etl/dag")
public class EtlDagController {

    private final DagConfigRenderService dagConfigRenderService;
    private final EtlJobMapper etlJobMapper;
    private final EtlDataSourceMapper etlDataSourceMapper;

    /**
     * 预览渲染 DAG 配置
     *
     * <p>
     * 根据 jobId 查出任务编码，结合前端传入的 dagJson，
     * 渲染为 SeaTunnel 配置 JSON。SOURCE/SINK 节点会查数据源填充连接信息。
     * </p>
     *
     * @param req 预览请求（jobId + dagJson）
     * @return 渲染结果（renderedConfig + errors + warnings）
     */
    @Operation(summary = "预览渲染 DAG 配置", description = "将 DAG 画布 JSON 渲染为 SeaTunnel 配置 JSON（不保存）")
    @SaCheckPermission("etl:job:list")
    @PostMapping("/preview")
    public Map<String, Object> preview(@RequestBody DagPreviewReq req) {
        if (req.getDagJson() == null || req.getDagJson().isBlank()) {
            throw new BadRequestException("DAG 画布 JSON 不能为空");
        }
        // 先校验
        DagValidationResult validationResult = dagConfigRenderService.validate(req.getDagJson());

        // 查任务信息获取 jobCode
        String jobCode = "dag_preview";
        Long jobId = 0L;
        if (req.getJobId() != null && req.getJobId() > 0) {
            EtlJobDO job = etlJobMapper.selectById(req.getJobId());
            if (job != null) {
                jobCode = job.getJobCode();
                jobId = job.getId();
            }
        }

        // 构建 placeholders（DAG 模式下节点数据源连接信息直接填值，
        // placeholders 主要用于全局通用占位符，此处传空 Map）
        Map<String, String> placeholders = new HashMap<>();

        // 渲染配置
        String renderedConfig = null;
        List<String> errors = new ArrayList<>(validationResult.getErrors());
        if (validationResult.isValid()) {
            try {
                renderedConfig = dagConfigRenderService.render(jobCode, jobId, 0, req.getDagJson(),
                    placeholders);
            } catch (Exception e) {
                errors.add("渲染失败: " + e.getMessage());
            }
        }

        Map<String, Object> result = new HashMap<>();
        // 预览返回前脱敏：前端不应看到数据源明文密码
        result.put("renderedConfig", EtlSecretUtils.mask(renderedConfig));
        result.put("errors", errors);
        result.put("warnings", validationResult.getWarnings());
        return result;
    }

    /**
     * 校验 DAG 画布 JSON
     *
     * @param req 校验请求（包含 dagJson）
     * @return 校验结果
     */
    @Operation(summary = "校验 DAG 画布", description = "校验 DAG 画布 JSON 是否合法（环检测、必填项等）")
    @SaCheckPermission("etl:job:list")
    @PostMapping("/validate")
    public DagValidationResult validate(@RequestBody DagValidateReq req) {
        return dagConfigRenderService.validate(req.getDagJson());
    }

    /**
     * 查询 DAG 可用插件列表
     *
     * <p>
     * 返回按 SOURCE/TRANSFORM/SINK 分类的插件列表，与前端 PLUGIN_REGISTRY 对应。
     * 硬编码插件列表，包含 SeaTunnel 常用连接器。
     * </p>
     *
     * @param kind 插件类型过滤（SOURCE/TRANSFORM/SINK），为空时返回全部
     * @return 插件列表，key 为类型（SOURCE/TRANSFORM/SINK），value 为该类型下的插件列表
     */
    @Operation(summary = "查询 DAG 插件列表", description = "返回按类型分类的 SeaTunnel 插件列表")
    @SaCheckPermission("etl:job:list")
    @GetMapping("/plugins")
    public Map<String, List<PluginInfo>> listPlugins(@RequestParam(required = false) String kind) {
        Map<String, List<PluginInfo>> allPlugins = new HashMap<>();
        allPlugins.put("SOURCE", buildSourcePlugins());
        allPlugins.put("TRANSFORM", buildTransformPlugins());
        allPlugins.put("SINK", buildSinkPlugins());

        if (kind != null && !kind.isBlank()) {
            Map<String, List<PluginInfo>> filtered = new HashMap<>();
            String upperKind = kind.toUpperCase();
            if (allPlugins.containsKey(upperKind)) {
                filtered.put(upperKind, allPlugins.get(upperKind));
            }
            return filtered;
        }
        return allPlugins;
    }

    /**
     * 构建 SOURCE 插件列表
     *
     * @return SOURCE 插件列表
     */
    private List<PluginInfo> buildSourcePlugins() {
        List<PluginInfo> plugins = new ArrayList<>();
        plugins.add(new PluginInfo("Jdbc", "JDBC 数据库", "SOURCE", true));
        plugins.add(new PluginInfo("MySQL-CDC", "MySQL CDC（实时变更捕获）", "SOURCE", true));
        plugins.add(new PluginInfo("Postgres-CDC", "PostgreSQL CDC", "SOURCE", true));
        plugins.add(new PluginInfo("Oracle-CDC", "Oracle CDC", "SOURCE", true));
        plugins.add(new PluginInfo("SQLServer-CDC", "SQLServer CDC", "SOURCE", true));
        plugins.add(new PluginInfo("MongoDB-CDC", "MongoDB CDC", "SOURCE", true));
        plugins.add(new PluginInfo("Kafka", "Kafka 消息队列", "SOURCE", false));
        plugins.add(new PluginInfo("Pulsar", "Pulsar 消息队列", "SOURCE", false));
        plugins.add(new PluginInfo("MongoDB", "MongoDB 数据库", "SOURCE", false));
        plugins.add(new PluginInfo("Redis", "Redis 缓存", "SOURCE", false));
        plugins.add(new PluginInfo("Elasticsearch", "Elasticsearch 搜索引擎", "SOURCE", false));
        plugins.add(new PluginInfo("Hdfs", "HDFS 文件系统", "SOURCE", false));
        plugins.add(new PluginInfo("S3", "Amazon S3 对象存储", "SOURCE", false));
        plugins.add(new PluginInfo("File", "本地文件", "SOURCE", false));
        return plugins;
    }

    /**
     * 构建 TRANSFORM 插件列表
     *
     * @return TRANSFORM 插件列表
     */
    private List<PluginInfo> buildTransformPlugins() {
        List<PluginInfo> plugins = new ArrayList<>();
        plugins.add(new PluginInfo("FieldMapper", "字段映射（重命名/筛选/重排）", "TRANSFORM", false));
        plugins.add(new PluginInfo("Filter", "行级过滤（RowKind）", "TRANSFORM", false));
        plugins.add(new PluginInfo("Sql", "SQL 转换（完整 SELECT）", "TRANSFORM", false));
        plugins.add(new PluginInfo("Replace", "字段值替换", "TRANSFORM", false));
        plugins.add(new PluginInfo("LLM", "LLM 大模型转换", "TRANSFORM", false));
        plugins.add(new PluginInfo("JsonPath", "JSONPath 提取", "TRANSFORM", false));
        plugins.add(new PluginInfo("Copy", "字段复制", "TRANSFORM", false));
        return plugins;
    }

    /**
     * 构建 SINK 插件列表
     *
     * @return SINK 插件列表
     */
    private List<PluginInfo> buildSinkPlugins() {
        List<PluginInfo> plugins = new ArrayList<>();
        plugins.add(new PluginInfo("Jdbc", "JDBC 数据库", "SINK", true));
        plugins.add(new PluginInfo("Kafka", "Kafka 消息队列", "SINK", false));
        plugins.add(new PluginInfo("Pulsar", "Pulsar 消息队列", "SINK", false));
        plugins.add(new PluginInfo("MongoDB", "MongoDB 数据库", "SINK", false));
        plugins.add(new PluginInfo("Redis", "Redis 缓存", "SINK", false));
        plugins.add(new PluginInfo("Elasticsearch", "Elasticsearch 搜索引擎", "SINK", false));
        plugins.add(new PluginInfo("Hdfs", "HDFS 文件系统", "SINK", false));
        plugins.add(new PluginInfo("S3", "Amazon S3 对象存储", "SINK", false));
        plugins.add(new PluginInfo("File", "本地文件", "SINK", false));
        plugins.add(new PluginInfo("Console", "控制台输出（调试用）", "SINK", false));
        plugins.add(new PluginInfo("Clickhouse", "ClickHouse 列式数据库", "SINK", false));
        plugins.add(new PluginInfo("Hudi", "Apache Hudi 数据湖", "SINK", false));
        plugins.add(new PluginInfo("Iceberg", "Apache Iceberg 数据湖", "SINK", false));
        return plugins;
    }

    /**
     * DAG 预览请求参数
     */
    @Data
    public static class DagPreviewReq implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 任务 ID（用于查任务编码，可为空）
         */
        private Long jobId;

        /**
         * DAG 画布 JSON
         */
        private String dagJson;
    }

    /**
     * DAG 校验请求参数
     */
    @Data
    public static class DagValidateReq implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * DAG 画布 JSON
         */
        private String dagJson;
    }

    /**
     * 插件信息
     */
    @Data
    public static class PluginInfo implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 插件名（SeaTunnel plugin_name）
         */
        private final String name;

        /**
         * 插件显示名称
         */
        private final String label;

        /**
         * 插件类型：SOURCE/TRANSFORM/SINK
         */
        private final String kind;

        /**
         * 是否需要关联数据源
         */
        private final boolean needsDatasource;

        /**
         * 构造函数
         *
         * @param name            插件名
         * @param label           显示名称
         * @param kind            类型
         * @param needsDatasource 是否需要数据源
         */
        public PluginInfo(String name, String label, String kind, boolean needsDatasource) {
            this.name = name;
            this.label = label;
            this.kind = kind;
            this.needsDatasource = needsDatasource;
        }
    }
}
