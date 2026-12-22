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

import top.continew.admin.etl.enums.EtlSyncModeEnum;
import top.continew.admin.etl.enums.EtlWriteModeEnum;

import java.util.List;
import java.util.Map;

/**
 * SeaTunnel 配置渲染服务
 *
 * <p>
 * 将平台侧的结构化任务配置（jobConfigJson）渲染为可提交到 SeaTunnel 引擎的最终配置 JSON。
 * 渲染过程包括：env 注入、增量配置注入、字段映射 transform 注入、转换规则注入、
 * syncMode 调整（truncate/upsert）、多表展开、占位符替换等步骤。
 * </p>
 *
 * @author continew
 * @since 2026/7/21
 */
public interface SeaTunnelConfigRenderService {

    /**
     * 将平台任务配置补齐为可审计的引擎提交体（无增量配置的重载）
     *
     * @param jobCode       任务编码
     * @param jobId         任务 ID
     * @param versionNo     版本号
     * @param jobConfigJson 平台结构化配置 JSON
     * @return 渲染后的 JSON
     */
    String render(String jobCode, Long jobId, Integer versionNo, String jobConfigJson);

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
    String render(String jobCode, Long jobId, Integer versionNo, String jobConfigJson,
        String incrementalConfigJson);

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
    String render(String jobCode,
        Long jobId,
        Integer versionNo,
        String jobConfigJson,
        String incrementalConfigJson,
        String fieldMappingJson);

    /**
     * 根据同步模式、占位符映射渲染 SeaTunnel 配置（完整版）
     * <p>
     * 该方法在原有渲染逻辑基础上：
     * <ul>
     * <li>用 placeholders Map 中的实际值替换配置 JSON 里的 ${sourceHost}、${sourcePort} 等占位符</li>
     * <li>writeMode=TRUNCATE_INSERT 时给 sink 节点设置 data_save_mode=DROP_DATA（清空目标表）</li>
     * <li>writeMode=UPSERT 时给 sink 节点加 primary_keys + enable_upsert=true（更新或插入）</li>
     * <li>writeMode=INSERT 时给 sink 节点设置 data_save_mode=APPEND_DATA（追加写入）</li>
     * <li>syncMode=INCREMENTAL 且 incrementalConfigJson 为空但 incrementalColumn 有值时，构建增量 WHERE 条件</li>
     * <li>sourceType 以 -CDC 结尾时按 CDC 模式渲染（STREAMING + CDC 连接器参数）</li>
     * <li>multiTableMappingJson 非空时将其展开为多组 source/sink 配置</li>
     * </ul>
     *
     * @param jobCode                  任务编码
     * @param jobId                    任务 ID
     * @param versionNo                版本号
     * @param jobConfigJson            平台结构化配置 JSON
     * @param incrementalConfigJson    增量配置 JSON（可为空）
     * @param fieldMappingJson         字段映射配置 JSON（可为空）
     * @param transformConfigJson      转换配置 JSON（Filter/Sql，可为空）
     * @param syncMode                 同步模式/读取方式（FULL/INCREMENTAL/CUSTOM_SQL，可为空）
     * @param sourceTable              源表名
     * @param sourceSql                自定义 SQL
     * @param sinkTable                目标表名
     * @param incrementalColumn        增量字段名
     * @param incrementalMode          增量模式（TIMESTAMP/AUTO_INCREMENT）
     * @param incrementalStartValue    增量起始值（用户指定，可为空，空时智能兜底）
     * @param lastIncrementalValue     上次同步位点值（系统回写，有值时优先于 startValue）
     * @param incrementalWindowSeconds 增量时间窗口（秒），TIMESTAMP 模式下起始值回退该秒数，避免数据延迟遗漏
     * @param placeholders             占位符映射（key 为占位符名不含 ${}，value 为实际值）
     * @param multiTableMappingJson    多表映射配置 JSON（可为空，非空时展开为多 source/sink）
     * @param sinkPrimaryKeys          目标表主键/唯一键（逗号分隔，UPSERT 模式使用，可为空）
     * @param writeMode                写入方式（INSERT/UPSERT/TRUNCATE_INSERT，可为空，空时默认 TRUNCATE_INSERT）
     * @param sourceType               源连接器类型（如 Jdbc、MySQL-CDC，以 -CDC 结尾时按 CDC 模式渲染）
     * @return 渲染后的 JSON 字符串
     */
    String render(String jobCode,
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
        String sourceType);

    /**
     * 根据连接器类型和同步模式自动生成 SeaTunnel 基础配置骨架
     * <p>
     * 根据源/目标连接器类型生成包含 ${} 占位符的最小可用配置 JSON，
     * 用户在此基础上微调即可，无需手动从空白开始编写或选择模板。
     * </p>
     *
     * @param sourceType 源连接器类型（如 Jdbc、MySQL-CDC、Kafka 等）
     * @param sinkType   目标连接器类型（如 Jdbc、Kafka、Console 等）
     * @param syncMode   同步模式（FULL/INCREMENTAL/CUSTOM_SQL，可为空）
     * @param writeMode  写入方式（INSERT/UPSERT/TRUNCATE_INSERT，可为空）
     * @return 基础配置 JSON 字符串（含占位符）
     */
    String generateBaseConfig(String sourceType, String sinkType, String syncMode,
        EtlWriteModeEnum writeMode);

    /**
     * 收集渲染结果中残留的未替换占位符名称
     *
     * @param renderedConfigJson 渲染后的配置 JSON
     * @return 未替换占位符名列表（无残留时返回空列表）
     */
    List<String> findUnresolvedPlaceholders(String renderedConfigJson);

    /**
     * 校验渲染结果中是否残留未替换的占位符
     * <p>
     * 占位符未替换意味着连接信息缺失（如数据源未绑定、非 JDBC 连接器的扩展配置未填写），
     * 提交引擎后才会以难以定位的运行时异常暴露。此处在发布/预览阶段直接拦截并列出缺失项。
     * </p>
     *
     * @param renderedConfigJson 渲染后的配置 JSON
     * @param jobName            任务名称（用于错误提示）
     */
    void validateNoUnresolvedPlaceholders(String renderedConfigJson, String jobName);
}
