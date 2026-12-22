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

package top.continew.admin.etl.util;

import cn.hutool.core.util.StrUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ETL 连接器类型与数据源适配工具
 *
 * <p>
 * 统一收口「连接器类型」与「数据源」之间的映射关系：
 * <ul>
 * <li>连接器属于 JDBC 家族（Jdbc、各类 -CDC）还是非 JDBC 连接器（Kafka、File、Http、Elasticsearch、RabbitMQ）</li>
 * <li>连接器是否需要绑定数据源（仅 Console 不需要）</li>
 * <li>连接器允许绑定的数据源 dbType 列表（用于前端下拉过滤，避免 Kafka 连接器选到 MySQL 数据源）</li>
 * <li>非 JDBC 连接信息（ext_config_json）的解析</li>
 * <li>支持的连接器目录（源/目标/转换），供连接器管理页与类型查询接口共用</li>
 * </ul>
 * </p>
 *
 * @author continew
 * @since 2026/9/14
 */
public final class EtlConnectorUtils {

    /**
     * 全部数据源类型值（含非 JDBC 类型）
     */
    private static final List<String> DB_TYPES = List.of("oracle", "dameng", "mysql", "postgresql",
        "sqlserver", "kingbase", "opengauss", "kafka", "elasticsearch", "file", "http", "rabbitmq");

    /**
     * JDBC 家族数据源类型值（可作为 Jdbc 及各类 -CDC 连接器的数据源）
     */
    private static final List<String> JDBC_DB_TYPES = List.of("oracle", "dameng", "mysql",
        "postgresql", "sqlserver", "kingbase", "opengauss");

    /**
     * 支持的源连接器
     */
    private static final List<String> SOURCE_PLUGINS = List.of("Jdbc", // 批量/流处理通用源
        "File", // 文件（CSV/JSON）
        "Kafka", // 消息队列
        "RabbitMQ", // 消息队列
        "Http", // HTTP 接口
        "MySQL-CDC", "Oracle-CDC", "Postgres-CDC" // CDC 增量同步源
    );

    /**
     * 支持的目标连接器
     */
    private static final List<String> SINK_PLUGINS = List.of("Jdbc", // 批量/流处理通用目标
        "Kafka", // 消息队列
        "Console", // 控制台输出（调试用）
        "Elasticsearch", // ES 写入
        "File" // 文件写入
    );

    /**
     * 支持的转换器
     */
    private static final List<String> TRANSFORM_PLUGINS = List.of("FieldMapper", // 字段映射
        "Filter", // 过滤
        "Replace", // 替换
        "Sql" // SQL 转换
    );

    /**
     * 无需绑定数据源的连接器类型
     * <p>
     * 仅 Console（调试输出）无连接信息；File/Http 的连接信息（路径、接口地址）存放在
     * file/http 类型数据源的 ext_config_json 中，因此仍需要绑定数据源。
     * </p>
     */
    private static final Set<String> NO_DATASOURCE_CONNECTORS = Set.of("Console");

    /**
     * 连接器类型 → 允许绑定的数据源 dbType 列表
     */
    private static final Map<String, List<String>> CONNECTOR_DB_TYPES = new LinkedHashMap<>();

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    static {
        CONNECTOR_DB_TYPES.put("Jdbc", JDBC_DB_TYPES);
        CONNECTOR_DB_TYPES.put("MySQL-CDC", JDBC_DB_TYPES);
        CONNECTOR_DB_TYPES.put("Oracle-CDC", JDBC_DB_TYPES);
        CONNECTOR_DB_TYPES.put("Postgres-CDC", JDBC_DB_TYPES);
        CONNECTOR_DB_TYPES.put("SQLServer-CDC", JDBC_DB_TYPES);
        CONNECTOR_DB_TYPES.put("MongoDB-CDC", JDBC_DB_TYPES);
        CONNECTOR_DB_TYPES.put("Kafka", List.of("kafka"));
        CONNECTOR_DB_TYPES.put("RabbitMQ", List.of("rabbitmq"));
        CONNECTOR_DB_TYPES.put("Elasticsearch", List.of("elasticsearch"));
        CONNECTOR_DB_TYPES.put("File", List.of("file"));
        CONNECTOR_DB_TYPES.put("Http", List.of("http"));
        CONNECTOR_DB_TYPES.put("Console", List.of());
    }

    private EtlConnectorUtils() {
    }

    /**
     * 是否为 CDC 连接器
     *
     * @param connectorType 连接器类型
     * @return true：CDC 连接器
     */
    public static boolean isCdcConnector(String connectorType) {
        return connectorType != null && connectorType.endsWith("-CDC");
    }

    /**
     * 是否为 JDBC 家族连接器（Jdbc 或 CDC）
     * <p>
     * 仅 JDBC 家族支持 table/query/data_save_mode/primary_keys 等参数，
     * 非 JDBC 连接器在渲染时需跳过这些 JDBC 专属调整。
     * </p>
     *
     * @param connectorType 连接器类型
     * @return true：JDBC 家族连接器
     */
    public static boolean isJdbcFamily(String connectorType) {
        if (StrUtil.isBlank(connectorType)) {
            return false;
        }
        return "Jdbc".equalsIgnoreCase(connectorType) || isCdcConnector(connectorType);
    }

    /**
     * 连接器是否需要绑定数据源
     *
     * @param connectorType 连接器类型
     * @return true：需要绑定数据源；false：Console 无需数据源
     */
    public static boolean needsDatasource(String connectorType) {
        if (StrUtil.isBlank(connectorType)) {
            return true;
        }
        return !NO_DATASOURCE_CONNECTORS.contains(connectorType);
    }

    /**
     * 查询全部数据源类型值（含非 JDBC 类型）
     *
     * @return dbType 值列表
     */
    public static List<String> dbTypes() {
        return new ArrayList<>(DB_TYPES);
    }

    /**
     * 查询 JDBC 家族数据源类型值
     *
     * @return dbType 值列表
     */
    public static List<String> jdbcDbTypes() {
        return new ArrayList<>(JDBC_DB_TYPES);
    }

    /**
     * 查询指定类型的连接器目录
     *
     * @param pluginType 连接器类型（source/sink/transform）
     * @return 连接器名称列表，未知类型返回空列表
     */
    public static List<String> plugins(String pluginType) {
        if (StrUtil.isBlank(pluginType)) {
            return List.of();
        }
        return switch (pluginType.toLowerCase()) {
            case "source" -> SOURCE_PLUGINS;
            case "sink" -> SINK_PLUGINS;
            case "transform" -> TRANSFORM_PLUGINS;
            default -> List.of();
        };
    }

    /**
     * 按「源 → 目标 → 转换」顺序构建全部连接器目录
     *
     * @return 连接器类型（source/sink/transform）到连接器名称列表的有序映射
     */
    public static Map<String, List<String>> connectorCatalog() {
        Map<String, List<String>> catalog = new LinkedHashMap<>();
        catalog.put("source", SOURCE_PLUGINS);
        catalog.put("sink", SINK_PLUGINS);
        catalog.put("transform", TRANSFORM_PLUGINS);
        return catalog;
    }

    /**
     * 查询连接器允许绑定的数据源 dbType 列表
     *
     * @param connectorType 连接器类型
     * @return dbType 值列表，未知连接器返回空列表（不限制）
     */
    public static List<String> allowedDatasourceDbTypes(String connectorType) {
        if (StrUtil.isBlank(connectorType)) {
            return List.of();
        }
        return CONNECTOR_DB_TYPES.getOrDefault(connectorType, List.of());
    }

    /**
     * 构建「连接器类型 → 允许绑定的数据源 dbType」映射（供前端下拉过滤）
     *
     * @return 连接器类型到 dbType 列表的映射
     */
    public static Map<String, List<String>> connectorDbTypeMapping() {
        return new LinkedHashMap<>(CONNECTOR_DB_TYPES);
    }

    /**
     * 解析数据源扩展配置 JSON
     *
     * @param extConfigJson 扩展配置 JSON 字符串（可为空）
     * @return 解析后的键值映射，为空或解析失败时返回空 Map
     */
    public static Map<String, Object> parseExtConfig(String extConfigJson) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (StrUtil.isBlank(extConfigJson)) {
            return result;
        }
        try {
            JsonNode node = OBJECT_MAPPER.readTree(extConfigJson);
            if (node != null && node.isObject()) {
                node.properties().forEach(entry -> {
                    JsonNode value = entry.getValue();
                    if (value == null || value.isNull()) {
                        return;
                    }
                    if (value.isArray()) {
                        List<String> items = new ArrayList<>();
                        value.forEach(item -> items.add(item.asText()));
                        result.put(entry.getKey(), items);
                    } else {
                        result.put(entry.getKey(), value.asText());
                    }
                });
            }
        } catch (Exception ignored) {
            // 扩展配置非法 JSON 时按空配置处理，由渲染层占位符校验提示缺失项
        }
        return result;
    }

    /**
     * 从扩展配置中按多个候选 key 取值
     * <p>
     * 兼容不同用户填写的 key 命名风格（如 hosts / host / hostList）。
     * </p>
     *
     * @param extConfig 扩展配置映射
     * @param keys      候选 key（按顺序取第一个非空值）
     * @return 字符串值，未找到时返回 null
     */
    public static String extValue(Map<String, Object> extConfig, String... keys) {
        if (extConfig == null || extConfig.isEmpty()) {
            return null;
        }
        for (String key : keys) {
            Object value = extConfig.get(key);
            if (value == null) {
                continue;
            }
            String text;
            if (value instanceof List<?> list) {
                text = list.isEmpty() ? null : String.valueOf(list.get(0));
            } else {
                text = String.valueOf(value);
            }
            if (StrUtil.isNotBlank(text)) {
                return text;
            }
        }
        return null;
    }

    /**
     * 判断数据源 dbType 是否属于 JDBC 家族
     *
     * @param dbTypeValue 数据源 dbType 值（如 mysql、kafka）
     * @return true：JDBC 数据库类型
     */
    public static boolean isJdbcDbType(String dbTypeValue) {
        return dbTypeValue != null && JDBC_DB_TYPES.contains(dbTypeValue.toLowerCase());
    }

    /**
     * 构建非 JDBC 连接器扩展配置字段说明
     * <p>
     * 供前端数据源表单动态渲染：每个 dbType 对应的字段列表，字段项包含
     * key（ext_config_json 中的键名）、label（显示名）、required（是否必填）、placeholder（输入提示）。
     * </p>
     *
     * @return dbType 到字段定义列表的映射
     */
    public static Map<String, List<Map<String, Object>>> nonJdbcExtFields() {
        Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
        result.put("kafka", List.of(field("brokers", "Kafka 集群地址", true, "127.0.0.1:9092"),
            field("topic", "Topic（默认主题，可在任务中覆盖）", false, "my-topic"), field("consumerGroup",
                "消费者组", false, "continew-etl"),
            field("format", "消息格式", false, "json")));
        result.put("elasticsearch", List.of(field("hosts", "ES 地址", true,
            "http://127.0.0.1:9200"), field("username", "用户名", false, ""),
            field("password", "密码", false,
                "")));
        result.put("file", List.of(field("path", "文件路径", true, "/data/etl/input"), field("format",
            "文件格式（csv/json）", false, "csv")));
        result.put("http", List.of(field("url", "请求地址", true, "http://api.example.com/data"),
            field("method", "请求方法", false, "GET"), field("headers", "请求头 JSON", false, "{}")));
        result.put("rabbitmq", List.of(field("host", "RabbitMQ 主机", true, "127.0.0.1"), field(
            "port", "端口", false, "5672"), field("username", "用户名", false, "guest"),
            field("password",
                "密码", false, ""),
            field("queue", "队列名", true, "etl-queue"), field("virtualHost",
                "Virtual Host", false, "/")));
        return result;
    }

    /**
     * 构建单个扩展配置字段定义
     *
     * @param key         ext_config_json 中的键名
     * @param label       显示名
     * @param required    是否必填
     * @param placeholder 输入提示
     * @return 字段定义映射
     */
    private static Map<String, Object> field(String key, String label, boolean required,
        String placeholder) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("key", key);
        item.put("label", label);
        item.put("required", required);
        item.put("placeholder", placeholder);
        return item;
    }
}
