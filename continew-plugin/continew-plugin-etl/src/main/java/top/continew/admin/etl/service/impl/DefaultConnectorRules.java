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

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 连接器默认规则（SeaTunnel 引擎不可达时的降级方案）
 *
 * <p>
 * 当 SeaTunnel 引擎 /option-rules 接口不可用时，提供常见连接器的标准配置字段。
 * </p>
 *
 * @author continew
 * @since 2026/7/23
 */
public final class DefaultConnectorRules {

    private DefaultConnectorRules() {
    }

    /**
     * 获取连接器默认规则 JSON 字符串
     *
     * @param objectMapper Jackson ObjectMapper
     * @param pluginType   插件类型（source/sink）
     * @param pluginName   连接器名称
     * @return optionRules JSON 字符串
     */
    public static String getOptionRulesJson(ObjectMapper objectMapper, String pluginType,
        String pluginName) {
        List<Map<String, Object>> rules = switch (pluginName) {
            case "Jdbc" -> buildJdbcRules();
            case "MySQL-CDC" -> buildMySqlCdcRules();
            case "Postgres-CDC" -> buildPostgresCdcRules();
            case "Oracle-CDC" -> buildOracleCdcRules();
            case "File" -> buildFileRules(pluginType);
            case "Kafka" -> buildKafkaRules(pluginType);
            case "RabbitMQ" -> buildRabbitMqRules();
            case "Http" -> buildHttpRules();
            case "Elasticsearch" -> buildElasticsearchRules();
            default -> List.of();
        };

        try {
            return objectMapper.writeValueAsString(Map.of("optionRules", rules, "versionTag", ""));
        } catch (JacksonException e) {
            throw new RuntimeException("构建连接器默认规则失败", e);
        }
    }

    /**
     * JDBC 连接器规则
     *
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildJdbcRules() {
        return List
            .of(rule("url", "jdbc", true, null,
                "JDBC URL，如 jdbc:mysql://192.168.1.100:3306/database", 0),
                rule("driver", "input", true, null, "数据库驱动类名", 1),
                rule("username", "input", true, null, "数据库用户名", 2),
                rule("password", "password", true, null, "数据库密码", 3),
                rule("query", "text", false, null, "自定义查询 SQL", 4),
                rule("fetchSize", "number", false, 5000, "单次 Fetch Size", 5),
                rule("retryTimes", "number", false, 3, "重连次数", 6),
                rule("retryInterval", "number", false, 1000, "重连间隔(ms)", 7));
    }

    /**
     * MySQL-CDC 连接器规则
     *
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildMySqlCdcRules() {
        List<Map<String, Object>> startupModes = List.of(
            Map.of("label", "初始全量+增量", "value", "initial"), Map
                .of("label", "仅增量（最新位点）", "value", "latest"),
            Map.of("label", "最早位点", "value", "earliest"));
        return List
            .of(rule("hostname", "input", true, null, "MySQL 主机地址", 0),
                rule("port", "number", true, 3306, "MySQL 端口", 1),
                rule("username", "input", true, null, "数据库用户名", 2),
                rule("password", "password", true, null, "数据库密码", 3),
                rule("database-name", "input", true, null, "监听的数据库名", 4),
                rule("table-name", "input", false, null, "监听的表名（可选，支持正则）", 5),
                rule("server-id", "number", false, null, "复制 ID（单表填写，多表模式自动分配不重复值）", 6),
                rule("server-time-zone", "input", false, "Asia/Shanghai", "时区", 7),
                ruleWithSelectOptions("startup.mode", "select", false, "initial",
                    "启动模式（initial=先全量再增量，latest=仅增量）", 8, startupModes),
                rule("heartbeat-interval", "input", false, "10s", "心跳间隔（可选）", 9));
    }

    /**
     * PostgreSQL-CDC 连接器规则
     *
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildPostgresCdcRules() {
        List<Map<String, Object>> plugins =
            List.of(Map.of("label", "DecoderNativeWal", "value", "decoderproto"), Map
                .of("label", "OutputPluginXlogdump", "value", "pgoutput"));
        return List
            .of(rule("hostname", "input", true, null, "PostgreSQL 主机地址", 0),
                rule("port", "number", true, 5432, "PostgreSQL 端口", 1),
                rule("username", "input", true, null, "数据库用户名", 2),
                rule("password", "password", true, null, "数据库密码", 3),
                rule("database-name", "input", true, null, "监听的数据库名", 4),
                rule("schema-names", "input", true, null, "监听的 Schema 列表（逗号分隔）", 5),
                rule("table-names", "input", false, null, "监听的表名列表", 6),
                rule("slot-name", "input", true, null, "Decoding Slot Name", 7),
                ruleWithSelectOptions("plugin-name", "select", false, "pgoutput", "解码插件", 8,
                    plugins));
    }

    /**
     * Oracle-CDC 连接器规则
     *
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildOracleCdcRules() {
        List<Map<String, Object>> modes =
            List.of(Map.of("label", "初始全量+增量", "value", "initial"), Map
                .of("label", "仅增量", "value", "schema_only"));
        return List
            .of(rule("hostname", "input", true, null, "Oracle 主机地址", 0),
                rule("port", "number", true, 1521, "Oracle 端口", 1),
                rule("username", "input", true, null, "数据库用户名", 2),
                rule("password", "password", true, null, "数据库密码", 3),
                rule("database-name", "input", true, null, "数据库 SID", 4),
                rule("schema-name", "input", true, null, "监听的 Schema", 5),
                rule("table-name", "input", false, null, "监听的表名", 6),
                rule("connection-check-retries-time", "number", false, 10, "连接重试次数", 7),
                ruleWithSelectOptions("debezium.snapshot.mode", "select", false, "always", "快照模式",
                    8, modes));
    }

    /**
     * File 连接器规则
     *
     * @param pluginType 插件类型（source/sink）
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildFileRules(String pluginType) {
        if ("source".equals(pluginType)) {
            List<Map<String, Object>> formats = List.of(Map.of("label", "CSV", "value", "csv"), Map
                .of("label", "JSON", "value", "json"),
                Map.of("label", "Parquet", "value", "parquet"), Map
                    .of("label", "ORC", "value", "orc"),
                Map.of("label", "Text", "value", "text"));
            return List
                .of(rule("files", "file-picker", true, null, "文件路径（支持 glob，如 /data/*.csv）", 0),
                    ruleWithSelectOptions("format", "select", true, "csv", "文件格式", 1, formats),
                    rule("field_delimiter", "input", false, ",", "字段分隔符（CSV 用）", 2),
                    rule("skip_first_line", "boolean", false, false, "跳过首行（表头）", 3),
                    rule("path_pattern", "input", false, null, "路径匹配模式（正则）", 4));
        }
        // sink
        List<Map<String, Object>> sinkFormats = List.of(Map.of("label", "CSV", "value", "csv"), Map
            .of("label", "JSON", "value", "json"));
        return List
            .of(rule("path", "input", true, null, "输出文件路径", 0),
                ruleWithSelectOptions("format", "select", true, "csv", "输出格式", 1, sinkFormats),
                rule("field_delimiter", "input", false, ",", "字段分隔符", 2),
                rule("header", "boolean", false, false, "写入表头", 3));
    }

    /**
     * Kafka 连接器规则
     *
     * @param pluginType 插件类型（source/sink）
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildKafkaRules(String pluginType) {
        if ("source".equals(pluginType)) {
            List<Map<String, Object>> dataFormats = List.of(
                Map.of("label", "JSON", "value", "json"), Map
                    .of("label", "CSV", "value", "csv"),
                Map.of("label", "Protocol Buffer", "value", "protobuf"));
            List<Map<String, Object>> startModes = List.of(
                Map.of("label", "最新偏移", "value", "LATEST_OFFSET"), Map
                    .of("label", "指定偏移", "value", "SPECIFIC_OFFSETS"),
                Map.of("label", "组偏移", "value", "GROUP_OFFSETS"));
            return List
                .of(rule("bootstrap_servers", "input", true, null,
                    "Kafka Broker 地址（如 192.168.1.100:9092）", 0),
                    rule("topic", "input", true, null, "订阅 Topic", 1),
                    rule("group_id", "input", true, null, "Consumer Group ID", 2),
                    ruleWithSelectOptions("format", "select", true, "json", "数据格式", 3, dataFormats),
                    ruleWithSelectOptions("start_mode", "select", false, "GROUP_OFFSETS", "消费起始位置",
                        4, startModes));
        }
        // sink
        List<Map<String, Object>> sinkFormats =
            List.of(Map.of("label", "JSON", "value", "json"), Map
                .of("label", "CSV", "value", "csv"));
        return List
            .of(rule("bootstrap_servers", "input", true, null, "Kafka Broker 地址", 0),
                rule("topic", "input", true, null, "发布 Topic", 1),
                ruleWithSelectOptions("format", "select", true, "json", "数据格式", 2, sinkFormats));
    }

    /**
     * RabbitMQ 连接器规则
     *
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildRabbitMqRules() {
        List<Map<String, Object>> formats = List.of(Map.of("label", "JSON", "value", "json"), Map
            .of("label", "CSV", "value", "csv"));
        return List
            .of(rule("host", "input", true, null, "RabbitMQ 主机地址", 0),
                rule("port", "number", true, 5672, "RabbitMQ 端口", 1),
                rule("virtual_host", "input", false, "/", "Virtual Host", 2),
                rule("username", "input", true, null, "用户名", 3),
                rule("password", "password", true, null, "密码", 4),
                rule("queue_name", "input", true, null, "队列名称", 5),
                ruleWithSelectOptions("format", "select", true, "json", "数据格式", 6, formats));
    }

    /**
     * Http 连接器规则
     *
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildHttpRules() {
        List<Map<String, Object>> methods = List.of(Map.of("label", "GET", "value", "GET"), Map
            .of("label", "POST", "value", "POST"));
        List<Map<String, Object>> formats = List.of(Map.of("label", "JSON", "value", "json"), Map
            .of("label", "CSV", "value", "csv"));
        return List
            .of(rule("url", "input", true, null, "HTTP 请求地址", 0),
                ruleWithSelectOptions("method", "select", true, "GET", "HTTP 方法", 1, methods),
                ruleWithSelectOptions("format", "select", true, "json", "数据格式", 2, formats),
                rule("headers", "text", false, null, "请求头（JSON，可选）", 3),
                rule("page_size", "number", false, 100, "每页大小", 4));
    }

    /**
     * Elasticsearch 连接器规则
     *
     * @return 规则列表
     */
    private static List<Map<String, Object>> buildElasticsearchRules() {
        List<Map<String, Object>> formats = List.of(Map.of("label", "JSON", "value", "json"));
        return List
            .of(rule("hosts", "input", true, null, "ES 节点地址（如 http://192.168.1.100:9200）", 0),
                rule("index", "input", true, null, "目标索引名", 1),
                rule("username", "input", false, null, "用户名（可选）", 2),
                rule("password", "password", false, null, "密码（可选）", 3),
                ruleWithSelectOptions("format", "select", false, "json", "数据格式", 4, formats),
                rule("bulk_flush_max_actions", "number", false, 1000, "批量刷新最大操作数", 5));
    }

    /**
     * 构建无选项的规则
     *
     * @param field        字段名
     * @param type         控件类型
     * @param required     是否必填
     * @param defaultValue 默认值
     * @param description  说明
     * @param order        排序号
     * @return 规则定义
     */
    private static Map<String, Object> rule(String field,
        String type,
        boolean required,
        Object defaultValue,
        String description,
        int order) {
        Map<String, Object> map = new HashMap<>();
        map.put("field", field);
        map.put("type", type);
        map.put("required", required);
        map.put("defaultValue", defaultValue);
        map.put("description", description);
        map.put("order", order);
        return map;
    }

    /**
     * 构建带 select 选项的规则
     *
     * @param field        字段名
     * @param type         控件类型
     * @param required     是否必填
     * @param defaultValue 默认值
     * @param description  说明
     * @param order        排序号
     * @param options      可选项
     * @return 规则定义
     */
    private static Map<String, Object> ruleWithSelectOptions(String field,
        String type,
        boolean required,
        Object defaultValue,
        String description,
        int order,
        List<Map<String, Object>> options) {
        Map<String, Object> map = rule(field, type, required, defaultValue, description, order);
        map.put("options", options);
        return map;
    }
}
