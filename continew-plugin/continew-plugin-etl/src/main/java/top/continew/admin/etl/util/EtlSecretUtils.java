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
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * ETL 配置密码脱敏与提交前注入工具
 *
 * <p>
 * 持久化的渲染配置（{@code etl_job.published_config_json}、
 * {@code etl_job_version.rendered_config_json}、{@code config_snapshot_json}）只保存掩码，
 * 真实密码在提交 SeaTunnel 引擎前从 {@code etl_datasource} 读取并注入，避免明文落库与前端预览泄漏。
 * </p>
 *
 * <p>
 * 掩码按字段名递归遍历 JSON 对象/数组完成，不使用字符串替换，因此嵌套对象、数组元素及各类连接器的
 * password 字段都能覆盖；{@code bootstrap.servers} 等非敏感键不受影响。脱敏幂等，对已脱敏配置再次
 * 脱敏结果不变。
 * </p>
 *
 * @author continew
 * @since 5.0.0
 */
public final class EtlSecretUtils {

    /**
     * 固定掩码：长度与字符固定，避免通过掩码长度推断真实密码长度
     */
    public static final String MASK = "******";

    /**
     * 敏感字段名关键字（小写匹配），覆盖 password、sourcePassword、sinkPassword、esPassword、
     * rabbitmqPassword 等常见命名
     */
    private static final String PASSWORD_KEYWORD = "password";

    /**
     * 额外敏感字段名（精确匹配，小写）
     */
    private static final List<String> EXTRA_SECRET_KEYS = List.of("pwd", "passwd");

    /**
     * 渲染配置中的审计元数据节点
     */
    private static final String META_NODE = "_continew";

    /**
     * 元数据中的凭据引用节点
     */
    private static final String CREDENTIALS_NODE = "credentials";

    /**
     * 凭据引用中的角色字段
     */
    private static final String ROLE_FIELD = "role";

    /**
     * 凭据引用中的数组下标字段（DAG 多数据源场景按节点定位）
     */
    private static final String INDEX_FIELD = "index";

    /**
     * 凭据引用中的数据源 ID 字段
     */
    private static final String DATASOURCE_ID_FIELD = "datasourceId";

    /**
     * 源端区段名
     */
    private static final String SOURCE_SECTION = "source";

    /**
     * 目标端区段名
     */
    private static final String SINK_SECTION = "sink";

    /**
     * 独立的 ObjectMapper：仅用于配置 JSON 的结构化遍历与序列化，不启用任何业务定制
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private EtlSecretUtils() {
    }

    /**
     * 脱敏配置 JSON 中的全部密码字段
     *
     * @param json 配置 JSON（可为空）
     * @return 脱敏后的配置 JSON；入参为空时原样返回
     */
    public static String mask(String json) {
        if (StrUtil.isBlank(json)) {
            return json;
        }
        JsonNode root = readTreeOrNull(json);
        if (root == null) {
            // 非 JSON 内容不存在字段级密码，交给渲染阶段拦截，不在展示/保存链路抛错
            return json;
        }
        maskNode(root);
        return writeTree(root);
    }

    /**
     * 判断配置 JSON 中是否仍存在密码掩码
     *
     * @param json 配置 JSON（可为空）
     * @return {@code true}：存在待注入的密码掩码
     */
    public static boolean containsMask(String json) {
        if (StrUtil.isBlank(json)) {
            return false;
        }
        JsonNode root = readTreeOrNull(json);
        return root != null && hasMaskedSecret(root);
    }

    /**
     * 在渲染配置的 {@code _continew.credentials} 中登记数据源引用
     *
     * <p>
     * 版本快照需要通过该引用在提交时定位「当时用的是哪个数据源」，否则脱敏后无法还原密码。
     * DAG 渲染器已按节点写入引用（支持多源多目标），此时不覆盖。
     * </p>
     *
     * @param json               渲染配置 JSON（可为空）
     * @param sourceDatasourceId 源数据源 ID（可为空）
     * @param sinkDatasourceId   目标数据源 ID（可为空）
     * @return 登记数据源引用后的配置 JSON
     */
    public static String bindDatasourceRefs(String json,
        Long sourceDatasourceId,
        Long sinkDatasourceId) {
        if (StrUtil.isBlank(json)) {
            return json;
        }
        JsonNode root = readTree(json);
        if (!root.isObject()) {
            return json;
        }
        ObjectNode rootObject = (ObjectNode) root;
        JsonNode meta = rootObject.get(META_NODE);
        if (meta instanceof ObjectNode existingMeta && existingMeta.has(CREDENTIALS_NODE)) {
            return json;
        }
        ObjectNode metaObject = meta instanceof ObjectNode
            ? (ObjectNode) meta
            : rootObject.putObject(META_NODE);
        ArrayNode credentials = metaObject.putArray(CREDENTIALS_NODE);
        appendRef(credentials, SOURCE_SECTION, null, sourceDatasourceId);
        appendRef(credentials, SINK_SECTION, null, sinkDatasourceId);
        if (credentials.isEmpty()) {
            // 无数据源引用时不保留空数组
            metaObject.remove(CREDENTIALS_NODE);
            return json;
        }
        return writeTree(rootObject);
    }

    /**
     * 提交前注入真实密码：把配置中的密码掩码替换为数据源密码
     *
     * <p>
     * 优先按 {@code _continew.credentials} 中的数据源引用定位注入目标；历史快照没有引用时回退到
     * 任务当前绑定的源/目标数据源。配置中不存在掩码（历史明文快照）时原样返回，保持可重放。
     * 存在掩码但无法解析密码、或注入后仍有残留掩码时直接抛异常，避免把半成品配置提交给引擎。
     * </p>
     *
     * @param json                        已脱敏的配置 JSON（可为空）
     * @param fallbackSourceDatasourceId  无引用信息时使用的源数据源 ID（可为空）
     * @param fallbackSinkDatasourceId    无引用信息时使用的目标数据源 ID（可为空）
     * @param passwordResolver            数据源 ID 到密码的解析器，解析不到时应抛出异常
     * @return 注入真实密码后的配置 JSON
     */
    public static String injectPasswords(String json,
        Long fallbackSourceDatasourceId,
        Long fallbackSinkDatasourceId,
        Function<Long, String> passwordResolver) {
        if (StrUtil.isBlank(json) || !containsMask(json)) {
            return json;
        }
        JsonNode root = readTree(json);
        if (!root.isObject()) {
            return json;
        }
        ObjectNode rootObject = (ObjectNode) root;
        List<CredentialRef> refs = readCredentialRefs(rootObject, fallbackSourceDatasourceId,
            fallbackSinkDatasourceId);
        if (refs.isEmpty()) {
            throw new IllegalStateException("配置中存在密码掩码，但没有可用的数据源引用，无法注入凭据");
        }
        for (CredentialRef ref : refs) {
            String password = passwordResolver.apply(ref.datasourceId);
            if (StrUtil.isBlank(password)) {
                throw new IllegalStateException("数据源 [" + ref.datasourceId + "] 的密码为空，无法注入凭据");
            }
            JsonNode section = rootObject.get(ref.role);
            if (!(section instanceof ArrayNode sectionArray)) {
                continue;
            }
            if (ref.index == null) {
                // 向导模式：源/目标全部节点共用同一数据源
                for (JsonNode node : sectionArray) {
                    replaceMaskedSecret(node, password);
                }
            } else if (ref.index >= 0 && ref.index < sectionArray.size()) {
                // DAG 模式：按节点下标注入对应数据源
                replaceMaskedSecret(sectionArray.get(ref.index), password);
            }
        }
        if (hasMaskedSecret(rootObject)) {
            throw new IllegalStateException("配置中仍存在未注入的密码掩码，请检查数据源绑定后重新发布");
        }
        return writeTree(rootObject);
    }

    /**
     * 递归脱敏：对象中密码字段的值替换为掩码，数组逐元素下探
     *
     * @param node JSON 节点
     */
    private static void maskNode(JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            List<String> fieldNames = new ArrayList<>();
            objectNode.propertyNames().forEach(fieldNames::add);
            for (String fieldName : fieldNames) {
                JsonNode value = objectNode.get(fieldName);
                if (isSecretKey(fieldName) && value.isTextual() && !value.asText().isEmpty()) {
                    objectNode.put(fieldName, MASK);
                } else {
                    maskNode(value);
                }
            }
        } else if (node instanceof ArrayNode arrayNode) {
            arrayNode.forEach(EtlSecretUtils::maskNode);
        }
    }

    /**
     * 递归替换密码掩码为真实密码
     *
     * @param node     JSON 节点
     * @param password 真实密码
     */
    private static void replaceMaskedSecret(JsonNode node, String password) {
        if (node instanceof ObjectNode objectNode) {
            List<String> fieldNames = new ArrayList<>();
            objectNode.propertyNames().forEach(fieldNames::add);
            for (String fieldName : fieldNames) {
                JsonNode value = objectNode.get(fieldName);
                if (isSecretKey(fieldName) && value.isTextual() && MASK.equals(value.asText())) {
                    objectNode.put(fieldName, password);
                } else {
                    replaceMaskedSecret(value, password);
                }
            }
        } else if (node instanceof ArrayNode arrayNode) {
            arrayNode.forEach(child -> replaceMaskedSecret(child, password));
        }
    }

    /**
     * 递归检查是否仍存在密码掩码
     *
     * @param node JSON 节点
     * @return {@code true}：存在未注入的密码掩码
     */
    private static boolean hasMaskedSecret(JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            List<String> fieldNames = new ArrayList<>();
            objectNode.propertyNames().forEach(fieldNames::add);
            for (String fieldName : fieldNames) {
                JsonNode value = objectNode.get(fieldName);
                if (isSecretKey(fieldName) && value.isTextual() && MASK.equals(value.asText())) {
                    return true;
                }
                if (hasMaskedSecret(value)) {
                    return true;
                }
            }
        } else if (node instanceof ArrayNode arrayNode) {
            for (JsonNode child : arrayNode) {
                if (hasMaskedSecret(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 读取配置中的凭据引用；无引用时按回退数据源生成
     *
     * @param root                     配置根节点
     * @param fallbackSourceDatasourceId 回退源数据源 ID
     * @param fallbackSinkDatasourceId   回退目标数据源 ID
     * @return 凭据引用列表
     */
    private static List<CredentialRef> readCredentialRefs(JsonNode root,
        Long fallbackSourceDatasourceId,
        Long fallbackSinkDatasourceId) {
        List<CredentialRef> refs = new ArrayList<>();
        JsonNode credentials = root.path(META_NODE).path(CREDENTIALS_NODE);
        if (credentials.isArray()) {
            for (JsonNode item : credentials) {
                String role = item.path(ROLE_FIELD).asText("");
                long datasourceId = item.path(DATASOURCE_ID_FIELD).asLong(0);
                if (StrUtil.isBlank(role) || datasourceId <= 0) {
                    continue;
                }
                Integer index = item.has(INDEX_FIELD) ? item.path(INDEX_FIELD).asInt() : null;
                refs.add(new CredentialRef(role.toLowerCase(), index, datasourceId));
            }
        }
        if (refs.isEmpty()) {
            if (fallbackSourceDatasourceId != null) {
                refs.add(new CredentialRef(SOURCE_SECTION, null, fallbackSourceDatasourceId));
            }
            if (fallbackSinkDatasourceId != null) {
                refs.add(new CredentialRef(SINK_SECTION, null, fallbackSinkDatasourceId));
            }
        }
        return refs;
    }

    /**
     * 追加一条数据源引用
     *
     * @param credentials   凭据引用数组
     * @param role          角色（source/sink）
     * @param index         数组下标（可为空，为空表示该区段全部节点）
     * @param datasourceId  数据源 ID（可为空）
     */
    private static void appendRef(ArrayNode credentials,
        String role,
        Integer index,
        Long datasourceId) {
        if (datasourceId == null) {
            return;
        }
        ObjectNode ref = credentials.addObject();
        ref.put(ROLE_FIELD, role);
        if (index != null) {
            ref.put(INDEX_FIELD, index);
        }
        ref.put(DATASOURCE_ID_FIELD, datasourceId);
    }

    /**
     * 判断字段名是否为密码字段（忽略大小写）
     *
     * @param fieldName 字段名
     * @return {@code true}：视为密码字段
     */
    public static boolean isSecretKey(String fieldName) {
        String lower = fieldName.toLowerCase(Locale.ROOT);
        return lower.contains(PASSWORD_KEYWORD) || EXTRA_SECRET_KEYS.contains(lower);
    }

    /**
     * 解析配置 JSON
     *
     * @param json 配置 JSON
     * @return JSON 根节点
     */
    private static JsonNode readTree(String json) {
        try {
            return OBJECT_MAPPER.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException("配置 JSON 解析失败，无法处理密码脱敏", e);
        }
    }

    /**
     * 解析配置 JSON，解析失败返回 {@code null}
     *
     * @param json 配置 JSON
     * @return JSON 根节点，非 JSON 内容返回 {@code null}
     */
    private static JsonNode readTreeOrNull(String json) {
        try {
            return OBJECT_MAPPER.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 序列化配置 JSON
     *
     * @param node JSON 根节点
     * @return 序列化结果
     */
    private static String writeTree(JsonNode node) {
        try {
            return OBJECT_MAPPER.writeValueAsString(node);
        } catch (Exception e) {
            throw new IllegalStateException("配置 JSON 序列化失败", e);
        }
    }

    /**
     * 凭据引用：区段、节点下标与数据源 ID
     *
     * @param role         区段（source/sink）
     * @param index        节点下标，为空表示该区段全部节点
     * @param datasourceId 数据源 ID
     */
    private record CredentialRef(String role, Integer index, Long datasourceId) {
    }
}
