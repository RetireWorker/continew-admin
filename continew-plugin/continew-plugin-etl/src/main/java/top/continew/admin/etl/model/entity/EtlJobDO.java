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

package top.continew.admin.etl.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.continew.admin.common.base.model.entity.TenantBaseDO;
import top.continew.admin.etl.enums.EtlJobModeEnum;
import top.continew.admin.etl.enums.EtlJobStatusEnum;
import top.continew.admin.etl.enums.EtlScheduleStatusEnum;
import top.continew.admin.etl.enums.EtlSyncModeEnum;
import top.continew.admin.etl.enums.EtlWriteModeEnum;

import java.io.Serial;

/**
 * ETL 任务实体
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("etl_job")
public class EtlJobDO extends TenantBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 任务名称
     */
    private String jobName;

    /**
     * 任务编码
     */
    private String jobCode;

    /**
     * 任务分类 ID
     */
    private Long categoryId;

    /**
     * 调度 Cron 表达式
     */
    private String scheduleCron;

    /**
     * 任务模式
     */
    private EtlJobModeEnum jobMode;

    /**
     * 同步模式（读取方式）：FULL/INCREMENTAL/CUSTOM_SQL
     */
    private EtlSyncModeEnum syncMode;

    /**
     * 源表名（整表同步时使用）
     */
    private String sourceTable;

    /**
     * 自定义 SQL（SQL同步/自定义SQL模式时使用）
     */
    private String sourceSql;

    /**
     * 目标表名
     */
    private String sinkTable;

    /**
     * 增量字段名（增量同步时使用）
     */
    private String incrementalColumn;

    /**
     * 增量模式：TIMESTAMP/AUTO_INCREMENT
     */
    private String incrementalMode;

    /**
     * 增量起始值（用户指定首次同步起点，留空则按模式智能兜底）
     */
    private String incrementalStartValue;

    /**
     * 上次同步位点值（系统在每次同步成功后自动回写，下次渲染时优先使用）
     */
    private String lastIncrementalValue;

    /**
     * 增量时间窗口（秒），渲染时将起始值回退该秒数，避免数据延迟导致遗漏（默认 60）
     */
    private Integer incrementalWindowSeconds;

    /**
     * 源连接器类型
     */
    private String sourceType;

    /**
     * 目标连接器类型
     */
    private String sinkType;

    /**
     * 源数据源 ID
     */
    private Long sourceDatasourceId;

    /**
     * 目标数据源 ID
     */
    private Long sinkDatasourceId;

    /**
     * 转换配置 JSON
     */
    private String transformConfigJson;

    /**
     * 结构化任务配置 JSON
     */
    private String jobConfigJson;

    /**
     * DAG 画布结构 JSON（拖拽式编辑器专用）
     */
    private String dagJson;

    /**
     * 编辑器模式：WIZARD(向导)/DAG(拖拽)
     */
    private String editorMode;

    /**
     * 字段映射配置 JSON
     */
    private String fieldMappingJson;

    /**
     * 最新发布配置 JSON
     */
    private String publishedConfigJson;

    /**
     * 最新版本号
     */
    private Integer versionNo;

    /**
     * 任务状态
     */
    private EtlJobStatusEnum status;

    /**
     * 调度状态
     */
    private EtlScheduleStatusEnum scheduleStatus;

    /**
     * 调度任务 ID
     */
    private Long scheduleJobId;

    /**
     * 最近一次引擎任务 ID
     */
    private String lastEngineJobId;

    /**
     * 增量配置 JSON
     */
    private String incrementalConfigJson;

    /**
     * 源连接器参数 JSON
     */
    private String sourceConnectorConfigJson;

    /**
     * 目标连接器参数 JSON
     */
    private String sinkConnectorConfigJson;

    /**
     * 多表映射配置 JSON（MULTI_TABLE 模式专用）
     */
    private String multiTableMappingJson;

    /**
     * 目标表主键/唯一键（逗号分隔，用于 upsert 模式）
     */
    private String sinkPrimaryKeys;

    /**
     * 写入方式：INSERT(追加)/UPSERT(更新或插入)/TRUNCATE_INSERT(清空后插入)
     */
    private EtlWriteModeEnum writeMode;

    /**
     * 运行期失败自动重跑次数（0 表示不自动重跑）
     * <p>
     * 作业提交成功后在引擎内运行失败时，按该次数自动重跑；提交阶段的重试由
     * continew.plugin.etl.engine.max-retry 控制。
     * </p>
     */
    private Integer retryCount;

    /**
     * 运行期失败自动重跑间隔（秒）
     */
    private Integer retryIntervalSeconds;

    /**
     * 备注
     */
    private String remark;
}
