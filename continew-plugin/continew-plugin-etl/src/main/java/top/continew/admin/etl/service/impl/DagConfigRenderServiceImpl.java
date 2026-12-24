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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.model.entity.EtlDataSourceDO;
import top.continew.admin.etl.model.resp.DagValidationResult;
import top.continew.admin.etl.service.DagConfigRenderService;
import top.continew.starter.core.exception.BadRequestException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * DAG 配置渲染服务实现
 *
 * <p>
 * 将拖拽式 DAG 画布 JSON 渲染为 SeaTunnel 配置 JSON。与向导模式渲染器
 * ({@link SeaTunnelConfigRenderServiceImpl}) 独立共存，互不干扰。
 * </p>
 *
 * <p>
 * 核心差异：
 * <ul>
 * <li>多数据源：每个 SOURCE/SINK 节点可关联不同数据源，直接填充连接信息，不用全局占位符</li>
 * <li>多 source/sink/transform：天然支持 DAG 结构，拓扑排序串联 plugin_input/plugin_output</li>
 * <li>增量/CDC/UPSERT 下沉为节点属性，不再用全局 syncMode 驱动</li>
 * </ul>
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DagConfigRenderServiceImpl implements DagConfigRenderService {

    /**
     * CDC 插件名后缀，用于判断是否为 CDC Source 节点
     */
    private static final String CDC_PLUGIN_SUFFIX = "-CDC";

    /**
     * JDBC source 插件名
     */
    private static final String JDBC_PLUGIN = "Jdbc";

    private final ObjectMapper objectMapper;
    private final EtlDataSourceMapper dataSourceMapper;
    private final EtlPluginProperties etlPluginProperties;

    @Override
    public String render(String jobCode,
        Long jobId,
        Integer versionNo,
        String dagJson,
        Map<String, String> placeholders) {
        try {
            JsonNode dagRoot = objectMapper.readTree(dagJson);
            JsonNode nodesNode = dagRoot.path("nodes");
            JsonNode edgesNode = dagRoot.path("edges");

            if (!nodesNode.isArray() || nodesNode.isEmpty()) {
                throw new IllegalArgumentException("DAG 画布中没有节点");
            }

            // 收集所有节点
            List<JsonNode> nodes = new ArrayList<>();
            Map<String, JsonNode> nodeMap = new HashMap<>();
            nodesNode.forEach(node -> {
                nodes.add(node);
                nodeMap.put(node.path("id").asText(), node);
            });

            // 收集所有边，构建邻接表和入度表
            List<EdgeInfo> edges = new ArrayList<>();
            Map<String, List<String>> adjacency = new HashMap<>();
            Map<String, Integer> inDegree = new HashMap<>();
            for (JsonNode node : nodes) {
                String id = node.path("id").asText();
                adjacency.put(id, new ArrayList<>());
                inDegree.put(id, 0);
            }
            if (edgesNode.isArray()) {
                edgesNode.forEach(edge -> {
                    String source = edge.path("source").asText();
                    String target = edge.path("target").asText();
                    if (!source.isEmpty() && !target.isEmpty()) {
                        edges.add(new EdgeInfo(edge.path("id").asText(), source, target));
                        adjacency.get(source).add(target);
                        inDegree.merge(target, 1, Integer::sum);
                    }
                });
            }

            // 拓扑排序（Kahn 算法），检测环
            List<String> topoOrder = topologicalSort(nodeMap.keySet(), adjacency, inDegree);

            // 构建 plugin_output 映射：nodeId -> {nodeId}_output
            Map<String, String> pluginOutputMap = new HashMap<>();
            for (String nodeId : topoOrder) {
                pluginOutputMap.put(nodeId, nodeId + "_output");
            }

            // 构建 plugin_input 映射：targetNodeId -> [sourceNodeId 的 plugin_output, ...]
            // 一个节点可能有多条入边，SeaTunnel 支持 plugin_input 为数组
            Map<String, List<String>> pluginInputMap = new HashMap<>();
            // 反向邻接：targetNodeId -> [sourceNodeId, ...]，用于定位 SINK 上游的 FieldMapper
            Map<String, List<String>> upstreamNodeIds = new HashMap<>();
            for (EdgeInfo edge : edges) {
                pluginInputMap.computeIfAbsent(edge.target, k -> new ArrayList<>())
                    .add(pluginOutputMap.get(edge.source));
                upstreamNodeIds.computeIfAbsent(edge.target, k -> new ArrayList<>())
                    .add(edge.source);
            }

            // 推断 job.mode：有 CDC Source 节点 -> STREAMING，否则 BATCH
            String jobMode = "BATCH";
            for (JsonNode node : nodes) {
                if (isSourceNode(node) && isCdcPlugin(node.path("pluginName").asText())) {
                    jobMode = "STREAMING";
                    break;
                }
            }

            // 构建最终 SeaTunnel 配置 JSON
            ObjectNode config = objectMapper.createObjectNode();

            // env 节点
            ObjectNode env = config.putObject("env");
            env.put("job.name", jobCode);
            env.put("job.mode", jobMode);

            // 审计元数据
            ObjectNode meta = config.putObject("_continew");
            meta.put("jobId", jobId);
            meta.put("versionNo", versionNo);
            meta.put("editorMode", "DAG");
            // 凭据引用：记录每个 source/sink 节点绑定的数据源，持久化脱敏后据此注入真实密码
            ArrayNode credentialRefs = meta.putArray("credentials");

            // 按拓扑顺序构建 source/transform/sink 数组
            ArrayNode sourceArray = config.putArray("source");
            ArrayNode transformArray = config.putArray("transform");
            ArrayNode sinkArray = config.putArray("sink");

            // 预加载数据源缓存（避免重复查询同一个数据源）
            Map<Long, EtlDataSourceDO> dataSourceCache = new HashMap<>();
            Map<String, FieldMapperOutput> fieldMapperOutputs = buildFieldMapperOutputs(nodes);

            for (String nodeId : topoOrder) {
                JsonNode node = nodeMap.get(nodeId);
                String kind = node.path("kind").asText();
                String pluginName = node.path("pluginName").asText();
                JsonNode nodeConfig = node.path("config");

                ObjectNode pluginNode = objectMapper.createObjectNode();
                pluginNode.put("plugin_name", pluginName);
                pluginNode.put("result_table_name", pluginOutputMap.get(nodeId));

                // 设置 plugin_input（如果有入边）
                List<String> inputs = pluginInputMap.get(nodeId);
                if (inputs != null && !inputs.isEmpty()) {
                    if (inputs.size() == 1) {
                        pluginNode.put("plugin_input", inputs.get(0));
                    } else {
                        ArrayNode inputArray = pluginNode.putArray("plugin_input");
                        inputs.forEach(inputArray::add);
                    }
                }

                // 合并节点 config 中的用户配置参数
                if (nodeConfig.isObject()) {
                    nodeConfig.properties().forEach(entry -> {
                        // 跳过由渲染器管理的字段
                        String key = entry.getKey();
                        if (!"plugin_name".equals(key) && !"result_table_name".equals(key)
                            && !"plugin_input"
                                .equals(key)
                            && !"plugin_output".equals(key)) {
                            pluginNode.set(key, entry.getValue());
                        }
                    });
                }

                // 按节点类型处理数据源连接信息和特殊配置
                switch (kind) {
                    case "SOURCE" -> {
                        injectSourceConnection(pluginNode, node, dataSourceCache);
                        // CDC Source 节点设置 server-id（未显式配置时使用插件配置的起始值）
                        if (isCdcPlugin(pluginName) && !pluginNode.has("server-id")) {
                            pluginNode.put("server-id",
                                etlPluginProperties.getCdc().getServerIdStart());
                        }
                        sourceArray.add(pluginNode);
                        appendCredentialRef(credentialRefs, "source", sourceArray.size() - 1, node);
                    }
                    case "TRANSFORM" -> {
                        // FieldMapper 插件：按映射类型分类生成 transform 节点
                        // 前端 fieldMappings 为 FieldMappingItem 数组，包含 type 字段（AUTO/MANUAL/DEFAULT/CONSTANT/EXPRESSION/REPLACE）
                        // 分类规则：
                        //   AUTO/MANUAL -> FieldMapper 节点（field_mapper: {sourceField -> targetField}）
                        //   DEFAULT/CONSTANT/EXPRESSION -> Sql 节点（SELECT *, 值/表达式 AS targetField）
                        //   REPLACE -> 每个字段独立 Replace 节点
                        // 一个画布节点可能生成多个 transform 节点，需要链式串联 plugin_input/result_table_name
                        boolean handledByFieldMapper = false;
                        if ("FieldMapper".equals(pluginName)) {
                            JsonNode fieldMappings = node.path("fieldMappings");
                            List<ObjectNode> fmTransforms =
                                buildFieldMapperTransforms(fieldMappings);
                            if (!fmTransforms.isEmpty()) {
                                // 链式串联：第一个节点使用画布节点的 plugin_input，
                                // 后续节点使用前一个节点的 result_table_name 作为 plugin_input，
                                // 最后一个节点使用画布节点的 result_table_name
                                String canvasInput = pluginNode.path("plugin_input").asText(null);
                                String canvasOutput =
                                    pluginNode.path("result_table_name").asText(null);
                                String prevOutput = canvasInput;
                                for (int i = 0; i < fmTransforms.size(); i++) {
                                    ObjectNode transform = fmTransforms.get(i);
                                    String chainTableName = (i == fmTransforms.size() - 1)
                                        ? canvasOutput
                                        : canvasOutput + "_chain_" + i;
                                    transform.put("result_table_name", chainTableName);
                                    if (prevOutput != null) {
                                        transform.put("plugin_input", prevOutput);
                                    }
                                    prevOutput = chainTableName;
                                    transformArray.add(transform);
                                }
                                handledByFieldMapper = true;
                            }
                        }
                        // Filter 插件：根据前端 filterMode + filterFields 生成 SeaTunnel 字段过滤配置
                        // SeaTunnel Filter 插件要求 include_fields 或 exclude_fields（二选一，数组格式）
                        // 前端 filterMode: INCLUDE -> include_fields, EXCLUDE -> exclude_fields
                        if ("Filter".equals(pluginName)) {
                            String filterMode = node.path("filterMode").asText("INCLUDE");
                            JsonNode filterFields = node.path("filterFields");
                            if (filterFields.isArray() && !filterFields.isEmpty()) {
                                String fieldName = "INCLUDE".equals(filterMode) ? "include_fields"
                                    : "exclude_fields";
                                ArrayNode fields = pluginNode.putArray(fieldName);
                                for (JsonNode field : filterFields) {
                                    String name = field.asText("");
                                    if (!name.isEmpty()) {
                                        fields.add(name);
                                    }
                                }
                            }
                        }
                        // Sql 转换插件：将前端 transformSql 设为 SeaTunnel 要求的 query 字段
                        if ("Sql".equals(pluginName)) {
                            String transformSql = node.path("transformSql").asText("");
                            if (!transformSql.isEmpty()) {
                                pluginNode.put("query", transformSql);
                            }
                        }
                        // Replace 插件：将前端 replaceField + replaceRules 转为 SeaTunnel Replace 配置
                        // SeaTunnel Replace 插件参数（非 Map 格式）：
                        //   replace_field: 要替换的字段名
                        //   pattern: 要被替换的旧字符串
                        //   replacement: 替换后的新字符串
                        //   is_regex: 是否正则（默认 false）
                        //   replace_first: 是否只替换第一个（默认 false）
                        // 前端 replaceRules 为 [{key: 原值, value: 新值}] 数组，取第一条作为 pattern/replacement
                        if ("Replace".equals(pluginName)) {
                            String replaceField = node.path("replaceField").asText("");
                            JsonNode replaceRules = node.path("replaceRules");
                            if (!replaceField.isEmpty() && replaceRules.isArray()
                                && !replaceRules.isEmpty()) {
                                pluginNode.put("replace_field", replaceField);
                                JsonNode firstRule = replaceRules.get(0);
                                String pattern = firstRule.path("key").asText("");
                                String replacement = firstRule.path("value").asText("");
                                if (!pattern.isEmpty()) {
                                    pluginNode.put("pattern", pattern);
                                }
                                if (!replacement.isEmpty()) {
                                    pluginNode.put("replacement", replacement);
                                }
                            }
                        }
                        // FieldMapper 多类型映射已自行添加 transform 节点，跳过重复添加
                        if (!handledByFieldMapper) {
                            transformArray.add(pluginNode);
                        }
                    }
                    case "SINK" -> {
                        injectSinkConnection(pluginNode, node, dataSourceCache);
                        applySinkWriteMode(pluginNode, node,
                            upstreamFieldMapperOutput(nodeId, upstreamNodeIds,
                                fieldMapperOutputs));
                        sinkArray.add(pluginNode);
                        appendCredentialRef(credentialRefs, "sink", sinkArray.size() - 1, node);
                    }
                    default -> log.warn("未知节点类型 [{}]，节点 ID: {}", kind, nodeId);
                }
            }

            return objectMapper.writeValueAsString(config);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            log.error("DAG 配置渲染失败", e);
            throw new IllegalArgumentException("DAG 配置渲染失败: " + e.getMessage(), e);
        }
    }

    @Override
    public DagValidationResult validate(String dagJson) {
        DagValidationResult result = new DagValidationResult();
        if (dagJson == null || dagJson.isBlank()) {
            result.addError("DAG 画布 JSON 不能为空");
            return result;
        }

        try {
            JsonNode dagRoot = objectMapper.readTree(dagJson);
            JsonNode nodesNode = dagRoot.path("nodes");
            JsonNode edgesNode = dagRoot.path("edges");

            if (!nodesNode.isArray() || nodesNode.isEmpty()) {
                result.addError("DAG 画布中没有节点");
                return result;
            }

            // 收集节点信息
            List<JsonNode> nodes = new ArrayList<>();
            Map<String, JsonNode> nodeMap = new HashMap<>();
            Set<String> nodeIds = new HashSet<>();
            boolean hasSource = false;
            boolean hasSink = false;
            for (JsonNode node : nodesNode) {
                String id = node.path("id").asText();
                String kind = node.path("kind").asText();
                String pluginName = node.path("pluginName").asText();
                if (id.isEmpty()) {
                    result.addError("存在没有 ID 的节点");
                    continue;
                }
                if (nodeIds.contains(id)) {
                    result.addError("节点 ID 重复: " + id);
                    continue;
                }
                nodeIds.add(id);
                nodeMap.put(id, node);
                nodes.add(node);

                // 校验必须有 pluginName
                if (pluginName.isBlank()) {
                    result.addError("节点 [" + id + "] 没有 pluginName");
                }

                if ("SOURCE".equals(kind)) {
                    hasSource = true;
                    // SOURCE/SINK 的 JDBC 类型必须有 datasourceId
                    if (JDBC_PLUGIN.equals(pluginName) || isCdcPlugin(pluginName)) {
                        if (node.path("datasourceId").isNull()
                            || node.path("datasourceId").asText().isEmpty() || node
                                .path("datasourceId")
                                .asLong() == 0) {
                            result.addError("SOURCE 节点 [" + id + "] 使用 JDBC/CDC 插件但未关联数据源");
                        }
                    }
                } else if ("SINK".equals(kind)) {
                    hasSink = true;
                    if (JDBC_PLUGIN.equals(pluginName)) {
                        if (node.path("datasourceId").isNull()
                            || node.path("datasourceId").asText().isEmpty() || node
                                .path("datasourceId")
                                .asLong() == 0) {
                            result.addError("SINK 节点 [" + id + "] 使用 JDBC 插件但未关联数据源");
                        }
                    }
                }
            }

            // 至少 1 个 SOURCE
            if (!hasSource) {
                result.addError("DAG 画布中至少需要 1 个 SOURCE 节点");
            }
            // 至少 1 个 SINK
            if (!hasSink) {
                result.addError("DAG 画布中至少需要 1 个 SINK 节点");
            }

            // 收集边信息
            Map<String, List<String>> adjacency = new HashMap<>();
            Map<String, Integer> inDegree = new HashMap<>();
            for (String id : nodeIds) {
                adjacency.put(id, new ArrayList<>());
                inDegree.put(id, 0);
            }
            Set<String> nodesWithIncomingEdge = new HashSet<>();
            if (edgesNode.isArray()) {
                for (JsonNode edge : edgesNode) {
                    String source = edge.path("source").asText();
                    String target = edge.path("target").asText();
                    if (!source.isEmpty() && !target.isEmpty()) {
                        if (!nodeIds.contains(source)) {
                            result.addError("边的源节点不存在: " + source);
                            continue;
                        }
                        if (!nodeIds.contains(target)) {
                            result.addError("边的目标节点不存在: " + target);
                            continue;
                        }
                        adjacency.get(source).add(target);
                        inDegree.merge(target, 1, Integer::sum);
                        nodesWithIncomingEdge.add(target);
                    }
                }
            }

            // 环检测（基于 Kahn 算法的拓扑排序）
            if (!hasCycle(nodeIds, adjacency, inDegree)) {
                result.addError("DAG 画布中存在环，无法进行拓扑排序");
            }

            // SINK 节点必须有至少一条入边
            for (JsonNode node : nodes) {
                String id = node.path("id").asText();
                String kind = node.path("kind").asText();
                if ("SINK".equals(kind) && !nodesWithIncomingEdge.contains(id)) {
                    result.addError("SINK 节点 [" + id + "] 没有入边，数据无法流入");
                }
            }

            // 警告：孤立节点（无入边也无出边）
            for (JsonNode node : nodes) {
                String id = node.path("id").asText();
                if (!nodesWithIncomingEdge.contains(id) && adjacency.get(id).isEmpty()) {
                    result.addWarning("节点 [" + id + "] 是孤立的（没有入边也没有出边）");
                }
            }

        } catch (Exception e) {
            result.addError("DAG JSON 解析失败: " + e.getMessage());
        }

        return result;
    }

    /**
     * 拓扑排序（Kahn 算法）
     *
     * @param nodeIds   节点 ID 集合
     * @param adjacency 邻接表
     * @param inDegree  入度表
     * @return 拓扑顺序的节点 ID 列表
     * @throws IllegalArgumentException 存在环时抛出
     */
    private List<String> topologicalSort(Set<String> nodeIds,
        Map<String, List<String>> adjacency,
        Map<String, Integer> inDegree) {
        // 复制入度表，避免修改原始数据
        Map<String, Integer> inDegreeCopy = new HashMap<>(inDegree);
        Queue<String> queue = new LinkedList<>();
        for (String id : nodeIds) {
            if (inDegreeCopy.get(id) == 0) {
                queue.offer(id);
            }
        }
        List<String> result = new ArrayList<>();
        while (!queue.isEmpty()) {
            String current = queue.poll();
            result.add(current);
            for (String neighbor : adjacency.get(current)) {
                int newDegree = inDegreeCopy.get(neighbor) - 1;
                inDegreeCopy.put(neighbor, newDegree);
                if (newDegree == 0) {
                    queue.offer(neighbor);
                }
            }
        }
        if (result.size() != nodeIds.size()) {
            throw new IllegalArgumentException("DAG 画布中存在环，无法进行拓扑排序");
        }
        return result;
    }

    /**
     * 环检测（基于 Kahn 算法）
     *
     * @param nodeIds   节点 ID 集合
     * @param adjacency 邻接表
     * @param inDegree  入度表
     * @return true=无环，false=有环
     */
    private boolean hasCycle(Set<String> nodeIds, Map<String, List<String>> adjacency,
        Map<String, Integer> inDegree) {
        Map<String, Integer> inDegreeCopy = new HashMap<>(inDegree);
        Queue<String> queue = new LinkedList<>();
        for (String id : nodeIds) {
            if (inDegreeCopy.get(id) == 0) {
                queue.offer(id);
            }
        }
        int count = 0;
        while (!queue.isEmpty()) {
            String current = queue.poll();
            count++;
            for (String neighbor : adjacency.get(current)) {
                int newDegree = inDegreeCopy.get(neighbor) - 1;
                inDegreeCopy.put(neighbor, newDegree);
                if (newDegree == 0) {
                    queue.offer(neighbor);
                }
            }
        }
        return count == nodeIds.size();
    }

    /**
     * 登记节点绑定的数据源引用
     *
     * <p>
     * 持久化配置会脱敏，提交引擎时需要凭据引用还原密码；DAG 允许多源多目标，
     * 因此按「区段 + 数组下标」定位，而非只记录任务级的源/目标数据源。
     * </p>
     *
     * @param credentialRefs 凭据引用数组
     * @param role           区段（source/sink）
     * @param index          节点在区段数组中的下标
     * @param dagNode        DAG 画布节点
     */
    private void appendCredentialRef(ArrayNode credentialRefs,
        String role,
        int index,
        JsonNode dagNode) {
        long datasourceId = dagNode.path("datasourceId").asLong(0);
        if (datasourceId <= 0) {
            return;
        }
        ObjectNode ref = credentialRefs.addObject();
        ref.put("role", role);
        ref.put("index", index);
        ref.put("datasourceId", datasourceId);
    }

    /**
     * 注入 SOURCE 节点的数据源连接信息
     *
     * <p>
     * 根据插件类型区分 JDBC Source 和 CDC Source：
     * <ul>
     * <li>JDBC Source: url=jdbcUrl, driver=driverClassName, username, password,
     * query=customSql 或 SELECT * FROM tableName</li>
     * <li>CDC Source: hostname=host, port=port, username, password,
     * database-names=[databaseName], table-names 从 config 中取</li>
     * </ul>
     * </p>
     *
     * @param pluginNode      SeaTunnel 插件配置节点
     * @param dagNode         DAG 画布节点
     * @param dataSourceCache 数据源缓存（避免重复查询）
     */
    private void injectSourceConnection(ObjectNode pluginNode,
        JsonNode dagNode,
        Map<Long, EtlDataSourceDO> dataSourceCache) {
        Long datasourceId = dagNode.path("datasourceId").asLong(0);
        if (datasourceId == 0) {
            return;
        }
        EtlDataSourceDO ds =
            dataSourceCache.computeIfAbsent(datasourceId, dataSourceMapper::selectById);
        if (ds == null) {
            return;
        }
        String pluginName = dagNode.path("pluginName").asText();
        if (isCdcPlugin(pluginName)) {
            // CDC Source: hostname/port/username/password/database-names/table-names
            pluginNode.put("hostname", ds.getHost() != null ? ds.getHost() : "");
            pluginNode.put("port", ds.getPort() != null ? ds.getPort() : 0);
            pluginNode.put("username", ds.getUsername() != null ? ds.getUsername() : "");
            pluginNode.put("password", ds.getPassword() != null ? ds.getPassword() : "");
            if (!pluginNode.has("database-names") && ds.getDatabaseName() != null) {
                pluginNode.putArray("database-names").add(ds.getDatabaseName());
            }
            // table-names 由用户在 config 中配置，不自动填充
        } else {
            // JDBC Source: url/driver/username/password/query
            pluginNode.put("url", ds.getJdbcUrl() != null ? ds.getJdbcUrl() : "");
            String driver = resolveDriverClassName(ds);
            if (!driver.isEmpty()) {
                pluginNode.put("driver", driver);
            }
            pluginNode.put("username", ds.getUsername() != null ? ds.getUsername() : "");
            pluginNode.put("password", ds.getPassword() != null ? ds.getPassword() : "");
            // 注入 query 字段：SeaTunnel JDBC 连接器必须有 query 才能初始化
            // 优先使用自定义 SQL（SQL 模式），其次用表名生成 SELECT * FROM（TABLE 模式）
            if (!pluginNode.has("query")) {
                String customSql = dagNode.path("customSql").asText("");
                if (!customSql.isEmpty()) {
                    pluginNode.put("query", customSql);
                } else {
                    String tableName = dagNode.path("tableName").asText("");
                    if (!tableName.isEmpty()) {
                        pluginNode.put("query", "SELECT * FROM " + tableName);
                    }
                }
            }
        }
    }

    /**
     * 注入 SINK 节点的数据源连接信息
     *
     * <p>
     * JDBC Sink: url=jdbcUrl, driver=driverClassName, username, password,
     * 额外加 database, table（从 config 中取）, generate_sink_sql=true；
     * Oracle 场景 database 与 schema 同值（SeaTunnel 校验器与 save mode 均依赖该键存在且非空）；
     * 达梦场景注入 schema 并关闭建库类 save mode（达梦 catalog 不支持 createDatabase）
     * </p>
     *
     * @param pluginNode      SeaTunnel 插件配置节点
     * @param dagNode         DAG 画布节点
     * @param dataSourceCache 数据源缓存（避免重复查询）
     */
    private void injectSinkConnection(ObjectNode pluginNode,
        JsonNode dagNode,
        Map<Long, EtlDataSourceDO> dataSourceCache) {
        Long datasourceId = dagNode.path("datasourceId").asLong(0);
        if (datasourceId == 0) {
            return;
        }
        EtlDataSourceDO ds =
            dataSourceCache.computeIfAbsent(datasourceId, dataSourceMapper::selectById);
        if (ds == null) {
            return;
        }
        // JDBC Sink: url/driver/username/password/database/table/generate_sink_sql
        pluginNode.put("url", ds.getJdbcUrl() != null ? ds.getJdbcUrl() : "");
        String driver = resolveDriverClassName(ds);
        if (!driver.isEmpty()) {
            pluginNode.put("driver", driver);
        }
        pluginNode.put("username", ds.getUsername() != null ? ds.getUsername() : "");
        pluginNode.put("password", ds.getPassword() != null ? ds.getPassword() : "");
        // Oracle：save mode 的表存在性判断依赖 schema，缺失或小写（如登录用户名）都会因
        // 数据字典统一存大写而匹配不到，误判表不存在进而重建表（ORA-00955），统一规整为大写
        if (EtlDbTypeEnum.ORACLE == ds.getDbType()) {
            if (!pluginNode.has("schema")) {
                String schema = (ds.getSchemaName() != null && !ds.getSchemaName().isBlank())
                    ? ds.getSchemaName() : ds.getUsername();
                if (schema != null && !schema.isBlank()) {
                    pluginNode.put("schema", normalizeSchema(schema));
                }
            } else if (!pluginNode.path("schema").asText("").isBlank()) {
                // 用户显式配置的 schema 同样规整为大写，避免 save mode 误判表不存在
                pluginNode.put("schema", normalizeSchema(pluginNode.path("schema").asText()));
            }
            // SeaTunnel 2.3.13 JDBC Sink：generate_sink_sql=true 时校验器强制要求 database 键存在，
            // 否则报 "Unable to create a sink for identifier 'Jdbc'"；且 save mode handler 依赖
            // database 非空才生效（JdbcSink#getCatalog 对空白值直接返回 empty）。写入 SQL 由
            // OracleDialect#tableIdentifier 生成，只使用含 schema 的两段表名，database 参数被忽略，
            // 故与 schema 同值注入即可（schema 大写规整后取值，保证两者一致）；三段表路径仅出现在
            // SeaTunnel 内部 TablePath 日志显示中，不影响实际 SQL
            if (pluginNode.has("schema")) {
                String schemaValue = pluginNode.path("schema").asText("");
                if (!schemaValue.isBlank()) {
                    pluginNode.put("database", schemaValue);
                }
            }
        } else if (EtlDbTypeEnum.POSTGRESQL == ds.getDbType()
            || EtlDbTypeEnum.OPENGAUSS == ds.getDbType()) {
            // PostgreSQL/openGauss：save mode 的表存在性判断依赖 schema（PostgresCatalog 按
            // table_schema 过滤 information_schema.tables），schema 缺失时查询匹配不到记录，
            // 会误判表不存在进而自动建表，报 relation "xxx" already exists 导致提交失败，
            // 统一注入 schema（优先级：节点显式配置 > 数据源 schemaName > 默认 public）
            if (!pluginNode.has("schema") || pluginNode.path("schema").asText("").isBlank()) {
                String schema = (ds.getSchemaName() != null && !ds.getSchemaName().isBlank())
                    ? ds.getSchemaName().trim() : "public";
                pluginNode.put("schema", schema);
            }
            if (ds.getDatabaseName() != null && !pluginNode.has("database")) {
                pluginNode.put("database", ds.getDatabaseName());
            }
        } else if (EtlDbTypeEnum.DAMENG == ds.getDbType()) {
            // 达梦：save mode 的表存在性判断依赖 schema（all_tables.owner），且 catalog 不支持
            // createDatabase，schema 缺失会误判表不存在并进入建库分支（API-09 Handle save mode failed）
            if (!pluginNode.has("schema") || pluginNode.path("schema").asText("").isBlank()) {
                String schema = (ds.getSchemaName() != null && !ds.getSchemaName().isBlank())
                    ? ds.getSchemaName() : ds.getUsername();
                if (schema != null && !schema.isBlank()) {
                    pluginNode.put("schema", normalizeSchema(schema));
                }
            } else {
                pluginNode.put("schema", normalizeSchema(pluginNode.path("schema").asText()));
            }
            applyDamengSchemaSaveMode(pluginNode);
            if (ds.getDatabaseName() != null && !pluginNode.has("database")) {
                pluginNode.put("database", ds.getDatabaseName());
            }
        } else if (ds.getDatabaseName() != null && !pluginNode.has("database")) {
            pluginNode.put("database", ds.getDatabaseName());
        }
        // 注入 table 字段：SeaTunnel JDBC Sink 必须有 table 才能初始化
        // 从 DAG 节点顶层 tableName 取，如果用户已配置则不覆盖
        if (!pluginNode.has("table")) {
            String tableName = dagNode.path("tableName").asText("");
            if (!tableName.isEmpty()) {
                pluginNode.put("table", tableName);
            }
        }
        if (!pluginNode.has("generate_sink_sql")) {
            pluginNode.put("generate_sink_sql", true);
        }
    }

    /**
     * 规整 Oracle/达梦 schema：去除首尾空白与包裹双引号，并统一转大写
     *
     * <p>Oracle/达梦数据字典（如 all_tables.owner）统一以大写存储未加引号的标识符，
     * save mode 表存在性判断使用小写 schema 会匹配不到记录，误判表不存在而执行重建。</p>
     *
     * @param schema 原始 schema 值
     * @return 规整后的大写 schema
     */
    private String normalizeSchema(String schema) {
        String value = schema.trim();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return value.toUpperCase();
    }

    /**
     * 收敛达梦 Sink 节点的 schema save mode，避免引擎调用不支持的建库操作
     *
     * <p>SeaTunnel 2.3.13 的 Jdbc sink 缺省 schema_save_mode=CREATE_SCHEMA_WHEN_NOT_EXIST，建表前会调用
     * catalog.databaseExists，未命中即 createDatabase；达梦 catalog 的 createDatabaseInternal 直接抛
     * UnsupportedOperationException，提交报 API-09 Handle save mode failed。CREATE_SCHEMA_WHEN_NOT_EXIST
     * 与 RECREATE_SCHEMA 都会走到该分支，而达梦 schema 即数据库用户，只能由平台 DDL 能力预先创建，
     * 故统一收敛为 IGNORE；用户显式配置的 IGNORE、ERROR_WHEN_SCHEMA_NOT_EXIST 保持不变。</p>
     *
     * @param pluginNode SeaTunnel 插件配置节点
     */
    private void applyDamengSchemaSaveMode(ObjectNode pluginNode) {
        String schemaSaveMode = pluginNode.path("schema_save_mode").asText("");
        if (schemaSaveMode.isBlank()
            || "CREATE_SCHEMA_WHEN_NOT_EXIST".equalsIgnoreCase(schemaSaveMode)
            || "RECREATE_SCHEMA".equalsIgnoreCase(schemaSaveMode)) {
            pluginNode.put("schema_save_mode", "IGNORE");
        }
    }

    /**
     * 根据 SINK 节点的 writeMode 属性调整配置
     *
     * <ul>
     * <li>writeMode=UPSERT: 加 primary_keys + enable_upsert=true</li>
     * <li>writeMode=TRUNCATE / TRUNCATE_INSERT: 加 data_save_mode=DROP_DATA（已显式配置时不覆盖）</li>
     * </ul>
     *
     * <p>UPSERT 的 primary_keys 需按上游 FieldMapper 的输出字段规整，详见
     * {@link #resolvePrimaryKeys(List, FieldMapperOutput)}。</p>
     *
     * @param pluginNode     SeaTunnel 插件配置节点
     * @param dagNode        DAG 画布节点
     * @param upstreamOutput 上游 FieldMapper 的输出字段信息，上游不在渲染期可推断时为 null
     */
    private void applySinkWriteMode(ObjectNode pluginNode,
        JsonNode dagNode,
        FieldMapperOutput upstreamOutput) {
        String writeMode =
            dagNode.path("writeMode").asText(dagNode.path("config").path("writeMode").asText(""));
        if ("UPSERT".equalsIgnoreCase(writeMode)) {
            if (!pluginNode.has("enable_upsert")) {
                pluginNode.put("enable_upsert", true);
            }
            List<String> primaryKeys = collectSinkPrimaryKeys(pluginNode, dagNode);
            // 上游不是 FieldMapper 时无法在渲染期推断列名，保持连接器参数里的原样配置
            boolean resolvable = upstreamOutput != null || !pluginNode.has("primary_keys");
            if (!primaryKeys.isEmpty() && resolvable) {
                ArrayNode pkNode = pluginNode.arrayNode();
                resolvePrimaryKeys(primaryKeys, upstreamOutput).forEach(pkNode::add);
                pluginNode.set("primary_keys", pkNode);
            }
        } else if ("TRUNCATE".equalsIgnoreCase(writeMode)
            || "TRUNCATE_INSERT".equalsIgnoreCase(writeMode)) {
            if (!pluginNode.has("data_save_mode")) {
                pluginNode.put("data_save_mode", "DROP_DATA");
            }
        }
    }

    /**
     * 收集 SINK 节点上配置的主键字段
     *
     * <p>优先级：连接器参数中的 primary_keys → 顶层 primaryKeys（驼峰，前端「主键字段」输入框）
     * → config.primary_keys（下划线，逗号分隔字符串或数组）。</p>
     *
     * @param pluginNode SeaTunnel 插件配置节点（已合并连接器参数）
     * @param dagNode    DAG 画布节点
     * @return 主键字段列表，未配置时为空列表
     */
    private List<String> collectSinkPrimaryKeys(ObjectNode pluginNode, JsonNode dagNode) {
        JsonNode configured = pluginNode.path("primary_keys");
        if (!configured.isMissingNode() && !configured.isNull()) {
            return splitFieldNames(configured);
        }
        String pkStr = dagNode.path("primaryKeys").asText("");
        if (pkStr.isEmpty()) {
            pkStr = dagNode.path("config").path("primary_keys").asText("");
        }
        if (!pkStr.isEmpty()) {
            return splitFieldNames(pkStr);
        }
        return splitFieldNames(dagNode.path("config").path("primary_keys"));
    }

    /**
     * 把逗号分隔字符串或数组形式的字段配置拆成字段名列表
     *
     * @param node 字段配置节点
     * @return 去掉空白项后的字段名列表
     */
    private List<String> splitFieldNames(JsonNode node) {
        List<String> fieldNames = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode item : node) {
                addFieldName(fieldNames, item.asText(""));
            }
        } else {
            for (String item : node.asText("").split(",")) {
                addFieldName(fieldNames, item);
            }
        }
        return fieldNames;
    }

    /**
     * 把逗号分隔的字段配置拆成字段名列表
     *
     * @param value 逗号分隔的字段名
     * @return 去掉空白项后的字段名列表
     */
    private List<String> splitFieldNames(String value) {
        List<String> fieldNames = new ArrayList<>();
        for (String item : value.split(",")) {
            addFieldName(fieldNames, item);
        }
        return fieldNames;
    }

    /**
     * 追加去除首尾空白后的字段名，空白项忽略
     *
     * @param fieldNames 字段名列表
     * @param value      单个字段配置
     */
    private void addFieldName(List<String> fieldNames, String value) {
        String trimmed = value.trim();
        if (!trimmed.isEmpty()) {
            fieldNames.add(trimmed);
        }
    }

    /**
     * 规整 UPSERT 主键为上游 FieldMapper 输出的实际字段名
     *
     * <p>SeaTunnel 2.3.13 的 JdbcSink#createWriter 用 primary_keys 在行类型上 indexOf，行类型由
     * FieldMapper 的输出列构成且区分大小写（达梦、Oracle 目标列统一大写）。用户在「主键字段」填源字段名
     * 或小写名时，原样下发会在作业启动阶段抛 can't find field [xxx]，故按输出字段精确匹配、源字段名翻译、
     * 忽略大小写匹配三级解析；仍无法解析说明该字段不会出现在目标行类型中，直接以
     * {@link BadRequestException} 拒绝发布并列出可用字段，避免把必然报错的配置提交给引擎（UPSERT 无主键
     * 时会静默退化为 INSERT 产生重复数据），同时让发布接口原样回显该消息而不是“服务器异常”。</p>
     *
     * <p>上游输出列不完整时（FieldMapper 画布节点只有 DEFAULT/CONSTANT/EXPRESSION 行，Sql 节点
     * SELECT * 会把源表列透传下去），未命中已知列的主键无法判定真伪，保持用户原样配置。</p>
     *
     * @param primaryKeys    用户配置的主键字段
     * @param upstreamOutput 上游 FieldMapper 画布节点的输出字段信息，为 null 时原样返回
     * @return 规整后的主键字段
     */
    private List<String> resolvePrimaryKeys(List<String> primaryKeys,
        FieldMapperOutput upstreamOutput) {
        if (upstreamOutput == null) {
            return primaryKeys;
        }
        List<String> resolved = new ArrayList<>(primaryKeys.size());
        for (String primaryKey : primaryKeys) {
            String column = matchOutputColumn(primaryKey, upstreamOutput);
            if (column == null) {
                column = requireOutputColumn(primaryKey, upstreamOutput);
            }
            if (!resolved.contains(column)) {
                resolved.add(column);
            }
        }
        return resolved;
    }

    /**
     * 解析主键在输出中的实际列名，解析不到时按输出列是否完整决定放行或拒绝
     *
     * @param primaryKey     用户配置的主键字段
     * @param upstreamOutput 上游 FieldMapper 画布节点的输出字段信息
     * @return 输出的实际列名
     */
    private String requireOutputColumn(String primaryKey, FieldMapperOutput upstreamOutput) {
        if (!upstreamOutput.exact()) {
            return primaryKey;
        }
        throw new BadRequestException("SINK 主键字段 [" + primaryKey
            + "] 不在上游字段映射的输出中，UPSERT 要求主键字段与 FieldMapper 输出的字段名一致，可用字段："
            + String.join(", ", upstreamOutput.columns()));
    }

    /**
     * 把主键字段解析为 FieldMapper 输出的实际字段名
     *
     * @param primaryKey     用户配置的主键字段
     * @param upstreamOutput 上游 FieldMapper 画布节点的输出字段信息
     * @return 输出的实际字段名，无法唯一确定时返回 null
     */
    private String matchOutputColumn(String primaryKey, FieldMapperOutput upstreamOutput) {
        Set<String> columns = upstreamOutput.columns();
        if (columns.contains(primaryKey)) {
            return primaryKey;
        }
        String translated = upstreamOutput.sourceToTarget().get(primaryKey);
        if (translated != null) {
            return columns.contains(translated) ? translated : null;
        }
        Set<String> candidates = new LinkedHashSet<>();
        for (String column : columns) {
            if (column.equalsIgnoreCase(primaryKey)) {
                candidates.add(column);
            }
        }
        if (candidates.isEmpty()) {
            for (Map.Entry<String, String> entry : upstreamOutput.sourceToTarget().entrySet()) {
                if (entry.getKey().equalsIgnoreCase(primaryKey) && columns.contains(entry
                    .getValue())) {
                    candidates.add(entry.getValue());
                }
            }
        }
        return candidates.size() == 1 ? candidates.iterator().next() : null;
    }

    /**
     * 构建各 FieldMapper 画布节点的输出字段信息
     *
     * <p>画布节点按 [FieldMapper, Sql, Replace…] 顺序链式渲染：FieldMapper 只输出 field_mapper 中的字段
     * （投影，未映射列不保留），AUTO/MANUAL 行按 sourceField → targetField 生成该映射；DEFAULT/CONSTANT
     * 一定产生列，EXPRESSION 仅在表达式非空时由 Sql 节点以 SELECT * 追加该列。同 sourceField 的多行映射
     * 由 ObjectNode.put 后者覆盖前者，故列集合取最终生效映射的 value，避免集合大于实际 field_mapper。
     * 没有 AUTO/MANUAL 行时节点只渲染 Sql（SELECT * 透传源表列），输出列无法在渲染期穷举。</p>
     *
     * @param nodes DAG 节点列表
     * @return nodeId -> 输出字段信息；没有任何可推断字段的节点不收录
     */
    private Map<String, FieldMapperOutput> buildFieldMapperOutputs(List<JsonNode> nodes) {
        Map<String, FieldMapperOutput> outputs = new HashMap<>();
        for (JsonNode node : nodes) {
            if (!"TRANSFORM".equals(node.path("kind").asText())
                || !"FieldMapper".equals(node.path("pluginName").asText())) {
                continue;
            }
            JsonNode fieldMappings = node.path("fieldMappings");
            if (!fieldMappings.isArray() || fieldMappings.isEmpty()) {
                continue;
            }
            Map<String, String> sourceToTarget = new LinkedHashMap<>();
            Set<String> addedColumns = new LinkedHashSet<>();
            for (JsonNode item : fieldMappings) {
                String type = item.path("type").asText("AUTO");
                String sourceField = item.path("sourceField").asText("");
                String targetField = item.path("targetField").asText("");
                switch (type) {
                    case "AUTO", "MANUAL" -> {
                        if (!sourceField.isEmpty() && !targetField.isEmpty()) {
                            sourceToTarget.put(sourceField, targetField);
                        }
                    }
                    case "DEFAULT", "CONSTANT" -> addColumn(addedColumns, targetField);
                    case "EXPRESSION" -> {
                        // 与渲染侧同条件：空表达式不会生成 Sql 列
                        if (!item.path("expression").asText("").isEmpty()) {
                            addColumn(addedColumns, targetField);
                        }
                    }
                    default -> {
                        /* REPLACE 不产生新列，列名沿用上游 */ }
                }
            }
            Set<String> columns = new LinkedHashSet<>(sourceToTarget.values());
            columns.addAll(addedColumns);
            if (!columns.isEmpty()) {
                outputs.put(node.path("id").asText(), new FieldMapperOutput(columns,
                    sourceToTarget, !sourceToTarget.isEmpty()));
            }
        }
        return outputs;
    }

    /**
     * 追加非空的目标列名
     *
     * @param columns     输出列集合
     * @param targetField 目标字段名
     */
    private void addColumn(Set<String> columns, String targetField) {
        if (!targetField.isEmpty()) {
            columns.add(targetField);
        }
    }

    /**
     * 取 SINK 唯一上游节点的 FieldMapper 输出字段信息
     *
     * @param nodeId              SINK 节点 ID
     * @param upstreamNodeIds     targetNodeId -> [sourceNodeId, ...]
     * @param fieldMapperOutputs  FieldMapper 节点的输出字段信息
     * @return 上游 FieldMapper 的输出字段信息；上游不是唯一节点或不是 FieldMapper 时返回 null
     */
    private FieldMapperOutput upstreamFieldMapperOutput(String nodeId,
        Map<String, List<String>> upstreamNodeIds,
        Map<String, FieldMapperOutput> fieldMapperOutputs) {
        List<String> upstreamIds = upstreamNodeIds.get(nodeId);
        if (upstreamIds == null || upstreamIds.size() != 1) {
            return null;
        }
        return fieldMapperOutputs.get(upstreamIds.get(0));
    }

    /**
     * 判断是否为 SOURCE 节点
     *
     * @param node DAG 画布节点
     * @return true=SOURCE 节点
     */
    private boolean isSourceNode(JsonNode node) {
        return "SOURCE".equals(node.path("kind").asText());
    }

    /**
     * 判断是否为 CDC 插件
     *
     * @param pluginName 插件名
     * @return true=CDC 插件（如 MySQL-CDC、Postgres-CDC 等）
     */
    private boolean isCdcPlugin(String pluginName) {
        return pluginName != null && pluginName.toUpperCase().endsWith(CDC_PLUGIN_SUFFIX);
    }

    /**
     * 解析数据源的 JDBC 驱动类名
     *
     * <p>
     * 优先返回数据源配置的 driverClassName；为空时根据 dbType 推断默认驱动类名，
     * 确保 SeaTunnel JDBC connector 的 driver 必填项始终有值。
     * </p>
     *
     * @param dataSource 数据源实体
     * @return 驱动类名，无法推断时返回空字符串
     */
    private String resolveDriverClassName(EtlDataSourceDO dataSource) {
        if (dataSource.getDriverClassName() != null && !dataSource.getDriverClassName().isBlank()) {
            return dataSource.getDriverClassName();
        }
        if (dataSource.getDbType() == null) {
            return "";
        }
        return switch (dataSource.getDbType()) {
            case MYSQL -> "com.mysql.cj.jdbc.Driver";
            case POSTGRESQL -> "org.postgresql.Driver";
            case OPENGAUSS -> "org.opengauss.Driver";
            case ORACLE -> "oracle.jdbc.OracleDriver";
            case DAMENG -> "dm.jdbc.driver.DmDriver";
            case SQLSERVER -> "com.microsoft.sqlserver.jdbc.SQLServerDriver";
            case KINGBASE -> "com.kingbase8.Driver";
            // 非 JDBC 连接器（Kafka/File/Http/Elasticsearch/RabbitMQ）无 JDBC 驱动
            default -> "";
        };
    }

    /**
     * 根据字段映射数组生成 transform 节点列表
     *
     * <p>
     * 按映射类型分类生成不同类型的 SeaTunnel transform 节点：
     * <ul>
     * <li>AUTO/MANUAL：聚合为一个 FieldMapper 节点（field_mapper: {sourceField -> targetField}）</li>
     * <li>DEFAULT/CONSTANT/EXPRESSION：聚合为一个 Sql 节点（SELECT *, 值/表达式 AS targetField）</li>
     * <li>REPLACE：每个字段生成一个独立的 Replace 节点</li>
     * </ul>
     * 生成的节点不含 plugin_input/result_table_name，由调用方负责链式串联。
     * </p>
     *
     * @param fieldMappings 字段映射数组（FieldMappingItem JSON），可为 null
     * @return transform 节点列表（不含 plugin_input/result_table_name）
     */
    private List<ObjectNode> buildFieldMapperTransforms(JsonNode fieldMappings) {
        List<ObjectNode> transforms = new ArrayList<>();
        if (fieldMappings == null || !fieldMappings.isArray() || fieldMappings.isEmpty()) {
            return transforms;
        }

        // 分类收集：FieldMapper 映射、Sql 映射、Replace 映射
        ObjectNode fieldMapperMappings = objectMapper.createObjectNode();
        StringBuilder sqlSelect = new StringBuilder();
        List<Map.Entry<String, JsonNode>> replaceRules = new ArrayList<>();

        for (JsonNode item : fieldMappings) {
            String type = item.path("type").asText("AUTO");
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
                case "DEFAULT", "CONSTANT" -> {
                    String value = item.path("defaultValue").asText("");
                    String escaped = value.replace("'", "''");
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

        // 生成 FieldMapper transform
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

        // 生成 Replace transform（每个字段一个独立节点）
        for (Map.Entry<String, JsonNode> entry : replaceRules) {
            ObjectNode replaceNode = objectMapper.createObjectNode();
            replaceNode.put("plugin_name", "Replace");
            replaceNode.put("replace_field", entry.getKey());
            JsonNode rule = entry.getValue();
            // replaceRule 为 {原值: 新值} 对象，取第一条作为 pattern/replacement
            // （SeaTunnel Replace 插件每个节点只支持一对 pattern/replacement）
            Iterator<Map.Entry<String, JsonNode>> ruleFields = rule.properties().iterator();
            if (ruleFields.hasNext()) {
                Map.Entry<String, JsonNode> firstRule = ruleFields.next();
                replaceNode.put("pattern", firstRule.getKey());
                replaceNode.put("replacement", firstRule.getValue().asText(""));
            }
            transforms.add(replaceNode);
        }

        return transforms;
    }

    /**
     * 边信息内部模型
     *
     * @param id     边 ID
     * @param source 源节点 ID
     * @param target 目标节点 ID
     */
    private record EdgeInfo(String id, String source, String target) {
    }

    /**
     * FieldMapper 画布节点（含后续 Sql/Replace 链）的输出字段信息
     *
     * @param columns        转换后实际输出的字段名
     * @param sourceToTarget 最终生效的源字段 -> 目标字段映射
     * @param exact          columns 是否为完整输出列（false 表示结果中还含 Sql 节点透传的源表列）
     */
    private record FieldMapperOutput(Set<String> columns, Map<String, String> sourceToTarget,
        boolean exact) {
    }
}
