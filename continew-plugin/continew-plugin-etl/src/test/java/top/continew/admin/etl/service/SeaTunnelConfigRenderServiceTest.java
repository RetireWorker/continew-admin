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
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.enums.EtlSyncModeEnum;
import top.continew.admin.etl.enums.EtlWriteModeEnum;
import top.continew.admin.etl.service.impl.SeaTunnelConfigRenderServiceImpl;

import java.util.HashMap;
import java.util.Map;

/**
 * SeaTunnel 配置渲染服务测试
 *
 * @author wyf
 * @since 5.0.0
 */
class SeaTunnelConfigRenderServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 构造默认的占位符映射（源/目标连接参数），供多表测试复用
     *
     * @return 占位符映射
     */
    private Map<String, String> defaultPlaceholders() {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("sourceHost", "127.0.0.1");
        placeholders.put("sourcePort", "3306");
        placeholders.put("sourceDatabase", "db");
        placeholders.put("sourceUsername", "root");
        placeholders.put("sourcePassword", "pwd");
        placeholders.put("sinkHost", "127.0.0.1");
        placeholders.put("sinkPort", "3306");
        placeholders.put("sinkDatabase", "db");
        placeholders.put("sinkUsername", "root");
        placeholders.put("sinkPassword", "pwd");
        return placeholders;
    }

    /**
     * 构造单 source + 单 sink 的 JDBC 模板配置（多表展开的原型）
     *
     * @return 模板配置 JSON 字符串
     */
    private String jdbcTemplateConfig() {
        return """
            {
              "env": { "parallelism": 1 },
              "source": [{
                "plugin_name": "Jdbc",
                "plugin_output": "source_table",
                "url": "jdbc:mysql://127.0.0.1:3306/db",
                "driver": "com.mysql.cj.jdbc.Driver",
                "username": "root",
                "password": "pwd",
                "query": "SELECT * FROM t1"
              }],
              "sink": [{
                "plugin_name": "Jdbc",
                "plugin_input": "source_table",
                "url": "jdbc:mysql://127.0.0.1:3306/db",
                "driver": "com.mysql.cj.jdbc.Driver",
                "username": "root",
                "password": "pwd",
                "database": "db",
                "table": "t1_sink",
                "generate_sink_sql": true
              }]
            }
            """;
    }

    /**
     * 验证渲染时会补齐平台元数据与任务名称
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldRenderMetadataWhenConfigIsValid() throws Exception {
        String config = """
            {
              "env": {
                "parallelism": 1
              },
              "source": [],
              "sink": []
            }
            """;
        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());

        String rendered = service.render("JOB_ORDER_SYNC", 10L, 3, config);
        JsonNode root = objectMapper.readTree(rendered);

        assertEquals("JOB_ORDER_SYNC", root.path("env").path("job.name").asText());
        assertEquals(10L, root.path("_continew").path("jobId").asLong());
        assertEquals(3, root.path("_continew").path("versionNo").asInt());
        assertTrue(root.path("source").isArray());
        assertTrue(root.path("sink").isArray());
    }

    /**
     * 验证 FieldMapper transform 节点会被正确串联，sink 指向 transform 链末端而非 source
     * <p>
     * 修复前：transform 节点缺少 plugin_input/plugin_output，sink 的 plugin_input 仍为 "source_table"，
     * 导致 SeaTunnel 引擎直接消费 source 数据集，transform 被旁路。
     * 修复后：transform 节点具备 plugin_input/plugin_output，sink 的 plugin_input 指向 transform 链末端。
     * </p>
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldWireTransformChainAndPointSinkToTransformEnd() throws Exception {
        // 字段映射：只映射 id 和 title（FieldMapper 语义为仅输出列出的字段）
        String fieldMappingJson = """
            [
              {"type": "MANUAL", "sourceField": "id", "targetField": "id"},
              {"type": "MANUAL", "sourceField": "title", "targetField": "title"}
            ]
            """;

        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        String rendered = service
            .render("JOB_BANNER", 100L, 1, jdbcTemplateConfig(), null, fieldMappingJson, null,
                EtlSyncModeEnum.FULL, "app_banner", null, "app_banner", null, null, null, null,
                null, defaultPlaceholders(), null, null, EtlWriteModeEnum.TRUNCATE_INSERT, "Jdbc");
        JsonNode root = objectMapper.readTree(rendered);

        // 断言 transform 节点存在且为 FieldMapper
        JsonNode transformArray = root.path("transform");
        assertTrue(transformArray.isArray() && !transformArray.isEmpty(), "transform 节点应存在");
        JsonNode fieldMapper = transformArray.get(0);
        assertEquals("FieldMapper", fieldMapper.path("plugin_name").asText());

        // 断言 transform 节点已设置 plugin_input/plugin_output，且形成链式
        assertEquals("source_table", fieldMapper.path("plugin_input")
            .asText(), "第一个 transform 的 plugin_input 应指向 source 的 plugin_output");
        String transformOutput = fieldMapper.path("plugin_output").asText();
        assertTrue(!transformOutput.isEmpty(), "transform 应注册 plugin_output");

        // 断言 sink 的 plugin_input 指向 transform 链末端，而非 source_table
        JsonNode sink = root.path("sink").get(0);
        assertEquals(transformOutput, sink.path("plugin_input")
            .asText(), "sink 的 plugin_input 应指向 transform 链末端，而非 source_table");
    }

    /**
     * 验证无 transform 时不改变 sink 原有的 plugin_input
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldKeepSinkPluginInputWhenNoTransform() throws Exception {
        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        String rendered = service
            .render("JOB_BANNER", 100L, 1, jdbcTemplateConfig(), null, null, null,
                EtlSyncModeEnum.FULL, "app_banner", null, "app_banner", null, null, null, null,
                null, defaultPlaceholders(), null, null, EtlWriteModeEnum.TRUNCATE_INSERT, "Jdbc");
        JsonNode root = objectMapper.readTree(rendered);

        // 无 transform 时，sink 的 plugin_input 保持指向 source_table
        assertTrue(root.path("transform").isMissingNode() || root.path("transform")
            .size() == 0, "无字段映射时不应生成 transform 节点");
        JsonNode sink = root.path("sink").get(0);
        assertEquals("source_table", sink.path("plugin_input")
            .asText(), "无 transform 时 sink 的 plugin_input 应保持指向 source_table");
    }

    /**
     * 验证多表模式 + 新格式 fieldMappingJson（按表分组对象）：每表生成独立 transform 且 plugin_input/plugin_output 正确串联
     * <p>
     * 修复前：injectFieldMapping 在 expandMultiTableConfig 之前注入全局 transform，多表展开后 transform 节点
     * 的 plugin_input 不关联任何 source，被 SeaTunnel 引擎旁路，字段映射失效。
     * 修复后：多表模式下 fieldMappingJson 由 expandMultiTableConfig 按表生成独立 transform，
     * 每个 transform 的 plugin_input 指向对应 source，sink 指向该表 transform 链末端。
     * </p>
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldGeneratePerTableTransformsWhenMultiTableWithObjectMapping() throws Exception {
        // 多表映射：t1 -> t1_sink, t2 -> t2_sink
        String multiTableMappingJson = """
            [
              {"sourceTable": "t1", "sinkTable": "t1_sink"},
              {"sourceTable": "t2", "sinkTable": "t2_sink"}
            ]
            """;
        // 新格式：按源表名分组的对象，每表独立映射
        String fieldMappingJson = """
            {
              "t1": [
                {"type": "MANUAL", "sourceField": "id", "targetField": "id"},
                {"type": "MANUAL", "sourceField": "name", "targetField": "user_name"}
              ],
              "t2": [
                {"type": "MANUAL", "sourceField": "id", "targetField": "id"},
                {"type": "MANUAL", "sourceField": "title", "targetField": "title"}
              ]
            }
            """;

        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        String rendered = service
            .render("JOB_MT", 100L, 1, jdbcTemplateConfig(), null, fieldMappingJson, null,
                EtlSyncModeEnum.FULL, "t1", null, "t1_sink", null, null, null, null, null,
                defaultPlaceholders(), multiTableMappingJson, null,
                EtlWriteModeEnum.TRUNCATE_INSERT, "Jdbc");
        JsonNode root = objectMapper.readTree(rendered);

        // 断言 source 展开 2 个，plugin_output 区分
        JsonNode sources = root.path("source");
        assertEquals(2, sources.size(), "多表应展开为 2 个 source");
        assertEquals("JOB_MT_source_1", sources.get(0).path("plugin_output").asText());
        assertEquals("JOB_MT_source_2", sources.get(1).path("plugin_output").asText());

        // 断言 transform 展开 2 个 FieldMapper，分别关联各自 source
        JsonNode transforms = root.path("transform");
        assertTrue(transforms.isArray() && transforms.size() == 2, "应生成 2 个 transform 节点");
        JsonNode t1Transform = transforms.get(0);
        assertEquals("FieldMapper", t1Transform.path("plugin_name").asText());
        assertEquals("JOB_MT_source_1", t1Transform.path("plugin_input").asText(),
            "t1 transform 应关联 t1 source");
        assertEquals("JOB_MT_transform_1_1", t1Transform.path("plugin_output").asText());
        assertEquals("id", t1Transform.path("field_mapper").path("id").asText());
        assertEquals("user_name", t1Transform.path("field_mapper").path("name").asText());

        JsonNode t2Transform = transforms.get(1);
        assertEquals("FieldMapper", t2Transform.path("plugin_name").asText());
        assertEquals("JOB_MT_source_2", t2Transform.path("plugin_input").asText(),
            "t2 transform 应关联 t2 source");
        assertEquals("JOB_MT_transform_2_1", t2Transform.path("plugin_output").asText());
        assertEquals("id", t2Transform.path("field_mapper").path("id").asText());
        assertEquals("title", t2Transform.path("field_mapper").path("title").asText());

        // 断言 sink 的 plugin_input 指向各自 transform 末端，而非 source
        JsonNode sinks = root.path("sink");
        assertEquals(2, sinks.size(), "多表应展开为 2 个 sink");
        assertEquals("JOB_MT_transform_1_1", sinks.get(0).path("plugin_input").asText(),
            "t1 sink 应指向 t1 transform 末端");
        assertEquals("t1_sink", sinks.get(0).path("table").asText());
        assertEquals("JOB_MT_transform_2_1", sinks.get(1).path("plugin_input").asText(),
            "t2 sink 应指向 t2 transform 末端");
        assertEquals("t2_sink", sinks.get(1).path("table").asText());
    }

    /**
     * 验证多表模式 + 旧格式 fieldMappingJson（扁平数组）：兼容处理，所有表生成相同 transform
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldApplyFlatArrayMappingToAllTablesWhenLegacyFormat() throws Exception {
        String multiTableMappingJson = """
            [
              {"sourceTable": "t1", "sinkTable": "t1_sink"},
              {"sourceTable": "t2", "sinkTable": "t2_sink"}
            ]
            """;
        // 旧格式：扁平数组，所有表共用同一份映射
        String fieldMappingJson = """
            [
              {"type": "MANUAL", "sourceField": "id", "targetField": "id"}
            ]
            """;

        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        String rendered = service
            .render("JOB_MT", 100L, 1, jdbcTemplateConfig(), null, fieldMappingJson, null,
                EtlSyncModeEnum.FULL, "t1", null, "t1_sink", null, null, null, null, null,
                defaultPlaceholders(), multiTableMappingJson, null,
                EtlWriteModeEnum.TRUNCATE_INSERT, "Jdbc");
        JsonNode root = objectMapper.readTree(rendered);

        // 断言两表都生成了相同的 FieldMapper（id -> id），且各自关联对应 source
        JsonNode transforms = root.path("transform");
        assertTrue(transforms.isArray() && transforms.size() == 2, "旧格式兼容：两表各生成 1 个 transform");
        assertEquals("JOB_MT_source_1", transforms.get(0).path("plugin_input").asText());
        assertEquals("JOB_MT_transform_1_1", transforms.get(0).path("plugin_output").asText());
        assertEquals("id", transforms.get(0).path("field_mapper").path("id").asText());
        assertEquals("JOB_MT_source_2", transforms.get(1).path("plugin_input").asText());
        assertEquals("JOB_MT_transform_2_1", transforms.get(1).path("plugin_output").asText());
        assertEquals("id", transforms.get(1).path("field_mapper").path("id").asText());

        // sink 各自指向 transform 末端
        JsonNode sinks = root.path("sink");
        assertEquals("JOB_MT_transform_1_1", sinks.get(0).path("plugin_input").asText());
        assertEquals("JOB_MT_transform_2_1", sinks.get(1).path("plugin_input").asText());
    }

    /**
     * 验证多表模式 + 空字段映射：无 transform 节点，sink 直接关联 source
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldLinkSinkToSourceDirectlyWhenNoFieldMapping() throws Exception {
        String multiTableMappingJson = """
            [
              {"sourceTable": "t1", "sinkTable": "t1_sink"},
              {"sourceTable": "t2", "sinkTable": "t2_sink"}
            ]
            """;

        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        // fieldMappingJson 传 null
        String rendered = service
            .render("JOB_MT", 100L, 1, jdbcTemplateConfig(), null, null, null, EtlSyncModeEnum.FULL,
                "t1", null, "t1_sink", null, null, null, null, null, defaultPlaceholders(),
                multiTableMappingJson, null, EtlWriteModeEnum.TRUNCATE_INSERT, "Jdbc");
        JsonNode root = objectMapper.readTree(rendered);

        // 无 transform 节点（或为空数组）
        JsonNode transforms = root.path("transform");
        assertTrue(transforms.isMissingNode() || (transforms.isArray() && transforms
            .isEmpty()), "空字段映射时不应生成 transform");

        // sink 直接关联 source
        JsonNode sinks = root.path("sink");
        assertEquals(2, sinks.size());
        assertEquals("JOB_MT_source_1", sinks.get(0).path("plugin_input").asText(),
            "无 transform 时 sink 应直接关联 source");
        assertEquals("JOB_MT_source_2", sinks.get(1).path("plugin_input").asText());
    }

    /**
     * 验证多表模式 + UPSERT：每个 sink 按表独立 primary_keys，缺失时回退到全局 sinkPrimaryKeys
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldSetPerTablePrimaryKeysWhenMultiTableUpsert() throws Exception {
        // t1/t2 各自定义 primaryKeys，t3 不定义（回退到全局 sinkPrimaryKeys）
        String multiTableMappingJson = """
            [
              {"sourceTable": "t1", "sinkTable": "t1_sink", "primaryKeys": "id"},
              {"sourceTable": "t2", "sinkTable": "t2_sink", "primaryKeys": "id,code"},
              {"sourceTable": "t3", "sinkTable": "t3_sink"}
            ]
            """;

        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        // 全局 sinkPrimaryKeys = "gid"，供 t3 回退使用
        String rendered = service
            .render("JOB_MT", 100L, 1, jdbcTemplateConfig(), null, null, null, EtlSyncModeEnum.FULL,
                "t1", null, "t1_sink", null, null, null, null, null, defaultPlaceholders(),
                multiTableMappingJson, "gid", EtlWriteModeEnum.UPSERT, "Jdbc");
        JsonNode root = objectMapper.readTree(rendered);

        JsonNode sinks = root.path("sink");
        assertEquals(3, sinks.size());

        // t1_sink: primary_keys = ["id"]
        JsonNode sink1 = sinks.get(0);
        assertTrue(sink1.path("enable_upsert").asBoolean());
        assertEquals(1, sink1.path("primary_keys").size());
        assertEquals("id", sink1.path("primary_keys").get(0).asText());

        // t2_sink: primary_keys = ["id", "code"]
        JsonNode sink2 = sinks.get(1);
        assertTrue(sink2.path("enable_upsert").asBoolean());
        assertEquals(2, sink2.path("primary_keys").size());
        assertEquals("id", sink2.path("primary_keys").get(0).asText());
        assertEquals("code", sink2.path("primary_keys").get(1).asText());

        // t3_sink: primaryKeys 缺失，回退到全局 "gid"
        JsonNode sink3 = sinks.get(2);
        assertTrue(sink3.path("enable_upsert").asBoolean());
        assertEquals(1, sink3.path("primary_keys").size());
        assertEquals("gid", sink3.path("primary_keys").get(0).asText());

        // 无字段映射时 sink 直接关联 source
        assertEquals("JOB_MT_source_1", sink1.path("plugin_input").asText());
        assertEquals("JOB_MT_source_2", sink2.path("plugin_input").asText());
        assertEquals("JOB_MT_source_3", sink3.path("plugin_input").asText());
    }

    /**
     * 验证达梦目标的 schema save mode 不会触发 createDatabase
     * <p>
     * SeaTunnel 2.3.13 的 Jdbc sink 缺省 schema_save_mode=CREATE_SCHEMA_WHEN_NOT_EXIST，建表前会调用
     * catalog.databaseExists，未命中即 createDatabase；而达梦 catalog 的 createDatabaseInternal 直接抛
     * UnsupportedOperationException（API-09 Handle save mode failed）。达梦 schema 即用户，只能由平台 DDL
     * 预先建好，故渲染结果不得出现任何会建库的取值。
     * </p>
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldDisableCreateSchemaSaveModeForDamengSink() throws Exception {
        Map<String, String> placeholders = defaultPlaceholders();
        placeholders.put("sinkDbType", EtlDbTypeEnum.DAMENG.getValue());
        placeholders.put("sinkSchema", "APP");

        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        String rendered = service
            .render("JOB_DM", 100L, 1, jdbcTemplateConfig(), null, null, null,
                EtlSyncModeEnum.FULL, "app_banner", null, "app_banner", null, null, null, null,
                null, placeholders, null, null, EtlWriteModeEnum.TRUNCATE_INSERT, "Jdbc");
        JsonNode sink = objectMapper.readTree(rendered).path("sink").get(0);

        assertEquals("IGNORE", sink.path("schema_save_mode").asText(),
            "达梦 sink 不得保留会调用 createDatabase 的 schema save mode");
        assertEquals("APP", sink.path("schema").asText(), "达梦 sink 应注入数据源 schema 供表存在性判断使用");
        assertEquals("DROP_DATA", sink.path("data_save_mode").asText(), "数据保存模式不应受影响");
    }

    /**
     * 验证达梦目标显式声明建库类 save mode 时同样被收敛为 IGNORE
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldOverrideCreateSchemaSaveModeDeclaredByDamengSink() throws Exception {
        String config = """
            {
              "env": { "parallelism": 1 },
              "source": [{
                "plugin_name": "Jdbc",
                "plugin_output": "source_table",
                "url": "jdbc:mysql://127.0.0.1:3306/db",
                "driver": "com.mysql.cj.jdbc.Driver",
                "username": "root",
                "password": "pwd",
                "query": "SELECT * FROM t1"
              }],
              "sink": [{
                "plugin_name": "Jdbc",
                "plugin_input": "source_table",
                "url": "jdbc:dm://127.0.0.1:5236/APP",
                "driver": "dm.jdbc.driver.DmDriver",
                "username": "SYSDBA",
                "password": "pwd",
                "database": "APP",
                "table": "t1_sink",
                "generate_sink_sql": true,
                "schema_save_mode": "CREATE_SCHEMA_WHEN_NOT_EXIST"
              }]
            }
            """;
        Map<String, String> placeholders = defaultPlaceholders();
        placeholders.put("sinkDbType", EtlDbTypeEnum.DAMENG.getValue());
        placeholders.put("sinkSchema", "APP");

        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        String rendered = service
            .render("JOB_DM", 100L, 1, config, null, null, null, EtlSyncModeEnum.FULL, "t1", null,
                "t1_sink", null, null, null, null, null, placeholders, null, null,
                EtlWriteModeEnum.TRUNCATE_INSERT, "Jdbc");
        JsonNode sink = objectMapper.readTree(rendered).path("sink").get(0);

        assertEquals("IGNORE", sink.path("schema_save_mode").asText(),
            "达梦 sink 显式声明的建库类 save mode 同样不可执行，应收敛为 IGNORE");
    }

    /**
     * 验证非达梦目标（MySQL）的 save mode 渲染保持不变
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void shouldKeepSaveModeUntouchedForNonDamengSink() throws Exception {
        Map<String, String> placeholders = defaultPlaceholders();
        placeholders.put("sinkDbType", EtlDbTypeEnum.MYSQL.getValue());
        placeholders.put("sinkSchema", "");

        SeaTunnelConfigRenderService service =
            new SeaTunnelConfigRenderServiceImpl(objectMapper, new EtlPluginProperties());
        String rendered = service
            .render("JOB_MYSQL", 100L, 1, jdbcTemplateConfig(), null, null, null,
                EtlSyncModeEnum.FULL, "app_banner", null, "app_banner", null, null, null, null,
                null, placeholders, null, null, EtlWriteModeEnum.TRUNCATE_INSERT, "Jdbc");
        JsonNode sink = objectMapper.readTree(rendered).path("sink").get(0);

        assertTrue(sink.path("schema_save_mode").isMissingNode(),
            "MySQL sink 不应被写入 schema_save_mode");
        assertTrue(sink.path("schema").isMissingNode(), "MySQL sink 不应被注入 schema");
        assertEquals("DROP_DATA", sink.path("data_save_mode").asText());
    }
}
