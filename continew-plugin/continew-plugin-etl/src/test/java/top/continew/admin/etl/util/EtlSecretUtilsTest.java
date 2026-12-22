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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * ETL 配置密码脱敏与注入工具测试
 *
 * @author continew
 * @since 5.0.0
 */
class EtlSecretUtilsTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("嵌套对象与数组中的密码字段替换为掩码，非敏感字段不变")
    void shouldMaskNestedPasswords() throws Exception {
        String masked = EtlSecretUtils.mask(sampleConfig().toString());
        JsonNode root = objectMapper.readTree(masked);

        assertEquals(EtlSecretUtils.MASK, root.path("source").get(0).path("password").asText());
        assertEquals(EtlSecretUtils.MASK,
            root.path("source").get(0).path("sourcePassword").asText());
        assertEquals(EtlSecretUtils.MASK, root.path("sink").get(0).path("password").asText());
        assertEquals(EtlSecretUtils.MASK,
            root.path("sink").get(0).path("nested").path("sinkPassword")
                .asText());
        // 非敏感字段保持原值
        assertEquals("kafka:9092", root.path("sink").get(0).path("bootstrap.servers").asText());
        assertEquals("root", root.path("source").get(0).path("username").asText());
        assertEquals("demo", root.path("sink").get(0).path("topic").asText());
        assertTrue(EtlSecretUtils.containsMask(masked));
    }

    @Test
    @DisplayName("登记数据源引用后可按引用注入真实密码，其他字段不变")
    void shouldInjectPasswordByDatasourceRef() throws Exception {
        String masked = EtlSecretUtils.mask(EtlSecretUtils.bindDatasourceRefs(sampleConfig()
            .toString(), 7L, 8L));
        JsonNode refs = objectMapper.readTree(masked).path("_continew").path("credentials");
        assertEquals(7L, refs.get(0).path("datasourceId").asLong());
        assertEquals(8L, refs.get(1).path("datasourceId").asLong());

        String injected =
            EtlSecretUtils.injectPasswords(masked, null, null, id -> resolvedValue(id));
        JsonNode root = objectMapper.readTree(injected);

        assertEquals(resolvedValue(7L), root.path("source").get(0).path("password").asText());
        assertEquals(resolvedValue(7L), root.path("source").get(0).path("sourcePassword").asText());
        assertEquals(resolvedValue(8L), root.path("sink").get(0).path("password").asText());
        assertEquals(resolvedValue(8L), root.path("sink").get(0).path("nested").path("sinkPassword")
            .asText());
        assertEquals("kafka:9092", root.path("sink").get(0).path("bootstrap.servers").asText());
        assertEquals("root", root.path("source").get(0).path("username").asText());
        // 内部凭据引用不是密码键，注入前后保持原样
        assertEquals(objectMapper.readTree(masked).path("_continew"), root.path("_continew"));
        assertFalse(EtlSecretUtils.containsMask(injected));
    }

    @Test
    @DisplayName("DAG 多数据源按区段下标注入各自密码")
    void shouldInjectByNodeIndexForDag() throws Exception {
        ObjectNode root = objectMapper.createObjectNode();
        ArrayNode refs = root.putObject("_continew").putArray("credentials");
        refs.addObject().put("role", "source").put("index", 0).put("datasourceId", 11L);
        refs.addObject().put("role", "source").put("index", 1).put("datasourceId", 12L);
        ArrayNode source = root.putArray("source");
        source.addObject().put("plugin_name", "Jdbc").put("password", EtlSecretUtils.MASK);
        source.addObject().put("plugin_name", "Jdbc").put("password", EtlSecretUtils.MASK);
        String masked = root.toString();

        String injected = EtlSecretUtils.injectPasswords(masked, null, null, this::resolvedValue);
        JsonNode result = objectMapper.readTree(injected);

        assertEquals(resolvedValue(11L), result.path("source").get(0).path("password").asText());
        assertEquals(resolvedValue(12L), result.path("source").get(1).path("password").asText());
    }

    @Test
    @DisplayName("密码键判定统一覆盖 password 子串与 pwd/passwd 别名")
    void shouldRecognizeSecretKeys() {
        assertTrue(EtlSecretUtils.isSecretKey("password"));
        assertTrue(EtlSecretUtils.isSecretKey("saslPassword"));
        assertTrue(EtlSecretUtils.isSecretKey("PWD"));
        assertTrue(EtlSecretUtils.isSecretKey("passwd"));
        assertFalse(EtlSecretUtils.isSecretKey("username"));
        assertFalse(EtlSecretUtils.isSecretKey("pwdHint"));
    }

    @Test
    @DisplayName("脱敏幂等：对已脱敏配置再次脱敏结果不变")
    void shouldBeIdempotentWhenMaskTwice() {
        String once = EtlSecretUtils.mask(sampleConfig().toString());
        String twice = EtlSecretUtils.mask(once);
        assertEquals(once, twice);
    }

    @Test
    @DisplayName("数据源缺失时注入抛出明确异常")
    void shouldThrowWhenDatasourceMissing() {
        String masked = EtlSecretUtils.mask(EtlSecretUtils.bindDatasourceRefs(sampleConfig()
            .toString(), 99L, 100L));
        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> EtlSecretUtils.injectPasswords(masked, null, null, id -> {
                throw new IllegalStateException("数据源不存在，无法注入凭据：ID " + id);
            }));
        assertTrue(exception.getMessage().contains("数据源不存在"));
    }

    @Test
    @DisplayName("存在掩码但无数据源引用时拒绝提交")
    void shouldThrowWhenMaskWithoutDatasourceRef() {
        String masked = EtlSecretUtils.mask(sampleConfig().toString());
        assertThrows(IllegalStateException.class,
            () -> EtlSecretUtils.injectPasswords(masked, null, null, this::resolvedValue));
    }

    @Test
    @DisplayName("历史明文配置不含掩码时原样返回，保持可重放")
    void shouldKeepLegacyPlaintextConfigUntouched() {
        String plain = sampleConfig().toString();
        assertEquals(plain, EtlSecretUtils.injectPasswords(plain, 7L, 8L, this::resolvedValue));
    }

    @Test
    @DisplayName("DAG 渲染器已登记的引用不被任务级数据源覆盖")
    void shouldKeepExistingDatasourceRefs() throws Exception {
        ObjectNode root = objectMapper.createObjectNode();
        root.putObject("_continew")
            .putArray("credentials")
            .addObject()
            .put("role", "source")
            .put("index", 0)
            .put("datasourceId", 11L);
        root.putArray("source");

        String bound = EtlSecretUtils.bindDatasourceRefs(root.toString(), 7L, 8L);
        JsonNode refs = objectMapper.readTree(bound).path("_continew").path("credentials");

        assertEquals(1, refs.size());
        assertEquals(11L, refs.get(0).path("datasourceId").asLong());
    }

    /**
     * 构造包含嵌套密码字段的样例配置
     *
     * @return 配置根节点
     */
    private ObjectNode sampleConfig() {
        ObjectNode root = objectMapper.createObjectNode();
        root.putObject("env").put("parallelism", 1);
        ArrayNode source = root.putArray("source");
        ObjectNode sourceNode = source.addObject();
        sourceNode.put("plugin_name", "MySQL-CDC");
        sourceNode.put("hostname", "127.0.0.1");
        sourceNode.put("username", "root");
        sourceNode.put("password", "source-alpha");
        sourceNode.put("sourcePassword", "source-beta");
        ArrayNode sink = root.putArray("sink");
        ObjectNode sinkNode = sink.addObject();
        sinkNode.put("plugin_name", "Kafka");
        sinkNode.put("bootstrap.servers", "kafka:9092");
        sinkNode.put("topic", "demo");
        sinkNode.put("password", "sink-alpha");
        sinkNode.putObject("nested").put("sinkPassword", "sink-beta");
        return root;
    }

    /**
     * 模拟按数据源 ID 解析密码
     *
     * @param datasourceId 数据源 ID
     * @return 解析出的密码
     */
    private String resolvedValue(Long datasourceId) {
        return "resolved-" + datasourceId;
    }
}
