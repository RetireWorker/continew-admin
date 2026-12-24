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

import top.continew.admin.etl.model.resp.DagValidationResult;

import java.util.Map;

/**
 * DAG 配置渲染服务
 *
 * <p>
 * 将拖拽式 DAG 画布 JSON（etl_job.dag_json）渲染为可提交到 SeaTunnel 引擎的最终配置 JSON。
 * 与 {@link SeaTunnelConfigRenderService}（向导模式渲染器）独立共存，互不干扰：
 * <ul>
 * <li>向导模式：单 source 单 sink，全局占位符替换，渲染逻辑复杂且已稳定</li>
 * <li>DAG 模式：天然支持多 source/sink/transform，拓扑排序串联 plugin_input/output</li>
 * </ul>
 * </p>
 *
 * <p>
 * 渲染算法：
 * <ol>
 * <li>解析 dagJson -> nodes[], edges[]</li>
 * <li>拓扑排序，检测环</li>
 * <li>为每个节点分配 plugin_output: {nodeId}_output</li>
 * <li>为每条边解析 plugin_input：目标节点的 plugin_input = 源节点的 plugin_output</li>
 * <li>构建 SeaTunnel 配置：env + source[] + transform[] + sink[]</li>
 * <li>SOURCE/SINK 节点：查数据源，直接注入连接信息（url/driver/username/password）</li>
 * <li>CDC Source 节点 -> env.job.mode = STREAMING</li>
 * <li>SINK 节点 writeMode=UPSERT -> 加 primary_keys + enable_upsert=true</li>
 * <li>SINK 节点 writeMode=TRUNCATE / TRUNCATE_INSERT -> 加 data_save_mode=DROP_DATA</li>
 * </ol>
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public interface DagConfigRenderService {

    /**
     * 将 DAG 画布 JSON 渲染为 SeaTunnel 配置 JSON
     *
     * <p>
     * 渲染流程：
     * <ol>
     * <li>解析 dagJson，提取节点和边</li>
     * <li>对节点进行拓扑排序（检测环）</li>
     * <li>按拓扑顺序构建 source/transform/sink 数组，串联 plugin_input/plugin_output</li>
     * <li>SOURCE/SINK 节点查数据源注入连接信息（直接填值，不用全局占位符）</li>
     * <li>根据节点属性推断 job.mode（CDC -> STREAMING）</li>
     * <li>根据 SINK 节点 writeMode 调整 sink 配置（UPSERT/TRUNCATE/TRUNCATE_INSERT）</li>
     * </ol>
     * </p>
     *
     * @param jobCode      任务编码（用于 env.job.name）
     * @param jobId        任务 ID（用于审计元数据）
     * @param versionNo    版本号（用于审计元数据）
     * @param dagJson      DAG 画布 JSON
     * @param placeholders 占位符映射（DAG 模式下保留参数，节点数据源连接信息直接填值，
     *                     此参数主要用于全局通用占位符，如 sourceTable/sinkTable 等）
     * @return 渲染后的 SeaTunnel 配置 JSON 字符串
     * @throws IllegalArgumentException dagJson 格式错误或存在环
     */
    String render(String jobCode, Long jobId, Integer versionNo, String dagJson,
        Map<String, String> placeholders);

    /**
     * 校验 DAG 画布 JSON 是否合法
     *
     * <p>
     * 校验规则：
     * <ul>
     * <li>至少 1 个 SOURCE 节点</li>
     * <li>至少 1 个 SINK 节点</li>
     * <li>不能有环（cycle detection）</li>
     * <li>SOURCE/SINK 的 JDBC 类型必须有 datasourceId</li>
     * <li>所有节点必须有 pluginName</li>
     * <li>SINK 节点必须有至少一条入边</li>
     * </ul>
     * </p>
     *
     * @param dagJson DAG 画布 JSON
     * @return 校验结果（包含错误和警告列表）
     */
    DagValidationResult validate(String dagJson);
}
