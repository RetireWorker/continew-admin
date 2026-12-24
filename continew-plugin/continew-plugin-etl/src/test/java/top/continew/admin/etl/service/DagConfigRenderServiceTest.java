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

package top.continew.admin.etl.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.resp.DagValidationResult;
import top.continew.admin.etl.service.impl.DagConfigRenderServiceImpl;

import java.util.HashMap;
import java.util.Map;

/**
 * DAG 配置渲染服务测试
 *
 * <p>
 * 验证 DAG 画布 JSON 到 SeaTunnel 配置 JSON 的渲染逻辑：
 * 拓扑排序、plugin_input/output 串联、数据源注入、CDC/UPSERT/TRUNCATE 特殊处理、校验规则。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
class DagConfigRenderServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 构造 mock 数据源 Mapper，datasourceId=1 返回 MySQL 数据源
     *
     * @return mock 的 EtlDataSourceMapper
     */
    private EtlDataSourceMapper mockDataSourceMapper() {
        EtlDataSourceMapper mapper = mock(EtlDataSourceMapper.class);
        EtlDataSourceDO ds = new EtlDataSourceDO();
        ds.setId(1L);
        ds.setDbType(EtlDbTypeEnum.MYSQL);
        ds.setHost("127.0.0.1");
        ds.setPort(3306);
        ds.setDatabaseName("test_db");
        ds.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/test_db");
        ds.setUsername("root");
        ds.setPassword("pwd123");
        ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
        when(mapper.selectById(anyLong())).thenReturn(ds);
        return mapper;
    }

    /**
     * 构造 mock 数据源 Mapper，datasourceId=1 返回达梦数据源（schemaName 故意使用小写）
     *
     * @return mock 的 EtlDataSourceMapper
     */
    private EtlDataSourceMapper mockDamengDataSourceMapper() {
        EtlDataSourceMapper mapper = mock(EtlDataSourceMapper.class);
        EtlDataSourceDO ds = new EtlDataSourceDO();
        ds.setId(1L);
        ds.setDbType(EtlDbTypeEnum.DAMENG);
        ds.setHost("127.0.0.1");
        ds.setPort(5236);
        ds.setDatabaseName("APP");
        ds.setSchemaName("app");
        ds.setJdbcUrl("jdbc:dm://127.0.0.1:5236/APP");
        ds.setUsername("SYSDBA");
        ds.setPassword("pwd123");
        ds.setDriverClassName("dm.jdbc.driver.DmDriver");
        when(mapper.selectById(anyLong())).thenReturn(ds);
        return mapper;
    }

    /**
     * 构造 mock 数据源 Mapper：datasourceId=1 为 MySQL 源库，datasourceId=2 为达梦目标库
     *
     * @return mock 的 EtlDataSourceMapper
     */
    private EtlDataSourceMapper mockMysqlToDamengDataSourceMapper() {
        EtlDataSourceMapper mapper = mock(EtlDataSourceMapper.class);
        EtlDataSourceDO source = new EtlDataSourceDO();
        source.setId(1L);
        source.setDbType(EtlDbTypeEnum.MYSQL);
        source.setHost("127.0.0.1");
        source.setPort(3306);
        source.setDatabaseName("WHTYQZ");
        source.setJdbcUrl("jdbc:mysql://127.0.0.1:3306/WHTYQZ");
        source.setUsername("root");
        source.setPassword("pwd123");
        source.setDriverClassName("com.mysql.cj.jdbc.Driver");
        when(mapper.selectById(1L)).thenReturn(source);

        EtlDataSourceDO sink = new EtlDataSourceDO();
        sink.setId(2L);
        sink.setDbType(EtlDbTypeEnum.DAMENG);
        sink.setHost("127.0.0.1");
        sink.setPort(5236);
        sink.setDatabaseName("SZZK_WUHAN_STYJRSWJ");
        sink.setSchemaName("szzk_wuhan_styjrswj");
        sink.setJdbcUrl("jdbc:dm://127.0.0.1:5236/SZZK_WUHAN_STYJRSWJ");
        sink.setUsername("SZZK_WUHAN_STYJRSWJ");
        sink.setPassword("pwd123");
        sink.setDriverClassName("dm.jdbc.driver.DmDriver");
        when(mapper.selectById(2L)).thenReturn(sink);
        return mapper;
    }

    /**
     * 构造简单的单 Source -> 单 Sink DAG JSON
     *
     * @return DAG JSON 字符串
     */
    private String simpleDagJson() {
        return """
            {
              "nodes": [
                {
                  "id": "src_1",
                  "kind": "SOURCE",
                  "pluginName": "Jdbc",
                  "label": "源表",
                  "config": { "query": "SELECT * FROM users" },
                  "datasourceId": 1
                },
                {
                  "id": "sink_1",
                  "kind": "SINK",
                  "pluginName": "Jdbc",
                  "label": "目标表",
                  "config": { "table": "users_sink" },
                  "datasourceId": 1
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "sink_1" }
              ]
            }
            """;
    }

    /**
     * 验证渲染时补齐 env 元数据和审计信息
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldRenderEnvAndMetadataWhenDagIsValid() throws Exception {
        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        Map<String, String> placeholders = new HashMap<>();
        String rendered = service.render("JOB_DAG_TEST", 10L, 3, simpleDagJson(), placeholders);
        JsonNode root = objectMapper.readTree(rendered);

        assertEquals("JOB_DAG_TEST", root.path("env").path("job.name").asText());
        assertEquals("BATCH", root.path("env").path("job.mode").asText());
        assertEquals(10L, root.path("_continew").path("jobId").asLong());
        assertEquals(3, root.path("_continew").path("versionNo").asInt());
        assertEquals("DAG", root.path("_continew").path("editorMode").asText());
    }

    /**
     * 验证 Source 和 Sink 节点正确串联 plugin_input/plugin_output
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldWirePluginInputOutputForSourceAndSink() throws Exception {
        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_DAG", 1L, 1, simpleDagJson(), new HashMap<>());
        JsonNode root = objectMapper.readTree(rendered);

        JsonNode source = root.path("source").get(0);
        assertEquals("Jdbc", source.path("plugin_name").asText());
        assertEquals("src_1_output", source.path("result_table_name").asText());

        JsonNode sink = root.path("sink").get(0);
        assertEquals("Jdbc", sink.path("plugin_name").asText());
        assertEquals("src_1_output", sink.path("plugin_input")
            .asText(), "sink 的 plugin_input 应指向 source 的 result_table_name");
    }

    /**
     * 验证 Source/Sink 节点注入数据源连接信息（直接填值，不用占位符）
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldInjectDataSourceConnectionInfo() throws Exception {
        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_DAG", 1L, 1, simpleDagJson(), new HashMap<>());
        JsonNode root = objectMapper.readTree(rendered);

        // Source 注入 url/driver/username/password
        JsonNode source = root.path("source").get(0);
        assertEquals("jdbc:mysql://127.0.0.1:3306/test_db", source.path("url").asText());
        assertEquals("com.mysql.cj.jdbc.Driver", source.path("driver").asText());
        assertEquals("root", source.path("username").asText());
        assertEquals("pwd123", source.path("password").asText());

        // Sink 注入 url/driver/username/password/database/generate_sink_sql
        JsonNode sink = root.path("sink").get(0);
        assertEquals("jdbc:mysql://127.0.0.1:3306/test_db", sink.path("url").asText());
        assertEquals("com.mysql.cj.jdbc.Driver", sink.path("driver").asText());
        assertEquals("root", sink.path("username").asText());
        assertEquals("pwd123", sink.path("password").asText());
        assertEquals("test_db", sink.path("database").asText());
        assertTrue(sink.path("generate_sink_sql").asBoolean(), "Sink 应自动设置 generate_sink_sql=true");
        assertEquals("users_sink", sink.path("table").asText(), "Sink 的 table 应从 config 中保留");
    }

    /**
     * 验证 Source -> Transform -> Sink 三节点链路正确串联
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldWireTransformChainInTopologicalOrder() throws Exception {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                  "config": { "query": "SELECT * FROM users" }, "datasourceId": 1
                },
                {
                  "id": "tf_1", "kind": "TRANSFORM", "pluginName": "FieldMapper",
                  "config": { "field_mapper": { "id": "id", "name": "user_name" } }
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": { "table": "users_sink" }, "datasourceId": 1
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "tf_1" },
                { "id": "e2", "source": "tf_1", "target": "sink_1" }
              ]
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_CHAIN", 1L, 1, dagJson, new HashMap<>());
        JsonNode root = objectMapper.readTree(rendered);

        // Source -> Transform -> Sink 链路
        JsonNode source = root.path("source").get(0);
        JsonNode transform = root.path("transform").get(0);
        JsonNode sink = root.path("sink").get(0);

        assertEquals("src_1_output", source.path("result_table_name").asText());
        assertEquals("src_1_output", transform.path("plugin_input")
            .asText(), "transform 的 plugin_input 应指向 source 的 output");
        assertEquals("tf_1_output", transform.path("result_table_name").asText());
        assertEquals("tf_1_output", sink.path("plugin_input").asText(),
            "sink 的 plugin_input 应指向 transform 的 output");
    }

    /**
     * 验证 CDC Source 节点自动设置 job.mode=STREAMING 和 server-id
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldSetStreamingModeForCdcSource() throws Exception {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "MySQL-CDC",
                  "config": { "table-names": ["test_db.users"] }, "datasourceId": 1
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": { "table": "users_sink" }, "datasourceId": 1
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "sink_1" }
              ]
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_CDC", 1L, 1, dagJson, new HashMap<>());
        JsonNode root = objectMapper.readTree(rendered);

        assertEquals("STREAMING", root.path("env").path("job.mode").asText(),
            "CDC Source 应自动设置 job.mode=STREAMING");

        JsonNode source = root.path("source").get(0);
        assertEquals("MySQL-CDC", source.path("plugin_name").asText());
        assertEquals("127.0.0.1", source.path("hostname").asText(),
            "CDC Source 应使用 hostname 而非 url");
        assertEquals(3306, source.path("port").asInt());
        assertTrue(source.path("server-id").asLong() > 0, "CDC Source 应自动设置 server-id");
        assertTrue(source.path("database-names").isArray(), "CDC Source 应自动填充 database-names");
        assertEquals("test_db", source.path("database-names").get(0).asText());
    }

    /**
     * 验证 SINK writeMode=UPSERT 自动加 primary_keys + enable_upsert
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldApplyUpsertWriteMode() throws Exception {
        String dagJson =
            """
                {
                  "nodes": [
                    {
                      "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                      "config": { "query": "SELECT * FROM users" }, "datasourceId": 1
                    },
                    {
                      "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                      "config": { "table": "users_sink", "writeMode": "UPSERT", "primary_keys": ["id"] },
                      "datasourceId": 1
                    }
                  ],
                  "edges": [
                    { "id": "e1", "source": "src_1", "target": "sink_1" }
                  ]
                }
                """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_UPSERT", 1L, 1, dagJson, new HashMap<>());
        JsonNode root = objectMapper.readTree(rendered);

        JsonNode sink = root.path("sink").get(0);
        assertTrue(sink.path("enable_upsert").asBoolean(), "UPSERT 模式应设置 enable_upsert=true");
        assertTrue(sink.path("primary_keys").isArray(), "UPSERT 模式应有 primary_keys 数组");
        assertEquals("id", sink.path("primary_keys").get(0).asText());
    }

    /**
     * 验证 UPSERT 主键按 FieldMapper 输出的实际列名（大小写）匹配
     *
     * <p>
     * 达梦标识符统一大写，用户在「主键字段」填写的源字段小写名（id）必须规整为映射后的目标列名（ID），
     * 否则 SeaTunnel 2.3.13 JdbcSink 在 createWriter 阶段用主键名查行类型会抛 can't find field [id]。
     * </p>
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldNormalizeUpsertPrimaryKeyToFieldMapperOutputColumn() throws Exception {
        String dagJson =
            """
                {
                  "nodes": [
                    {
                      "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc", "datasourceId": 1,
                      "readMode": "TABLE", "tableName": "EMPLOY_JOB_FAIRS",
                      "config": { "query": "SELECT * FROM EMPLOY_JOB_FAIRS" }
                    },
                    {
                      "id": "tf_1", "kind": "TRANSFORM", "pluginName": "FieldMapper", "primaryKeys": "ID",
                      "fieldMappings": [
                        { "sourceField": "id", "targetField": "ID", "type": "AUTO", "primaryKey": true },
                        { "sourceField": "fair_name", "targetField": "FAIR_NAME", "type": "AUTO", "primaryKey": false },
                        { "sourceField": null, "targetField": "TENANT_ID", "type": "DEFAULT", "defaultValue": "0" }
                      ]
                    },
                    {
                      "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc", "datasourceId": 2,
                      "writeMode": "UPSERT", "primaryKeys": "id", "tableName": "EMPLOY_JOB_FAIRS",
                      "config": { "table": "EMPLOY_JOB_FAIRS" }
                    }
                  ],
                  "edges": [
                    { "id": "e1", "source": "src_1", "target": "tf_1" },
                    { "id": "e2", "source": "tf_1", "target": "sink_1" }
                  ]
                }
                """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockMysqlToDamengDataSourceMapper(), new EtlPluginProperties());

        JsonNode root = objectMapper.readTree(service
            .render("JOB_UPSERT_CASE", 1L, 1, dagJson, new HashMap<>()));

        JsonNode sink = root.path("sink").get(0);
        assertEquals(1, sink.path("primary_keys").size(), "主键应保持单个字段");
        assertEquals("ID", sink.path("primary_keys").get(0).asText(),
            "主键应规整为 FieldMapper 输出的目标列名");
    }

    /**
     * 验证 UPSERT 主键填的是源字段名时，翻译为映射后的目标列名
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldTranslateUpsertPrimaryKeyFromMappedSourceField() throws Exception {
        String dagJson =
            """
                {
                  "nodes": [
                    {
                      "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc", "datasourceId": 1,
                      "config": { "query": "SELECT * FROM t_joinfair" }
                    },
                    {
                      "id": "tf_1", "kind": "TRANSFORM", "pluginName": "FieldMapper",
                      "fieldMappings": [
                        { "sourceField": "JOINFAIR_ID", "targetField": "AAB001", "type": "AUTO", "primaryKey": true },
                        { "sourceField": "FAIR_NAME", "targetField": "AAB002", "type": "AUTO", "primaryKey": false }
                      ]
                    },
                    {
                      "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc", "datasourceId": 1,
                      "writeMode": "UPSERT", "primaryKeys": "joinfair_id",
                      "config": { "table": "t_joinfair_sink" }
                    }
                  ],
                  "edges": [
                    { "id": "e1", "source": "src_1", "target": "tf_1" },
                    { "id": "e2", "source": "tf_1", "target": "sink_1" }
                  ]
                }
                """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        JsonNode root = objectMapper.readTree(service
            .render("JOB_UPSERT_TRANSLATE", 1L, 1, dagJson, new HashMap<>()));

        JsonNode sink = root.path("sink").get(0);
        assertEquals("AAB001", sink.path("primary_keys").get(0).asText(),
            "主键应翻译为 FieldMapper 映射后的目标列名");
    }

    /**
     * 验证 UPSERT 主键在 FieldMapper 输出中不存在时渲染失败，而不是把错误配置提交给引擎
     */
    @Test
    void shouldRejectUpsertPrimaryKeyAbsentFromFieldMapperOutput() {
        String dagJson =
            """
                {
                  "nodes": [
                    {
                      "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc", "datasourceId": 1,
                      "config": { "query": "SELECT * FROM users" }
                    },
                    {
                      "id": "tf_1", "kind": "TRANSFORM", "pluginName": "FieldMapper",
                      "fieldMappings": [
                        { "sourceField": "name", "targetField": "NAME", "type": "AUTO", "primaryKey": false }
                      ]
                    },
                    {
                      "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc", "datasourceId": 1,
                      "writeMode": "UPSERT", "primaryKeys": "uid",
                      "config": { "table": "users_sink" }
                    }
                  ],
                  "edges": [
                    { "id": "e1", "source": "src_1", "target": "tf_1" },
                    { "id": "e2", "source": "tf_1", "target": "sink_1" }
                  ]
                }
                """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        IllegalArgumentException ex =
            assertThrows(IllegalArgumentException.class, () -> service
                .render("JOB_UPSERT_INVALID", 1L, 1, dagJson, new HashMap<>()));
        assertTrue(ex.getMessage().contains("uid"), "异常信息应指明缺失的主键字段");
        assertTrue(ex.getMessage().contains("NAME"), "异常信息应列出 FieldMapper 的输出字段");
    }

    /**
     * 验证 SINK 上游不是 FieldMapper 时主键保持原样（渲染期无法推断列名，不做改写）
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldKeepUpsertPrimaryKeyWhenUpstreamIsNotFieldMapper() throws Exception {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc", "datasourceId": 1,
                  "config": { "query": "SELECT * FROM users" }
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc", "datasourceId": 1,
                  "writeMode": "UPSERT", "primaryKeys": "id",
                  "config": { "table": "users_sink" }
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "sink_1" }
              ]
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        JsonNode root = objectMapper.readTree(service
            .render("JOB_UPSERT_DIRECT", 1L, 1, dagJson, new HashMap<>()));

        assertEquals("id", root.path("sink").get(0).path("primary_keys").get(0).asText(),
            "上游非 FieldMapper 时应保持用户填写的主键");
    }

    /**
     * 验证 SINK writeMode=TRUNCATE 自动加 data_save_mode=DROP_DATA
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldApplyTruncateWriteMode() throws Exception {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                  "config": { "query": "SELECT * FROM users" }, "datasourceId": 1
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": { "table": "users_sink", "writeMode": "TRUNCATE" },
                  "datasourceId": 1
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "sink_1" }
              ]
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_TRUNCATE", 1L, 1, dagJson, new HashMap<>());
        JsonNode root = objectMapper.readTree(rendered);

        JsonNode sink = root.path("sink").get(0);
        assertEquals("DROP_DATA", sink.path("data_save_mode").asText(),
            "TRUNCATE 模式应设置 data_save_mode=DROP_DATA");
    }

    /**
     * 验证 DAG 存在环时抛出异常
     */
    @Test
    void shouldThrowWhenDagHasCycle() {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                  "config": { "query": "SELECT 1" }, "datasourceId": 1
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": { "table": "t" }, "datasourceId": 1
                },
                {
                  "id": "tf_1", "kind": "TRANSFORM", "pluginName": "Filter",
                  "config": {}
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "tf_1" },
                { "id": "e2", "source": "tf_1", "target": "sink_1" },
                { "id": "e3", "source": "sink_1", "target": "tf_1" }
              ]
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        IllegalArgumentException ex = org.junit.jupiter.api.Assertions
            .assertThrows(IllegalArgumentException.class, () -> service
                .render("JOB_CYCLE", 1L, 1, dagJson, new HashMap<>()));
        assertTrue(ex.getMessage().contains("环"), "异常信息应提示存在环");
    }

    /**
     * 验证校验方法：合法 DAG 返回 valid=true
     */
    @Test
    void shouldReturnValidWhenDagIsCorrect() {
        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        DagValidationResult result = service.validate(simpleDagJson());
        assertTrue(result.isValid(), "合法 DAG 应返回 valid=true");
        assertTrue(result.getErrors().isEmpty(), "合法 DAG 不应有错误");
    }

    /**
     * 验证校验方法：缺少 SOURCE 节点返回错误
     */
    @Test
    void shouldReturnErrorWhenNoSourceNode() {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": { "table": "t" }, "datasourceId": 1
                }
              ],
              "edges": []
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        DagValidationResult result = service.validate(dagJson);
        assertFalse(result.isValid());
        assertTrue(result.getErrors().stream().anyMatch(e -> e.contains("SOURCE")),
            "缺少 SOURCE 节点应返回相应错误");
    }

    /**
     * 验证校验方法：缺少 SINK 节点返回错误
     */
    @Test
    void shouldReturnErrorWhenNoSinkNode() {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                  "config": { "query": "SELECT 1" }, "datasourceId": 1
                }
              ],
              "edges": []
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        DagValidationResult result = service.validate(dagJson);
        assertFalse(result.isValid());
        assertTrue(result.getErrors().stream().anyMatch(e -> e.contains("SINK")),
            "缺少 SINK 节点应返回相应错误");
    }

    /**
     * 验证校验方法：SINK 节点无入边返回错误
     */
    @Test
    void shouldReturnErrorWhenSinkHasNoIncomingEdge() {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                  "config": { "query": "SELECT 1" }, "datasourceId": 1
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": { "table": "t" }, "datasourceId": 1
                }
              ],
              "edges": []
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        DagValidationResult result = service.validate(dagJson);
        assertFalse(result.isValid());
        assertTrue(result.getErrors().stream().anyMatch(e -> e.contains("入边")), "SINK 无入边应返回相应错误");
    }

    /**
     * 验证校验方法：DAG 存在环返回错误
     */
    @Test
    void shouldReturnErrorWhenDagHasCycleInValidate() {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                  "config": {}, "datasourceId": 1
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": {}, "datasourceId": 1
                },
                {
                  "id": "tf_1", "kind": "TRANSFORM", "pluginName": "Filter",
                  "config": {}
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "tf_1" },
                { "id": "e2", "source": "tf_1", "target": "sink_1" },
                { "id": "e3", "source": "sink_1", "target": "tf_1" }
              ]
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        DagValidationResult result = service.validate(dagJson);
        assertFalse(result.isValid());
        assertTrue(result.getErrors().stream().anyMatch(e -> e.contains("环")), "存在环应返回相应错误");
    }

    /**
     * 验证校验方法：JDBC 节点缺少 datasourceId 返回错误
     */
    @Test
    void shouldReturnErrorWhenJdbcNodeMissingDatasourceId() {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                  "config": { "query": "SELECT 1" }
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": { "table": "t" }, "datasourceId": 1
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "sink_1" }
              ]
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        DagValidationResult result = service.validate(dagJson);
        assertFalse(result.isValid());
        assertTrue(result.getErrors().stream().anyMatch(e -> e.contains("数据源")),
            "JDBC 节点缺少 datasourceId 应返回相应错误");
    }

    /**
     * 验证达梦 SINK 节点注入大写 schema 且不使用会调用 createDatabase 的 schema save mode
     *
     * <p>
     * 达梦 catalog 的 createDatabaseInternal 直接抛 UnsupportedOperationException，schema 缺失时表存在性
     * 判断恒为 false，SeaTunnel 缺省的 CREATE_SCHEMA_WHEN_NOT_EXIST 会一路走到建库分支，提交失败
     * （API-09 Handle save mode failed）。
     * </p>
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldDisableCreateSchemaSaveModeForDamengSink() throws Exception {
        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDamengDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_DM", 1L, 1, simpleDagJson(), new HashMap<>());
        JsonNode sink = objectMapper.readTree(rendered).path("sink").get(0);

        assertEquals("APP", sink.path("schema").asText(), "达梦 sink 应注入数据字典口径的大写 schema");
        assertEquals("IGNORE", sink.path("schema_save_mode").asText(),
            "达梦 sink 不得使用会调用 createDatabase 的 schema save mode");
        assertEquals("APP", sink.path("database").asText(), "达梦 sink 仍应注入数据源数据库名");
    }

    /**
     * 验证达梦 SINK 节点显式声明建库类 save mode 时被收敛为 IGNORE
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldOverrideCreateSchemaSaveModeDeclaredByDamengSink() throws Exception {
        String dagJson = """
            {
              "nodes": [
                {
                  "id": "src_1", "kind": "SOURCE", "pluginName": "Jdbc",
                  "config": { "query": "SELECT * FROM users" }, "datasourceId": 1
                },
                {
                  "id": "sink_1", "kind": "SINK", "pluginName": "Jdbc",
                  "config": { "table": "users_sink", "schema_save_mode": "RECREATE_SCHEMA" },
                  "datasourceId": 1
                }
              ],
              "edges": [
                { "id": "e1", "source": "src_1", "target": "sink_1" }
              ]
            }
            """;

        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDamengDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_DM", 1L, 1, dagJson, new HashMap<>());
        JsonNode sink = objectMapper.readTree(rendered).path("sink").get(0);

        assertEquals("IGNORE", sink.path("schema_save_mode").asText(),
            "达梦 sink 显式声明的建库类 save mode 同样不可执行，应收敛为 IGNORE");
    }

    /**
     * 验证非达梦 SINK 节点的 schema save mode 渲染保持不变
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldKeepSaveModeUntouchedForNonDamengSink() throws Exception {
        DagConfigRenderService service = new DagConfigRenderServiceImpl(objectMapper,
            mockDataSourceMapper(), new EtlPluginProperties());

        String rendered = service.render("JOB_DAG", 1L, 1, simpleDagJson(), new HashMap<>());
        JsonNode sink = objectMapper.readTree(rendered).path("sink").get(0);

        assertTrue(sink.path("schema_save_mode").isMissingNode(),
            "MySQL sink 不应被写入 schema_save_mode");
        assertTrue(sink.path("schema").isMissingNode(), "MySQL sink 不应被注入 schema");
    }
}
