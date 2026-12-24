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
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.enums.EtlSyncModeEnum;
import top.continew.admin.etl.enums.EtlWriteModeEnum;
import top.continew.admin.etl.service.SeaTunnelConfigRenderService;
import top.continew.admin.etl.util.EtlConnectorUtils;
import top.continew.starter.core.exception.BadRequestException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SeaTunnel 配置渲染服务实现
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SeaTunnelConfigRenderServiceImpl implements SeaTunnelConfigRenderService {

    /**
     * 未替换占位符匹配正则（形如 ${sourceHost}）
     */
    private static final Pattern PLACEHOLDER_PATTERN =
        Pattern.compile("\\$\\{([A-Za-z0-9_.\\-]+)}");

    private final ObjectMapper objectMapper;

    /**
     * ETL 插件配置（用于获取 CDC server-id 自动分配起始值）
     */
    private final EtlPluginProperties etlPluginProperties;

    /**
     * CDC 数据源公共字段集合
     * <p>
     * 这些字段由 placeholders 从数据源表自动填充（模板中已带 ${sourceHost} 等占位符），
     * 不应从 incrementalConfigJson 合并到 source 节点，避免空值覆盖占位符导致连接信息丢失。
     * </p>
     */
    private static final java.util.Set<String> CDC_DATASOURCE_FIELDS = java.util.Set
        .of("hostname", "port", "username", "password", "database-name", "database-names", "url",
            "driver", "host", "schema-name", "schema");

    /**
     * 将平台任务配置补齐为可审计的引擎提交体
     *
     * @param jobCode               任务编码
     * @param jobId                 任务 ID
     * @param versionNo             版本号
     * @param jobConfigJson         平台结构化配置 JSON
     * @param incrementalConfigJson 增量配置 JSON（可为空）
     * @return 渲染后的 JSON
     */
    @Override
    public String render(String jobCode,
        Long jobId,
        Integer versionNo,
        String jobConfigJson,
        String incrementalConfigJson) {
        try {
            ObjectNode root = (ObjectNode) objectMapper.readTree(jobConfigJson);
            ObjectNode envNode = root.withObject("env");
            envNode.put("job.name", jobCode);
            ObjectNode metaNode = root.withObject("_continew");
            metaNode.put("jobId", jobId);
            metaNode.put("versionNo", versionNo);
            //注入增量配置到 source 节点（SeaTunnel JDBC source 支持 sql / query 增量条件）
            if (incrementalConfigJson != null && !incrementalConfigJson.isBlank()) {
                ObjectNode incrementalNode =
                    (ObjectNode) objectMapper.readTree(incrementalConfigJson);
                metaNode.set("incremental", incrementalNode);
                //如果有 source 数组，给第一个 source 注入增量参数
                if (root.has("source") && root.get("source").isArray()
                    && !root.get("source").isEmpty()) {
                    ObjectNode firstSource = (ObjectNode) root.get("source").get(0);
                    String mode =
                        incrementalNode.has("mode") ? incrementalNode.get("mode").asText() : "";
                    switch (mode) {
                        case "TIMESTAMP" -> {
                            firstSource.put("result_table_name", jobCode + "_source");
                            String column = incrementalNode.path("columnName").asText("");
                            String startVal = incrementalNode.path("startValue").asText("");
                            if (!column.isEmpty()) {
                                firstSource
                                    .put("query", "SELECT * FROM ${sourceTable} WHERE " + column
                                        + " >= '" + startVal + "'");
                            }
                        }
                        case "AUTO_INCREMENT" -> {
                            String column = incrementalNode.path("columnName").asText("");
                            String startVal = incrementalNode.path("startValue").asText("");
                            if (!column.isEmpty()) {
                                firstSource
                                    .put("query", "SELECT * FROM ${sourceTable} WHERE " + column
                                        + " > " + startVal);
                            }
                        }
                        case "CDC" -> {
                            // CDC 模式：将 source 节点从 JDBC 切换为 CDC 连接器
                            // SeaTunnel CDC connector 使用 hostname/port/username/password 而非 url/driver
                            // 移除 JDBC 特有字段，避免无效参数混入
                            firstSource.remove("url");
                            firstSource.remove("driver");
                            firstSource.remove("query");
                            firstSource.remove("plugin_output");
                            // 清理 JDBC source 专属参数，MySQL-CDC 插件不支持这些选项，避免 Unknown option 报错
                            firstSource.remove("fetchSize");
                            firstSource.remove("retryTimes");
                            firstSource.remove("retryInterval");
                            // 根据 sourceDbType 推断 CDC 连接器名称
                            String cdcPluginName = "MySQL-CDC"; // 默认 MySQL-CDC
                            firstSource.put("plugin_name", cdcPluginName);
                            firstSource.put("plugin_output", jobCode + "_source");
                            // CDC 模式必须 STREAMING
                            root.withObject("env").put("job.mode", "STREAMING");
                            // 将增量配置中的连接器参数合并到 source 节点
                            // 注意：数据源公共字段（hostname/port/username/password/database-names/table-names 等）
                            // 由 placeholders 从数据源表填充（模板中已带 ${sourceHost} 等占位符），
                            // 此处跳过这些字段，避免空值覆盖占位符导致最终连接信息丢失
                            for (String key : incrementalNode.propertyNames()) {
                                // 跳过 mode/_meta 控制字段
                                if ("mode".equals(key) || "_meta".equals(key)) {
                                    continue;
                                }
                                // 跳过数据源公共字段（由 placeholders 从数据源填充）
                                if (CDC_DATASOURCE_FIELDS.contains(key)) {
                                    continue;
                                }
                                JsonNode value = incrementalNode.get(key);
                                // 跳过空字符串值，避免覆盖模板中的有效占位符或默认值
                                if (value.isTextual() && value.asText().isEmpty()) {
                                    continue;
                                }
                                if (value.isTextual() || value.isNumber() || value.isBoolean()) {
                                    firstSource.put(key, value.asText());
                                } else if (value.isArray()) {
                                    firstSource.set(key, value);
                                }
                            }
                            // 如果没有显式设置 database-names/table-names/server-id，用占位符值补充
                            if (!firstSource.has("database-names")) {
                                firstSource.putArray("database-names").add("${sourceDatabase}");
                            }
                            if (!firstSource.has("table-names")) {
                                firstSource.putArray("table-names")
                                    .add("${sourceDatabase}.${sourceTable}");
                            }
                            if (!firstSource.has("server-id")) {
                                // 未显式配置时使用插件配置的起始值，避免多任务并行时 server-id 冲突
                                firstSource.put("server-id",
                                    etlPluginProperties.getCdc().getServerIdStart());
                            }
                            // CDC 同表名同步：从 table-names 提取表名赋给 sink
                            // table-names 格式为 database.table，取最后一段作为 sink 表名
                            if (root.has("sink") && root.get("sink").isArray()
                                && !root.get("sink").isEmpty()) {
                                ObjectNode firstSink = (ObjectNode) root.get("sink").get(0);
                                JsonNode tableNames = firstSource.get("table-names");
                                if (tableNames != null && tableNames.isArray()
                                    && !tableNames.isEmpty()) {
                                    String fullTableName = tableNames.get(0).asText("");
                                    String sinkTableName = fullTableName.contains(".")
                                        ? fullTableName
                                            .substring(fullTableName.lastIndexOf(".") + 1)
                                        : fullTableName;
                                    firstSink.put("table", sinkTableName);
                                }
                            }
                        }
                        default -> {
                            /* FULL 全量，不注入增量条件 */ }
                    }
                }
            }
            return objectMapper.writeValueAsString(root);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("任务配置 JSON 无法解析", e);
        }
    }

    /**
     * 将平台任务配置补齐为可审计的引擎提交体（无增量配置的重载）
     *
     * @param jobCode       任务编码
     * @param jobId         任务 ID
     * @param versionNo     版本号
     * @param jobConfigJson 平台结构化配置 JSON
     * @return 渲染后的 JSON
     */
    @Override
    public String render(String jobCode, Long jobId, Integer versionNo, String jobConfigJson) {
        return render(jobCode, jobId, versionNo, jobConfigJson, null);
    }

    /**
     * 将平台任务配置补齐为可审计的引擎提交体（含字段映射的重载）
     *
     * @param jobCode               任务编码
     * @param jobId                 任务 ID
     * @param versionNo             版本号
     * @param jobConfigJson         平台结构化配置 JSON
     * @param incrementalConfigJson 增量配置 JSON（可为空）
     * @param fieldMappingJson      字段映射配置 JSON（可为空）
     * @return 渲染后的 JSON
     */
    @Override
    public String render(String jobCode,
        Long jobId,
        Integer versionNo,
        String jobConfigJson,
        String incrementalConfigJson,
        String fieldMappingJson) {
        // 先走增量配置注入逻辑
        String rendered = render(jobCode, jobId, versionNo, jobConfigJson, incrementalConfigJson);
        // 再注入字段映射 transform 节点
        if (fieldMappingJson != null && !fieldMappingJson.isBlank()) {
            try {
                ObjectNode root = (ObjectNode) objectMapper.readTree(rendered);
                injectFieldMapping(root, fieldMappingJson);
                rendered = objectMapper.writeValueAsString(root);
            } catch (JacksonException e) {
                throw new IllegalArgumentException("字段映射配置 JSON 无法解析", e);
            }
        }
        return rendered;
    }

    /**
     * 根据同步模式、占位符映射渲染 SeaTunnel 配置（完整版）
     * <p>
     * 实现步骤：
     * <ol>
     * <li>调用含字段映射的 render 方法完成基础渲染（env、_continew、增量注入、字段映射）</li>
     * <li>根据 syncType/syncMode 调整 source/sink 节点的 table/query 配置</li>
     * <li>syncMode=FULL/CUSTOM_SQL 时给 sink 节点设置 data_save_mode（默认 DROP_DATA 清空目标表）</li>
     * <li>syncType=MULTI_TABLE 时将 multiTableMappingJson 展开为多组 source/sink 配置</li>
     * <li>用 placeholders Map 替换最终 JSON 字符串中的所有 ${key} 占位符</li>
     * </ol>
     *
     * @param jobCode               任务编码
     * @param jobId                 任务 ID
     * @param versionNo             版本号
     * @param jobConfigJson         平台结构化配置 JSON
     * @param incrementalConfigJson 增量配置 JSON（可为空）
     * @param fieldMappingJson      字段映射配置 JSON（可为空）
     * @param syncMode              同步模式
     * @param sourceTable           源表名
     * @param sourceSql             自定义 SQL
     * @param sinkTable             目标表名
     * @param incrementalColumn     增量字段名
     * @param incrementalMode       增量模式（TIMESTAMP/AUTO_INCREMENT）
     * @param placeholders          占位符映射（key 为占位符名不含 ${}，value 为实际值）
     * @param multiTableMappingJson 多表映射配置 JSON（可为空，非空时展开为多 source/sink）
     * @param sinkPrimaryKeys       目标表主键/唯一键（逗号分隔，UPSERT 模式使用，可为空）
     * @return 渲染后的 JSON 字符串
     */
    @Override
    public String render(String jobCode,
        Long jobId,
        Integer versionNo,
        String jobConfigJson,
        String incrementalConfigJson,
        String fieldMappingJson,
        String transformConfigJson,
        EtlSyncModeEnum syncMode,
        String sourceTable,
        String sourceSql,
        String sinkTable,
        String incrementalColumn,
        String incrementalMode,
        String incrementalStartValue,
        String lastIncrementalValue,
        Integer incrementalWindowSeconds,
        Map<String, String> placeholders,
        String multiTableMappingJson,
        String sinkPrimaryKeys,
        EtlWriteModeEnum writeMode,
        String sourceType) {
        // CDC 模式由源连接器类型推断（sourceType 以 -CDC 结尾），不再作为同步模式选项
        boolean isCdc = sourceType != null && sourceType.endsWith("-CDC");
        // INCREMENTAL 模式：优先用用户显式配置的 incrementalColumn 重新构建增量配置 JSON
        // 避免 incrementalConfigJson 残留旧字段名（如从 update_time 改为 create_time 后旧配置仍生效）
        // CDC 模式：配置较复杂（由 CdcConfigPanel 管理），直接使用传入的 incrementalConfigJson
        String effectiveIncrementalConfigJson = incrementalConfigJson;
        if (EtlSyncModeEnum.INCREMENTAL == syncMode && incrementalColumn != null
            && !incrementalColumn.isBlank()) {
            // 优先使用系统回写的 lastIncrementalValue（断点续传），其次用用户指定的 incrementalStartValue
            String effectiveStartValue =
                (lastIncrementalValue != null && !lastIncrementalValue.isBlank())
                    ? lastIncrementalValue
                    : incrementalStartValue;
            int windowSeconds = (incrementalWindowSeconds != null && incrementalWindowSeconds > 0)
                ? incrementalWindowSeconds
                : 0;
            effectiveIncrementalConfigJson = buildIncrementalConfigJson(incrementalColumn,
                incrementalMode, effectiveStartValue, windowSeconds);
        }
        // 非增量/CDC 模式时，忽略残留的 incrementalConfigJson，避免旧配置污染渲染结果
        // （用户可能从增量/CDC 切换回全量/UPSERT，但 DB 中 incrementalConfigJson 未清空）
        if (EtlSyncModeEnum.INCREMENTAL != syncMode && !isCdc) {
            effectiveIncrementalConfigJson = null;
        }

        // 多表模式下字段映射改由 expandMultiTableConfig 按表生成独立 transform，
        // 基础 render 不在此处注入全局 fieldMappingJson（传 null），避免生成被旁路的全局 transform 节点
        // 兜底：如果 multiTableMappingJson 为空但 sourceTable 包含逗号（前端多表模式未进入映射步骤），
        // 自动按顺序配对 sourceTable 和 sinkTable 生成 multiTableMappingJson
        String effectiveMultiTableMappingJson = multiTableMappingJson;
        if ((effectiveMultiTableMappingJson == null || effectiveMultiTableMappingJson
            .isBlank()) && sourceTable != null && sourceTable.contains(",")) {
            effectiveMultiTableMappingJson = autoGenerateMultiTableMapping(sourceTable, sinkTable);
        }
        boolean isMultiTable =
            effectiveMultiTableMappingJson != null && !effectiveMultiTableMappingJson.isBlank();
        String baseFieldMappingJson = isMultiTable ? null : fieldMappingJson;
        // 基础渲染（含增量配置注入 + 单表模式下的字段映射注入）
        String rendered = render(jobCode, jobId, versionNo, jobConfigJson,
            effectiveIncrementalConfigJson, baseFieldMappingJson);

        try {
            ObjectNode root = (ObjectNode) objectMapper.readTree(rendered);
            // 注入转换配置（Filter / Sql 完整模式）
            injectTransformConfig(root, transformConfigJson);
            if (isMultiTable) {
                // 多表模式：展开为多 source/sink 配置，并按表生成独立 transform 链
                root = expandMultiTableConfig(root, effectiveMultiTableMappingJson,
                    fieldMappingJson, transformConfigJson, syncMode, jobCode, placeholders,
                    writeMode, sinkPrimaryKeys, isCdc);
            } else {
                // 单表模式：按读取策略调整 source，按写入策略调整 sink
                adjustSingleSource(root, syncMode, sourceTable, sourceSql, placeholders, isCdc);
                adjustSingleSink(root, writeMode, sinkTable, sinkPrimaryKeys, isCdc);
                // 串联 transform 链路：为 transform 节点设置 plugin_input/plugin_output，
                // 并将 sink 的 plugin_input 指向 transform 链末端，避免 transform 被旁路
                wireTransformChain(root);
            }
            // 序列化为字符串后做占位符替换（占位符可能出现在任意位置，字符串替换最可靠）
            String jsonStr = objectMapper.writeValueAsString(root);
            if (placeholders != null && !placeholders.isEmpty()) {
                for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                    if (entry.getValue() != null) {
                        jsonStr = jsonStr.replace("${" + entry.getKey() + "}", entry.getValue());
                    }
                }
            }
            // Oracle 兜底：sinkSchema 非空（仅 Oracle 场景）且 sink 节点缺失 schema 时注入，
            // 保证旧任务配置（模板/骨架无 schema 占位符）重新发布后同样修复 save mode 建表误判
            String sinkSchema = placeholders != null ? placeholders.get("sinkSchema") : null;
            if (sinkSchema != null && !sinkSchema.isBlank()) {
                jsonStr = injectSinkSchema(jsonStr, sinkSchema);
            }
            // Oracle 兜底：确保 sink 节点 database 与 schema 同值。SeaTunnel JDBC Sink 在
            // generate_sink_sql=true 时校验器强制要求 database 键存在（缺失报 "Unable to create a sink
            // for identifier 'Jdbc'"），且 save mode handler 依赖 database 非空才生效；写入 SQL 由
            // OracleDialect#tableIdentifier 生成，只使用含 schema 的两段表名，database 参数被忽略，
            // 三段表路径仅出现在 SeaTunnel 内部 TablePath 日志显示中，不影响实际 SQL
            String sinkDbType = placeholders != null ? placeholders.get("sinkDbType") : null;
            if (sinkDbType != null
                && EtlDbTypeEnum.ORACLE.getValue().equalsIgnoreCase(sinkDbType)) {
                jsonStr = ensureSinkDatabase(jsonStr, sinkSchema);
            }
            // 达梦：catalog 不支持 createDatabase，建库类 save mode 一律收敛为 IGNORE
            if (sinkDbType != null
                && EtlDbTypeEnum.DAMENG.getValue().equalsIgnoreCase(sinkDbType)) {
                jsonStr = applyDamengSchemaSaveMode(jsonStr);
            }
            return jsonStr;
        } catch (JacksonException e) {
            throw new IllegalArgumentException("任务配置 JSON 无法解析", e);
        }
    }

    /**
     * 将字段映射配置注入到 SeaTunnel 配置的 transform 节点（单表模式使用）
     * <p>
     * 本方法仅负责把扁平数组格式的字段映射转换为 transform 节点并追加到 root 的 transform 数组，
     * 不设置 plugin_input/plugin_output（由 {@link #wireTransformChain} 统一串联）。
     * 多表模式下字段映射改由 {@link #expandMultiTableConfig} 按表生成独立 transform，不走本方法。
     * </p>
     * <p>
     * 映射类型渲染规则：
     * <ul>
     * <li>AUTO / MANUAL：FieldMapper transform（field_mapper 为 Map&lt;String, String&gt;）</li>
     * <li>DEFAULT / CONSTANT：Sql transform（SELECT ..., '值' AS 字段）</li>
     * <li>EXPRESSION：Sql transform（SELECT ..., 表达式 AS 字段）</li>
     * </ul>
     *
     * @param root             配置根节点
     * @param fieldMappingJson 字段映射配置 JSON（扁平数组格式）
     */
    private void injectFieldMapping(ObjectNode root, String fieldMappingJson)
        throws JacksonException {
        JsonNode mappingArray = objectMapper.readTree(fieldMappingJson);
        if (!mappingArray.isArray() || mappingArray.isEmpty()) {
            return;
        }
        List<ObjectNode> transforms = buildTableTransforms(mappingArray);
        if (transforms.isEmpty()) {
            return;
        }
        // 获取或创建 transform 数组，追加生成的 transform 节点
        ArrayNode transformArray = root.withArray("transform");
        for (ObjectNode transform : transforms) {
            transformArray.add(transform);
        }
    }

    /**
     * 根据单张表的字段映射数组，生成对应的 transform 节点列表
     * <p>
     * 单表模式与多表模式共用本方法：单表模式由 {@link #injectFieldMapping} 调用后统一串联，
     * 多表模式由 {@link #expandMultiTableConfig} 为每张表调用并按表串联 plugin_input/plugin_output。
     * 生成的节点不含 plugin_input/plugin_output，由调用方负责设置，避免耦合。
     * </p>
     * <p>
     * 分类规则：
     * <ul>
     * <li>AUTO / MANUAL：聚合为一个 FieldMapper 节点（field_mapper 为 sourceField -&gt; targetField 映射）</li>
     * <li>DEFAULT / CONSTANT / EXPRESSION：聚合为一个 Sql 节点（SELECT *, 值/表达式 AS 目标字段）</li>
     * <li>REPLACE：每个字段生成一个独立的 Replace 节点</li>
     * </ul>
     *
     * @param tableMappings 单张表的字段映射数组（可为 null，返回空列表）
     * @return transform 节点列表（不含 plugin_input/plugin_output）
     */
    private List<ObjectNode> buildTableTransforms(JsonNode tableMappings) {
        List<ObjectNode> transforms = new ArrayList<>();
        if (tableMappings == null || !tableMappings.isArray() || tableMappings.isEmpty()) {
            return transforms;
        }

        // 分类收集：FieldMapper 映射、Sql 映射、Replace 映射
        ObjectNode fieldMapperMappings = objectMapper.createObjectNode(); // field_mapper: { sourceField -> targetField }
        StringBuilder sqlSelect = new StringBuilder(); // Sql transform 的 SELECT 片段
        List<Map.Entry<String, JsonNode>> replaceRules = new ArrayList<>(); // Replace 规则列表

        for (JsonNode item : tableMappings) {
            String type = item.path("type").asText("");
            String targetField = item.path("targetField").asText("");
            if (targetField.isEmpty()) {
                continue;
            }

            switch (type) {
                case "AUTO", "MANUAL" -> {
                    String sourceField = item.path("sourceField").asText("");
                    if (!sourceField.isEmpty()) {
                        fieldMapperMappings.put(sourceField, targetField);
                    }
                }
                case "DEFAULT" -> {
                    String defaultValue = item.path("defaultValue").asText("");
                    String escaped = defaultValue.replace("'", "''");
                    sqlSelect.append(", '").append(escaped).append("' AS ").append(targetField);
                }
                case "CONSTANT" -> {
                    String constantValue = item.path("defaultValue").asText("");
                    String escaped = constantValue.replace("'", "''");
                    sqlSelect.append(", '").append(escaped).append("' AS ").append(targetField);
                }
                case "EXPRESSION" -> {
                    String expression = item.path("expression").asText("");
                    if (!expression.isEmpty()) {
                        sqlSelect.append(", ").append(expression).append(" AS ")
                            .append(targetField);
                    }
                }
                case "REPLACE" -> {
                    String sourceField = item.path("sourceField").asText("");
                    JsonNode replaceRule = item.path("replaceRule");
                    if (!sourceField.isEmpty() && replaceRule.isObject()
                        && !replaceRule.isEmpty()) {
                        replaceRules.add(Map.entry(sourceField, replaceRule));
                    }
                }
                default -> {
                    /* 未知类型跳过 */ }
            }
        }

        // 生成 FieldMapper transform（SeaTunnel 2.3.x 要求 field_mapper 为 Map<String, String>）
        if (!fieldMapperMappings.isEmpty()) {
            ObjectNode fieldMapperTransform = objectMapper.createObjectNode();
            fieldMapperTransform.put("plugin_name", "FieldMapper");
            fieldMapperTransform.set("field_mapper", fieldMapperMappings);
            transforms.add(fieldMapperTransform);
        }

        // 生成 Sql transform（DEFAULT / CONSTANT / EXPRESSION）
        if (sqlSelect.length() > 0) {
            ObjectNode sqlTransform = objectMapper.createObjectNode();
            sqlTransform.put("plugin_name", "Sql");
            sqlTransform.put("query", "SELECT * " + sqlSelect.toString());
            transforms.add(sqlTransform);
        }

        // 生成 Replace transform（REPLACE 类型，每个字段生成一个独立 Replace 节点）
        for (Map.Entry<String, JsonNode> entry : replaceRules) {
            ObjectNode replaceNode = objectMapper.createObjectNode();
            replaceNode.put("plugin_name", "Replace");
            replaceNode.put("field", entry.getKey());
            replaceNode.set("replaceRule", entry.getValue());
            transforms.add(replaceNode);
        }
        return transforms;
    }

    /**
     * 从转换规则 JSON（Filter/Sql）构建 transform 节点列表（多表模式下每对表注入）
     *
     * @param transformConfigJson 转换规则 JSON 字符串
     * @return transform 节点列表（不含 plugin_input/plugin_output）
     */
    private List<ObjectNode> buildConfigTransforms(String transformConfigJson) {
        List<ObjectNode> transforms = new ArrayList<>();
        if (transformConfigJson == null || transformConfigJson.isBlank()) {
            return transforms;
        }
        try {
            JsonNode ruleArray = objectMapper.readTree(transformConfigJson);
            if (!ruleArray.isArray() || ruleArray.isEmpty()) {
                return transforms;
            }
            for (JsonNode rule : ruleArray) {
                String pluginName = rule.path("pluginName").asText("");
                JsonNode config = rule.path("config");
                if (pluginName.isEmpty() || config.isMissingNode()) {
                    continue;
                }
                if ("Filter".equals(pluginName)) {
                    JsonNode fields = config.path("fields");
                    if (fields.isObject() && !fields.isEmpty()) {
                        ObjectNode filterNode = objectMapper.createObjectNode();
                        filterNode.put("plugin_name", "Filter");
                        filterNode.set("fields", fields);
                        transforms.add(filterNode);
                    }
                } else if ("Sql".equals(pluginName)) {
                    String query = config.path("query").asText("");
                    if (!query.isEmpty()) {
                        ObjectNode sqlNode = objectMapper.createObjectNode();
                        sqlNode.put("plugin_name", "Sql");
                        sqlNode.put("query", query);
                        transforms.add(sqlNode);
                    }
                }
            }
        } catch (JacksonException e) {
            log.warn("解析转换规则 JSON 失败: {}", e.getMessage());
        }
        return transforms;
    }

    /**
     * 将用户配置的转换规则注入到 SeaTunnel 配置的 transform 节点
     * <p>
     * 在 injectFieldMapping 之后调用，将 Filter/Sql（完整模式）规则追加到 transform 数组。
     * </p>
     *
     * @param root                配置根节点
     * @param transformConfigJson 转换配置 JSON 数组字符串（可为空）
     */
    private void injectTransformConfig(ObjectNode root, String transformConfigJson)
        throws JacksonException {
        if (transformConfigJson == null || transformConfigJson.isBlank()) {
            return;
        }
        JsonNode ruleArray = objectMapper.readTree(transformConfigJson);
        if (!ruleArray.isArray() || ruleArray.isEmpty()) {
            return;
        }
        ArrayNode transformArray = root.withArray("transform");
        for (JsonNode rule : ruleArray) {
            String pluginName = rule.path("pluginName").asText("");
            JsonNode config = rule.path("config");
            if (pluginName.isEmpty() || config.isMissingNode()) {
                continue;
            }
            switch (pluginName) {
                case "Filter" -> injectFilterTransform(transformArray, config);
                case "Sql" -> injectSqlTransform(transformArray, config);
                default -> {
                    /* 未知插件跳过 */ }
            }
        }
    }

    /**
     * 注入 Filter transform 节点（行级过滤）
     *
     * @param transformArray transform 数组
     * @param config         Filter 配置（fields: {字段名: 条件表达式}）
     */
    private void injectFilterTransform(ArrayNode transformArray, JsonNode config) {
        JsonNode fields = config.path("fields");
        if (!fields.isObject() || fields.isEmpty()) {
            return;
        }
        ObjectNode filterNode = objectMapper.createObjectNode();
        filterNode.put("plugin_name", "Filter");
        filterNode.set("fields", fields);
        transformArray.add(filterNode);
    }

    /**
     * 注入 Sql transform 节点（完整 SELECT 语句）
     *
     * @param transformArray transform 数组
     * @param config         Sql 配置（query: 完整 SELECT 语句）
     */
    private void injectSqlTransform(ArrayNode transformArray, JsonNode config) {
        String query = config.path("query").asText("");
        if (query.isEmpty()) {
            return;
        }
        ObjectNode sqlNode = objectMapper.createObjectNode();
        sqlNode.put("plugin_name", "Sql");
        sqlNode.put("query", query);
        transformArray.add(sqlNode);
    }

    /**
     * 串联 transform 链路并更新 sink 的 plugin_input 指向
     * <p>
     * SeaTunnel 在显式 dataset 接线模式下，要求每个 transform 节点通过 plugin_input 声明消费的上游数据集、
     * 通过 plugin_output 注册自身输出数据集；sink 的 plugin_input 必须指向 transform 链末端的数据集。
     * 若 transform 节点缺少这两个字段，且 sink 显式指定了 plugin_input（例如 "source_table"），
     * 引擎会让 sink 直接消费 source 注册的数据集，导致 transform 被旁路。
     * </p>
     * <p>
     * 本方法按配置顺序为 transform 节点设置链式 plugin_input/plugin_output：
     * <ul>
     * <li>第一个 transform 的 plugin_input 取自 source 的 plugin_output（默认 "source_table"）</li>
     * <li>后续 transform 的 plugin_input 取自上一个 transform 的 plugin_output</li>
     * <li>所有 sink 节点的 plugin_input 更新为最后一个 transform 的 plugin_output</li>
     * </ul>
     * 若不存在 transform 节点，则保持 sink 原有的 plugin_input 不变。
     * </p>
     *
     * @param root 配置根节点
     */
    private void wireTransformChain(ObjectNode root) {
        JsonNode transformNode = root.get("transform");
        if (transformNode == null || !transformNode.isArray() || transformNode.isEmpty()) {
            return;
        }

        // 确定 transform 链的起始输入：取第一个 source 的 plugin_output，缺省为 "source_table"
        String firstInput = "source_table";
        JsonNode sourceArray = root.get("source");
        if (sourceArray != null && sourceArray.isArray() && !sourceArray.isEmpty()) {
            JsonNode firstSourceOutput = sourceArray.get(0).path("plugin_output");
            if (firstSourceOutput.isTextual() && !firstSourceOutput.asText().isEmpty()) {
                firstInput = firstSourceOutput.asText();
            }
        }

        // 按 transform 数组顺序串联：前一个的 output 作为后一个的 input
        String previousOutput = firstInput;
        for (JsonNode item : transformNode) {
            if (!(item instanceof ObjectNode transformItem)) {
                continue;
            }
            transformItem.put("plugin_input", previousOutput);
            String currentOutput = "transform_" + previousOutput;
            transformItem.put("plugin_output", currentOutput);
            previousOutput = currentOutput;
        }

        // 将所有 sink 的 plugin_input 更新为 transform 链末端输出
        JsonNode sinkArray = root.get("sink");
        if (sinkArray != null && sinkArray.isArray()) {
            for (JsonNode sink : sinkArray) {
                if (sink instanceof ObjectNode sinkItem) {
                    sinkItem.put("plugin_input", previousOutput);
                }
            }
        }
    }

    /**
     * 自动生成多表映射 JSON（兜底：前端多表模式未进入映射步骤时）
     * <p>
     * 当 sourceTable 和 sinkTable 均为逗号分隔的多表名时，按顺序配对生成 JSON 数组。
     * 例如 sourceTable="t1,t2" sinkTable="t1_sink,t2_sink" 生成：
     * [{"sourceTable":"t1","sinkTable":"t1_sink"},{"sourceTable":"t2","sinkTable":"t2_sink"}]
     * </p>
     *
     * @param sourceTable 逗号分隔的源表名
     * @param sinkTable   逗号分隔的目标表名
     * @return 多表映射 JSON 字符串，无法配对时返回 null
     */
    private String autoGenerateMultiTableMapping(String sourceTable, String sinkTable) {
        if (sourceTable == null || sourceTable.isBlank() || sinkTable == null
            || sinkTable.isBlank()) {
            return null;
        }
        String[] sources = sourceTable.split(",");
        String[] sinks = sinkTable.split(",");
        if (sources.length == 0 || sinks.length == 0) {
            return null;
        }
        try {
            ArrayNode mappingArray = objectMapper.createArrayNode();
            for (int i = 0; i < sources.length; i++) {
                String src = sources[i].trim();
                String sink = (i < sinks.length) ? sinks[i].trim() : src;
                if (!src.isEmpty() && !sink.isEmpty()) {
                    ObjectNode row = objectMapper.createObjectNode();
                    row.put("sourceTable", src);
                    row.put("sinkTable", sink);
                    mappingArray.add(row);
                }
            }
            return mappingArray.size() > 0 ? objectMapper.writeValueAsString(mappingArray) : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    /**
     * 将多表映射 JSON 展开为 SeaTunnel 的多 source/transform/sink 配置
     * <p>
     * MULTI_TABLE 模式下，用户在前端输入形如 [{sourceTable:"t1", sinkTable:"t2"}] 的映射数组。
     * 本方法将模板中的第一个 source 和第一个 sink 节点按其 plugin_name 复制，每张表生成一对
     * source+sink，并为每张表生成独立的 transform 链（基于 fieldMappingJson 中该表的字段映射）。
     * source 用 plugin_output 区分，transform 通过 plugin_input/plugin_output 串联，
     * sink 的 plugin_input 指向该表 transform 链末端（无 transform 时直接指向 source 输出）。
     * </p>
     * <p>
     * fieldMappingJson 支持两种格式：
     * <ul>
     * <li>对象（新格式）：key 为源表名，value 为该表的映射数组，每表独立 transform</li>
     * <li>数组（旧格式兼容）：所有表共用同一份映射，日志告警建议升级</li>
     * <li>null/空：不生成 transform，sink 直接关联 source</li>
     * </ul>
     * UPSERT 模式下，每个 sink 的 primary_keys 优先取 multiTableMapping 中每表的 primaryKeys，
     * 为空时回退到全局 sinkPrimaryKeys。
     * </p>
     *
     * @param root                  配置根节点
     * @param multiTableMappingJson 多表映射 JSON 数组字符串
     * @param fieldMappingJson      字段映射配置 JSON（对象/数组/null，可为空）
     * @param transformConfigJson   转换配置 JSON 数组字符串（可为空）
     * @param syncMode              同步模式
     * @param jobCode               任务编码（用于拼接 plugin_output 名）
     * @param placeholders          占位符映射（用于获取 sourceDbType 等）
     * @param writeMode             写入方式（INSERT/UPSERT/TRUNCATE_INSERT，可为空）
     * @param sinkPrimaryKeys       目标表全局主键（逗号分隔，UPSERT 模式下作为每表主键的回退值）
     * @param isCdc                 是否 CDC 模式（由 sourceType 以 -CDC 结尾推断）
     * @return 展开后的根节点
     */
    private ObjectNode expandMultiTableConfig(ObjectNode root,
        String multiTableMappingJson,
        String fieldMappingJson,
        String transformConfigJson,
        EtlSyncModeEnum syncMode,
        String jobCode,
        Map<String, String> placeholders,
        EtlWriteModeEnum writeMode,
        String sinkPrimaryKeys,
        boolean isCdc) throws JacksonException {
        JsonNode mappingArray = objectMapper.readTree(multiTableMappingJson);
        if (!mappingArray.isArray() || mappingArray.isEmpty()) {
            return root;
        }

        // 解析字段映射配置：支持按表分组对象（新格式）和扁平数组（旧格式兼容）
        JsonNode fieldMappingNode = null;
        boolean isPerTableMapping = false;
        if (fieldMappingJson != null && !fieldMappingJson.isBlank()) {
            fieldMappingNode = objectMapper.readTree(fieldMappingJson);
            if (fieldMappingNode.isObject()) {
                // 新格式：按源表名分组的对象，多表模式下每表独立 transform
                isPerTableMapping = true;
            } else if (fieldMappingNode.isArray()) {
                // 旧格式：扁平数组，兼容处理--所有表共用同一份映射
                log.warn("多表模式下 fieldMappingJson 为扁平数组（旧格式），所有表将共用同一份映射，建议升级为按表分组对象格式");
            }
        }

        // 解析模板中的第一个 source 节点作为原型
        JsonNode sourceTemplate = root.path("source").isArray() && !root.get("source").isEmpty()
            ? root.get("source").get(0)
            : null;
        // 解析模板中的第一个 sink 节点作为原型
        JsonNode sinkTemplate = root.path("sink").isArray() && !root.get("sink").isEmpty()
            ? root.get("sink").get(0)
            : null;

        if (sourceTemplate == null || sinkTemplate == null) {
            return root;
        }

        ArrayNode newSources = objectMapper.createArrayNode();
        ArrayNode newSinks = objectMapper.createArrayNode();
        // 清空 root 中已有的全局 transform 节点（基础 render / injectTransformConfig 可能已注入），
        // 改为按表生成独立 transform 链，避免残留的全局 transform 因 plugin_input 不匹配被旁路
        ArrayNode newTransforms = objectMapper.createArrayNode();

        // CDC 模式下需要根据源数据库类型推断 CDC 连接器名称
        String sourceDbType = placeholders != null ? placeholders.get("sourceDbType") : null;
        String cdcPluginName = resolveCdcPluginName(sourceDbType);

        int idx = 0;
        for (JsonNode mapping : mappingArray) {
            String srcTable = mapping.path("sourceTable").asText("");
            String dstTable = mapping.path("sinkTable").asText("");
            if (srcTable.isEmpty() || dstTable.isEmpty()) {
                continue;
            }
            idx++;

            // 1. 复制 source 模板并填充表名
            String sourceOutputName = jobCode + "_source_" + idx;
            ObjectNode sourceNode = (ObjectNode) sourceTemplate.deepCopy();
            sourceNode.set("plugin_output",
                objectMapper.getNodeFactory().textNode(sourceOutputName));

            if (isCdc) {
                // CDC 多表：切换为 CDC 连接器，设 table-names，移除 JDBC 特有字段
                sourceNode.put("plugin_name", cdcPluginName);
                sourceNode.remove("url");
                sourceNode.remove("driver");
                sourceNode.remove("query");
                sourceNode.remove("table");
                // 清理 JDBC source 专属参数，MySQL-CDC 插件不支持这些选项
                sourceNode.remove("fetchSize");
                sourceNode.remove("retryTimes");
                sourceNode.remove("retryInterval");
                // srcTable 已含 database.table 格式，未含则补前缀
                String fullTable =
                    srcTable.contains(".") ? srcTable : "${sourceDatabase}." + srcTable;
                ArrayNode tableNames = objectMapper.createArrayNode();
                tableNames.add(fullTable);
                sourceNode.set("table-names", tableNames);
                if (!sourceNode.has("database-names")) {
                    sourceNode.putArray("database-names").add("${sourceDatabase}");
                }
                // 多表 CDC：为每个 source 自动分配不重复的 server-id，避免 binlog 复制冲突
                // 用户在 CDC 面板配置的单个 server-id 不适用于多表（共享必然冲突），统一按 起始值+序号 分配
                sourceNode.put("server-id",
                    etlPluginProperties.getCdc().getServerIdStart() + idx - 1);
            } else {
                // JDBC 多表：移除可能残留的 table/query 字段，改用 query 方式精确控制
                sourceNode.remove("table");
                sourceNode.remove("query");
                sourceNode.put("query", "SELECT * FROM " + srcTable);
            }

            newSources.add(sourceNode);

            // 2. 获取该表的字段映射：新格式按 "源表名->目标表名" 或 "源表名" 取，旧格式（数组）所有表共用
            JsonNode tableMappings = null;
            if (fieldMappingNode != null) {
                if (isPerTableMapping) {
                    // 前端多表 Tab 模式生成的 key 格式为 "源表名->目标表名"
                    String mappingKey = srcTable + "->" + dstTable;
                    tableMappings = fieldMappingNode.path(mappingKey);
                    // 兼容旧格式：如果按 "源表->目标" 取不到，回退到按源表名取
                    if (tableMappings.isMissingNode()) {
                        tableMappings = fieldMappingNode.path(srcTable);
                    }
                } else {
                    // 旧格式兼容：扁平数组应用到所有表
                    tableMappings = fieldMappingNode;
                }
            }

            // 3. 为该表生成独立 transform 链，并串联 plugin_input/plugin_output
            // 默认无 transform 时 sink 直接关联 source
            String transformOutputName = sourceOutputName;
            List<ObjectNode> tableTransforms = buildTableTransforms(tableMappings);
            // 多表模式下，将转换规则（Filter/Sql）也注入到每对表的 transform 链中
            List<ObjectNode> configTransforms = buildConfigTransforms(transformConfigJson);
            tableTransforms.addAll(configTransforms);
            if (!tableTransforms.isEmpty()) {
                String previousOutput = sourceOutputName;
                int seq = 0;
                for (ObjectNode transformNode : tableTransforms) {
                    seq++;
                    // 命名规范：{jobCode}_transform_{表序号}_{表内transform序号}，保证全局唯一
                    String currentOutput = jobCode + "_transform_" + idx + "_" + seq;
                    transformNode.put("plugin_input", previousOutput);
                    transformNode.put("plugin_output", currentOutput);
                    newTransforms.add(transformNode);
                    previousOutput = currentOutput;
                }
                transformOutputName = previousOutput;
            }

            // 4. 复制 sink 模板并填充表名，plugin_input 指向 transform 链末端（无 transform 时指向 source）
            ObjectNode sinkNode = (ObjectNode) sinkTemplate.deepCopy();
            sinkNode.set("plugin_input",
                objectMapper.getNodeFactory().textNode(transformOutputName));
            sinkNode.put("table", dstTable);
            // 按写入方式设置 sink 参数
            WriteStrategy tableWriteStrategy = toWriteStrategy(writeMode, isCdc);
            if (tableWriteStrategy == WriteStrategy.TRUNCATE_INSERT) {
                sinkNode.put("data_save_mode", "DROP_DATA");
            } else if (tableWriteStrategy == WriteStrategy.INSERT) {
                sinkNode.put("data_save_mode", "APPEND_DATA");
            }
            // UPSERT 模式：优先使用每表 primaryKeys，为空时回退到全局 sinkPrimaryKeys
            if (tableWriteStrategy == WriteStrategy.UPSERT) {
                String tablePks = mapping.path("primaryKeys").asText("");
                if (tablePks.isEmpty()) {
                    tablePks = sinkPrimaryKeys != null ? sinkPrimaryKeys : "";
                }
                if (!tablePks.isEmpty()) {
                    ArrayNode pkArray = objectMapper.createArrayNode();
                    for (String pk : tablePks.split(",")) {
                        String trimmed = pk.trim();
                        if (!trimmed.isEmpty()) {
                            pkArray.add(trimmed);
                        }
                    }
                    if (!pkArray.isEmpty()) {
                        sinkNode.set("primary_keys", pkArray);
                        sinkNode.put("enable_upsert", true);
                    }
                }
            }

            newSinks.add(sinkNode);
        }

        root.set("source", newSources);
        root.set("transform", newTransforms);
        root.set("sink", newSinks);
        // CDC 模式设 job.mode = STREAMING
        if (isCdc) {
            root.withObject("env").put("job.mode", "STREAMING");
        }
        return root;
    }

    // ==================== 读取/写入策略（内部枚举，不落库） ====================

    /**
     * 读取策略：描述数据从源端读取的方式
     */
    private enum ReadStrategy {
        /**
         * 全量快照读取（JDBC SELECT）
         */
        SNAPSHOT,
        /**
         * 增量查询读取（JDBC SELECT WHERE 增量条件）
         */
        INCREMENTAL_QUERY,
        /**
         * CDC 变更捕获（基于 binlog/WAL）
         */
        CDC,
        /**
         * 自定义 SQL 读取
         */
        CUSTOM_SQL
    }

    /**
     * 写入策略：描述数据写入目标端的方式
     */
    private enum WriteStrategy {
        /**
         * 普通插入
         */
        INSERT,
        /**
         * 插入更新（存在则更新，不存在则插入）
         */
        UPSERT,
        /**
         * 先清空再插入
         */
        TRUNCATE_INSERT
    }

    /**
     * 将同步模式映射为读取策略
     *
     * @param syncMode 同步模式枚举
     * @param isCdc    是否 CDC 模式
     * @return 读取策略
     */
    private ReadStrategy toReadStrategy(EtlSyncModeEnum syncMode, boolean isCdc) {
        if (isCdc) {
            return ReadStrategy.CDC;
        }
        return switch (syncMode) {
            case FULL -> ReadStrategy.SNAPSHOT;
            case INCREMENTAL -> ReadStrategy.INCREMENTAL_QUERY;
            case CUSTOM_SQL -> ReadStrategy.CUSTOM_SQL;
        };
    }

    /**
     * 将同步模式映射为写入策略
     *
     * @param writeMode 写入方式枚举
     * @param isCdc     是否 CDC 模式
     * @return 写入策略
     */
    private WriteStrategy toWriteStrategy(EtlWriteModeEnum writeMode, boolean isCdc) {
        if (isCdc) {
            return WriteStrategy.UPSERT;
        }
        if (writeMode == null) {
            return WriteStrategy.TRUNCATE_INSERT;
        }
        return switch (writeMode) {
            case INSERT -> WriteStrategy.INSERT;
            case UPSERT -> WriteStrategy.UPSERT;
            case TRUNCATE_INSERT -> WriteStrategy.TRUNCATE_INSERT;
        };
    }

    /**
     * 单表模式下按读取策略调整 source 节点
     * <p>
     * CDC 策略：切换 plugin_name 为 CDC 连接器，不设 table/query。
     * 其他策略：设置 table 和 query（sourceSql 非空时覆盖 query）。
     *
     * @param root         配置根节点
     * @param syncMode     同步模式
     * @param sourceTable  源表名
     * @param sourceSql    自定义 SQL
     * @param placeholders 占位符映射（用于获取 sourceDbType）
     * @param isCdc        是否 CDC 模式（由 sourceType 以 -CDC 结尾推断）
     */
    private void adjustSingleSource(ObjectNode root,
        EtlSyncModeEnum syncMode,
        String sourceTable,
        String sourceSql,
        Map<String, String> placeholders,
        boolean isCdc) {
        if (!root.has("source") || !root.get("source").isArray() || root.get("source").isEmpty()) {
            return;
        }
        ObjectNode firstSource = (ObjectNode) root.get("source").get(0);
        ReadStrategy readStrategy = toReadStrategy(syncMode, isCdc);

        if (readStrategy == ReadStrategy.CDC) {
            // CDC 策略：切换 plugin_name，不设 table/query
            String sourceDbType = placeholders != null ? placeholders.get("sourceDbType") : null;
            firstSource.put("plugin_name", resolveCdcPluginName(sourceDbType));
        } else if (!isJdbcFamilyNode(firstSource, true)) {
            // 非 JDBC 源（Kafka/File/Http 等）：无 table/query 概念，
            // 表名等参数由连接器自身参数（topic/path/url）承载，此处不做调整
            return;
        } else {
            // 非 CDC 策略：table 和 query 互斥，有 query 时移除 table 避免 SeaTunnel 行为不确定
            if (sourceSql != null && !sourceSql.isEmpty()) {
                firstSource.remove("table");
                firstSource.put("query", sourceSql);
            } else if (sourceTable != null && !sourceTable.isEmpty()) {
                firstSource.put("table", sourceTable);
            }
        }
    }

    /**
     * 单表模式下按写入策略调整 sink 节点
     * <p>
     * TRUNCATE_INSERT 策略：设置 data_save_mode=DROP_DATA。
     * UPSERT 策略：加 primary_keys + enable_upsert=true。
     * INSERT 策略：设置 data_save_mode=APPEND_DATA。
     *
     * @param root            配置根节点
     * @param writeMode       写入方式（INSERT/UPSERT/TRUNCATE_INSERT，可为空）
     * @param sinkTable       目标表名
     * @param sinkPrimaryKeys 目标主键（逗号分隔，UPSERT 策略使用）
     * @param isCdc           是否 CDC 模式（由 sourceType 以 -CDC 结尾推断）
     */
    private void adjustSingleSink(ObjectNode root,
        EtlWriteModeEnum writeMode,
        String sinkTable,
        String sinkPrimaryKeys,
        boolean isCdc) {
        if (!root.has("sink") || !root.get("sink").isArray() || root.get("sink").isEmpty()) {
            return;
        }
        ObjectNode firstSink = (ObjectNode) root.get("sink").get(0);
        // 非 JDBC 目标（Kafka/Elasticsearch/File/Console 等）：不支持 table/data_save_mode/primary_keys，
        // 索引名、主题、路径由各自骨架中的参数承载，此处仅跳过 JDBC 专属调整
        if (!isJdbcFamilyNode(firstSink, true)) {
            return;
        }
        if (sinkTable != null && !sinkTable.isEmpty()) {
            firstSink.put("table", sinkTable);
        }
        WriteStrategy writeStrategy = toWriteStrategy(writeMode, isCdc);

        // 按写入方式设置 sink 参数
        if (writeStrategy == WriteStrategy.TRUNCATE_INSERT) {
            // 清空后插入
            firstSink.put("data_save_mode", "DROP_DATA");
        } else if (writeStrategy == WriteStrategy.INSERT) {
            // 追加写入
            firstSink.put("data_save_mode", "APPEND_DATA");
        } else if (writeStrategy == WriteStrategy.UPSERT && sinkPrimaryKeys != null
            && !sinkPrimaryKeys.isBlank()) {
            // 更新或插入：基于主键判断存在则更新、不存在则插入
            ArrayNode pkArray = objectMapper.createArrayNode();
            for (String pk : sinkPrimaryKeys.split(",")) {
                pkArray.add(pk.trim());
            }
            firstSink.set("primary_keys", pkArray);
            firstSink.put("enable_upsert", true);
        }
    }

    /**
     * 根据增量字段名、增量模式和起始值构建增量配置 JSON
     * <p>
     * 当 syncMode=INCREMENTAL 时，根据用户指定的起始值构建增量配置 JSON。
     * startValue 为空时按模式智能兜底（TIMESTAMP 用 1970-01-01，AUTO_INCREMENT 用 0），
     * 确保首次执行能全量拉取历史数据。
     * TIMESTAMP 模式下，如果 windowSeconds > 0，将起始值回退该秒数，
     * 避免数据延迟（事务未提交）导致下次同步遗漏数据，配合 UPSERT 去重。
     *
     * @param incrementalColumn 增量字段名
     * @param incrementalMode   增量模式（TIMESTAMP/AUTO_INCREMENT）
     * @param startValue        用户指定的起始值（可为空，空时智能兜底）
     * @param windowSeconds     时间窗口秒数（TIMESTAMP 模式回退，>0 生效）
     * @return 增量配置 JSON 字符串
     */
    private String buildIncrementalConfigJson(String incrementalColumn,
        String incrementalMode,
        String startValue,
        int windowSeconds) {
        String mode =
            (incrementalMode != null && !incrementalMode.isBlank()) ? incrementalMode : "TIMESTAMP";
        // startValue 为空时按模式智能兜底，确保首次执行能拉取全部历史数据
        String effectiveStartValue = startValue;
        if (effectiveStartValue == null || effectiveStartValue.isBlank()) {
            effectiveStartValue =
                "AUTO_INCREMENT".equalsIgnoreCase(mode) ? "0" : "1970-01-01 00:00:00";
        }
        // TIMESTAMP 模式下回退时间窗口，避免数据延迟导致遗漏
        if ("TIMESTAMP".equalsIgnoreCase(mode) && windowSeconds > 0) {
            effectiveStartValue = minusSeconds(effectiveStartValue, windowSeconds);
        }
        try {
            ObjectNode incrementalNode = objectMapper.createObjectNode();
            incrementalNode.put("mode", mode);
            incrementalNode.put("columnName", incrementalColumn);
            incrementalNode.put("startValue", effectiveStartValue);
            return objectMapper.writeValueAsString(incrementalNode);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("增量配置 JSON 构建失败", e);
        }
    }

    /**
     * 将时间字符串回退指定秒数
     * <p>
     * 支持常见的日期时间格式（yyyy-MM-dd HH:mm:ss），解析失败时返回原值。
     *
     * @param dateTimeStr 日期时间字符串
     * @param seconds     回退秒数
     * @return 回退后的日期时间字符串
     */
    private String minusSeconds(String dateTimeStr, int seconds) {
        try {
            java.time.LocalDateTime dt =
                java.time.LocalDateTime.parse(dateTimeStr, java.time.format.DateTimeFormatter
                    .ofPattern("yyyy-MM-dd HH:mm:ss"));
            return dt.minusSeconds(seconds)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        } catch (Exception e) {
            // 解析失败（可能是纯数字 ID 等），返回原值
            return dateTimeStr;
        }
    }

    /**
     * 根据连接器类型和同步模式自动生成 SeaTunnel 基础配置骨架
     * <p>
     * 根据源/目标连接器类型、同步类型、同步模式生成包含 ${} 占位符的最小可用配置 JSON。
     * 不同写入方式生成不同的 sink 骨架（TRUNCATE_INSERT 加 DROP_DATA、UPSERT 加 primary_keys/enable_upsert、INSERT 加 APPEND_DATA），
     * 不同同步类型生成不同的 source 骨架（SQL 模式用 ${sourceSql} 占位）。
     * CDC 模式使用 STREAMING + CDC 连接器参数，其余模式使用 BATCH。
     * </p>
     *
     * @param sourceType 源连接器类型
     * @param sinkType   目标连接器类型
     * @param syncMode   同步模式（可为空）
     * @param writeMode  写入方式（可为空）
     * @return 基础配置 JSON 字符串
     */
    @Override
    public String generateBaseConfig(String sourceType, String sinkType, String syncMode,
        EtlWriteModeEnum writeMode) {
        boolean isCdc = sourceType != null && sourceType.endsWith("-CDC");
        String jobMode = isCdc ? "STREAMING" : "BATCH";

        try {
            ObjectNode root = objectMapper.createObjectNode();
            // env 节点
            ObjectNode envNode = root.putObject("env");
            envNode.put("execution.parallelism", 2);
            envNode.put("job.mode", jobMode);

            // source 节点
            ArrayNode sourceArray = root.putArray("source");
            ObjectNode sourceNode = sourceArray.addObject();
            buildSourceSkeleton(sourceNode, sourceType, isCdc, syncMode);

            // sink 节点
            ArrayNode sinkArray = root.putArray("sink");
            ObjectNode sinkNode = sinkArray.addObject();
            buildSinkSkeleton(sinkNode, sinkType, writeMode);

            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("生成基础配置失败", e);
        }
    }

    /**
     * 构建源连接器骨架节点
     *
     * @param sourceNode 源节点 ObjectNode
     * @param sourceType 源连接器类型
     * @param isCdc      是否 CDC 模式
     * @param syncMode   同步模式（可为空）
     */
    private void buildSourceSkeleton(ObjectNode sourceNode, String sourceType, boolean isCdc,
        String syncMode) {
        sourceNode.put("plugin_output", "source_table");
        if (sourceType == null || sourceType.isBlank()) {
            sourceType = "Jdbc";
        }
        sourceNode.put("plugin_name", sourceType);
        switch (sourceType) {
            case "Jdbc" -> {
                sourceNode.put("url", "jdbc:mysql://${sourceHost}:${sourcePort}/${sourceDatabase}");
                sourceNode.put("driver", "${sourceDriver}");
                sourceNode.put("username", "${sourceUsername}");
                sourceNode.put("password", "${sourcePassword}");
                // 骨架统一用整表查询占位符，用户有自定义 SQL 时在 render 阶段覆盖 query
                if ("CUSTOM_SQL".equalsIgnoreCase(syncMode)) {
                    // 自定义SQL模式：用 ${sourceSql} 占位，render 阶段替换为用户输入的 SQL
                    sourceNode.put("query", "${sourceSql}");
                } else if ("INCREMENTAL".equalsIgnoreCase(syncMode)) {
                    // 增量模式：带增量条件提示
                    sourceNode
                        .put("query",
                            "SELECT * FROM ${sourceTable} WHERE ${incrementalColumn} >= '${incrementalStartValue}'");
                } else {
                    // 整表查询（用户可在高级配置中改为 ${sourceSql} 或具体 SQL）
                    sourceNode.put("query", "SELECT * FROM ${sourceTable}");
                }
            }
            case "MySQL-CDC", "Oracle-CDC", "Postgres-CDC" -> {
                sourceNode.put("hostname", "${sourceHost}");
                sourceNode.put("port", "${sourcePort}");
                sourceNode.put("username", "${sourceUsername}");
                sourceNode.put("password", "${sourcePassword}");
                sourceNode.putArray("database-names").add("${sourceDatabase}");
                sourceNode.putArray("table-names").add("${sourceDatabase}.${sourceTable}");
            }
            case "Kafka" -> {
                sourceNode.put("topic", "${kafkaTopic}");
                sourceNode.put("bootstrap.servers", "${kafkaBrokers}");
                sourceNode.put("consumer.group", "${consumerGroup}");
                sourceNode.put("format", "json");
            }
            case "File" -> {
                sourceNode.put("path", "${sourceFilePath}");
                sourceNode.put("format", "csv");
            }
            case "Http" -> {
                sourceNode.put("url", "${sourceUrl}");
                sourceNode.put("method", "GET");
            }
            case "RabbitMQ" -> {
                sourceNode.put("host", "${rabbitmqHost}");
                sourceNode.put("port", "${rabbitmqPort}");
                sourceNode.put("username", "${rabbitmqUsername}");
                sourceNode.put("password", "${rabbitmqPassword}");
                sourceNode.put("queue_name", "${rabbitmqQueue}");
                sourceNode.put("virtual_host", "${rabbitmqVHost}");
            }
            default -> {
                // 未知连接器类型，只保留 plugin_name，用户自行补充
            }
        }
    }

    /**
     * 为配置 JSON 中缺失 schema 的 Jdbc sink 节点注入 schema
     * <p>
     * Oracle 的 save mode 表存在性判断依赖 schema，缺失会误判表不存在而重建表（ORA-00955）。
     * 兼容旧任务配置（无 schema 占位符），重新发布时自动补齐。
     * </p>
     *
     * @param configJson 配置 JSON 字符串
     * @param schema     要注入的 schema 值
     * @return 注入后的配置 JSON 字符串，解析失败时返回原值
     */
    private String injectSinkSchema(String configJson, String schema) {
        try {
            ObjectNode root = (ObjectNode) objectMapper.readTree(configJson);
            JsonNode sinkArray = root.get("sink");
            if (sinkArray != null && sinkArray.isArray()) {
                boolean changed = false;
                for (JsonNode item : sinkArray) {
                    if (item.isObject() && "Jdbc".equalsIgnoreCase(item.path("plugin_name")
                        .asText()) && !item.has("schema")) {
                        ((ObjectNode) item).put("schema", schema);
                        changed = true;
                    }
                }
                if (changed) {
                    return objectMapper.writeValueAsString(root);
                }
            }
            return configJson;
        } catch (JacksonException e) {
            // 解析失败不影响主流程，返回原配置
            return configJson;
        }
    }

    /**
     * 确保配置 JSON 中 Jdbc sink 节点的 database 与 schema 同值（仅 Oracle 目标调用）
     * <p>
     * SeaTunnel 2.3.13 JDBC Sink 在 generate_sink_sql=true 时，校验器强制要求 database 键存在，
     * 否则初始化失败报 "Unable to create a sink for identifier 'Jdbc'"；且 save mode handler
     * 依赖 database 非空才生效（JdbcSink#getCatalog 对空白值直接返回 empty）。写入 SQL 由
     * OracleDialect#tableIdentifier 生成，只使用含 schema 的两段表名，database 参数被忽略，
     * 故与 schema 同值即可。兼容旧任务配置（database 缺失、空白或与 schema 不一致），统一对齐。
     * </p>
     *
     * @param configJson     配置 JSON 字符串
     * @param fallbackSchema schema 兜底值（节点自身缺失或空白 schema 时使用，已规整大写）
     * @return 对齐 database 后的配置 JSON 字符串，解析失败时返回原值
     */
    private String ensureSinkDatabase(String configJson, String fallbackSchema) {
        try {
            ObjectNode root = (ObjectNode) objectMapper.readTree(configJson);
            JsonNode sinkArray = root.get("sink");
            boolean changed = false;
            if (sinkArray != null && sinkArray.isArray()) {
                for (JsonNode item : sinkArray) {
                    if (!item.isObject() || !"Jdbc".equalsIgnoreCase(item.path("plugin_name")
                        .asText())) {
                        continue;
                    }
                    ObjectNode sinkNode = (ObjectNode) item;
                    String schema = sinkNode.path("schema").asText("");
                    if (schema.isBlank() && fallbackSchema != null && !fallbackSchema.isBlank()) {
                        schema = fallbackSchema;
                        sinkNode.put("schema", schema);
                        changed = true;
                    }
                    if (!schema.isBlank() && !schema.equals(sinkNode.path("database").asText(""))) {
                        sinkNode.put("database", schema);
                        changed = true;
                    }
                }
            }
            return changed ? objectMapper.writeValueAsString(root) : configJson;
        } catch (JacksonException e) {
            // 解析失败不影响主流程，返回原配置
            return configJson;
        }
    }

    /**
     * 收敛达梦 Jdbc sink 的 schema save mode，避免引擎调用不支持的建库操作
     * <p>
     * SeaTunnel 2.3.13 的 Jdbc sink 缺省 schema_save_mode=CREATE_SCHEMA_WHEN_NOT_EXIST，
     * 建表前会调用 catalog.databaseExists，未命中即 createDatabase；达梦 catalog 的
     * createDatabaseInternal 直接抛 UnsupportedOperationException，提交报
     * API-09 Handle save mode failed。CREATE_SCHEMA_WHEN_NOT_EXIST 与 RECREATE_SCHEMA
     * 两个取值都会走到该分支，而达梦 schema 即数据库用户，只能由平台 DDL 能力预先创建，
     * 故统一收敛为 IGNORE；用户显式配置的 IGNORE、ERROR_WHEN_SCHEMA_NOT_EXIST 保持不变。
     * </p>
     *
     * @param configJson 配置 JSON 字符串
     * @return 收敛后的配置 JSON 字符串，解析失败时返回原值
     */
    private String applyDamengSchemaSaveMode(String configJson) {
        try {
            ObjectNode root = (ObjectNode) objectMapper.readTree(configJson);
            JsonNode sinkArray = root.get("sink");
            boolean changed = false;
            if (sinkArray != null && sinkArray.isArray()) {
                for (JsonNode item : sinkArray) {
                    if (!item.isObject() || !"Jdbc".equalsIgnoreCase(item.path("plugin_name")
                        .asText())) {
                        continue;
                    }
                    ObjectNode sinkNode = (ObjectNode) item;
                    String schemaSaveMode = sinkNode.path("schema_save_mode").asText("");
                    if (schemaSaveMode.isBlank()
                        || "CREATE_SCHEMA_WHEN_NOT_EXIST".equalsIgnoreCase(schemaSaveMode)
                        || "RECREATE_SCHEMA".equalsIgnoreCase(schemaSaveMode)) {
                        sinkNode.put("schema_save_mode", "IGNORE");
                        changed = true;
                    }
                }
            }
            return changed ? objectMapper.writeValueAsString(root) : configJson;
        } catch (JacksonException e) {
            // 解析失败不影响主流程，返回原配置
            return configJson;
        }
    }

    /**
     * 构建目标连接器骨架节点
     *
     * @param sinkNode  目标节点 ObjectNode
     * @param sinkType  目标连接器类型
     * @param writeMode 写入方式（可为空，决定 sink 是否加 truncate/upsert/append 参数）
     */
    private void buildSinkSkeleton(ObjectNode sinkNode, String sinkType,
        EtlWriteModeEnum writeMode) {
        sinkNode.put("plugin_input", "source_table");
        if (sinkType == null || sinkType.isBlank()) {
            sinkType = "Jdbc";
        }
        sinkNode.put("plugin_name", sinkType);
        switch (sinkType) {
            case "Jdbc" -> {
                sinkNode.put("url", "jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}");
                sinkNode.put("driver", "${sinkDriver}");
                sinkNode.put("username", "${sinkUsername}");
                sinkNode.put("password", "${sinkPassword}");
                sinkNode.put("database", "${sinkDatabase}");
                sinkNode.put("table", "${sinkTable}");
                // Oracle 等库需要 schema 限定表存在性判断；非 Oracle 渲染为空串会被 SeaTunnel 忽略
                sinkNode.put("schema", "${sinkSchema}");
                sinkNode.put("generate_sink_sql", true);
                // 根据写入方式追加 sink 参数
                if (writeMode == null || writeMode == EtlWriteModeEnum.TRUNCATE_INSERT) {
                    // 清空后插入
                    sinkNode.put("data_save_mode", "DROP_DATA");
                } else if (writeMode == EtlWriteModeEnum.INSERT) {
                    // 追加写入
                    sinkNode.put("data_save_mode", "APPEND_DATA");
                } else if (writeMode == EtlWriteModeEnum.UPSERT) {
                    // 更新或插入：基于主键判断存在则更新、不存在则插入
                    sinkNode.putArray("primary_keys").add("${sinkPrimaryKey}");
                    sinkNode.put("enable_upsert", true);
                }
            }
            case "Kafka" -> {
                sinkNode.put("topic", "${kafkaTopic}");
                sinkNode.put("bootstrap.servers", "${kafkaBrokers}");
                sinkNode.put("format", "json");
            }
            case "Console" -> {
                // Console 无额外参数
            }
            case "Elasticsearch" -> {
                sinkNode.putArray("hosts").add("${esHost}");
                sinkNode.put("index", "${sinkTable}");
            }
            case "File" -> {
                sinkNode.put("path", "${sinkFilePath}");
                sinkNode.put("format", "csv");
            }
            default -> {
                // 未知连接器类型，只保留 plugin_name，用户自行补充
            }
        }
    }

    /**
     * 根据源数据库类型推断 SeaTunnel CDC 连接器名称
     *
     * @param sourceDbType 源数据库类型值（mysql/oracle/postgresql/dameng/kingbase/opengauss/sqlserver）
     * @return CDC 连接器名称，未知类型默认返回 MySQL-CDC
     */
    private String resolveCdcPluginName(String sourceDbType) {
        if (sourceDbType == null || sourceDbType.isBlank()) {
            return "MySQL-CDC";
        }
        return switch (sourceDbType.toLowerCase()) {
            case "oracle", "dameng" -> "Oracle-CDC";
            case "postgresql", "kingbase", "opengauss" -> "Postgres-CDC";
            case "sqlserver" -> "SQLServer-CDC";
            default -> "MySQL-CDC";
        };
    }

    /**
     * 收集渲染结果中残留的未替换占位符名称
     *
     * @param renderedConfigJson 渲染后的配置 JSON
     * @return 未替换占位符名列表（无残留时返回空列表）
     */
    @Override
    public List<String> findUnresolvedPlaceholders(String renderedConfigJson) {
        if (renderedConfigJson == null || renderedConfigJson.isBlank()) {
            return List.of();
        }
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(renderedConfigJson);
        Set<String> missing = new LinkedHashSet<>();
        while (matcher.find()) {
            missing.add(matcher.group(1));
        }
        return new ArrayList<>(missing);
    }

    /**
     * 校验渲染结果中是否残留未替换的占位符
     * <p>
     * 占位符残留说明连接信息缺失（数据源未绑定、扩展配置未填写或连接器参数缺失），
     * 在发布/预览阶段直接拦截，错误信息中列出全部缺失的占位符名，便于用户逐项补齐。
     * </p>
     *
     * @param renderedConfigJson 渲染后的配置 JSON
     * @param jobName            任务名称（用于错误提示）
     */
    @Override
    public void validateNoUnresolvedPlaceholders(String renderedConfigJson, String jobName) {
        List<String> missing = findUnresolvedPlaceholders(renderedConfigJson);
        if (missing.isEmpty()) {
            return;
        }
        throw new BadRequestException("任务 [" + (jobName == null ? "" : jobName)
            + "] 的配置存在未替换的占位符：" + String.join("、", missing)
            + "。请检查数据源连接信息（非 JDBC 连接器需填写扩展配置）或连接器参数是否完整。");
    }

    /**
     * 判断渲染配置中的 source/sink 节点是否为 JDBC 家族连接器
     *
     * @param node           source/sink 节点
     * @param defaultJdbc    节点未声明 plugin_name 时是否按 JDBC 处理
     * @return true：JDBC 家族（Jdbc 或 -CDC），可执行 table/query/data_save_mode 等 JDBC 专属调整
     */
    private boolean isJdbcFamilyNode(JsonNode node, boolean defaultJdbc) {
        if (node == null || !node.hasNonNull("plugin_name")) {
            return defaultJdbc;
        }
        return EtlConnectorUtils.isJdbcFamily(node.get("plugin_name").asText());
    }
}
