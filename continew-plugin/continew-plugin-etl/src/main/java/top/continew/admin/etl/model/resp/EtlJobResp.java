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

package top.continew.admin.etl.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.continew.admin.common.base.model.resp.BaseDetailResp;
import top.continew.admin.etl.enums.EtlJobModeEnum;
import top.continew.admin.etl.enums.EtlJobStatusEnum;
import top.continew.admin.etl.enums.EtlScheduleStatusEnum;
import top.continew.admin.etl.enums.EtlSyncModeEnum;
import top.continew.admin.etl.enums.EtlWriteModeEnum;

import java.io.Serial;

/**
 * ETL 任务响应参数
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "ETL 任务响应参数")
public class EtlJobResp extends BaseDetailResp {

    @Serial
    private static final long serialVersionUID = 1L;

    private String jobName;
    private String jobCode;

    /**
     * 任务分类 ID
     */
    private Long categoryId;

    /**
     * 任务分类名称
     */
    private String categoryName;

    /**
     * 调度 Cron 表达式
     */
    private String scheduleCron;
    private EtlJobModeEnum jobMode;
    private EtlSyncModeEnum syncMode;
    private String sourceTable;
    private String sourceSql;
    private String sinkTable;
    private String incrementalColumn;
    private String incrementalMode;
    /**
     * 增量起始值（用户指定首次同步起点）
     */
    private String incrementalStartValue;
    /**
     * 上次同步位点（系统自动回写）
     */
    private String lastIncrementalValue;
    private String sourceType;
    private String sinkType;
    private Long sourceDatasourceId;
    private Long sinkDatasourceId;
    private String transformConfigJson;
    private String jobConfigJson;
    /**
     * DAG 画布结构 JSON（拖拽式编辑器专用）
     */
    private String dagJson;
    /**
     * 编辑器模式：WIZARD(向导)/DAG(拖拽)
     */
    private String editorMode;
    private String fieldMappingJson;
    private String publishedConfigJson;
    private Integer versionNo;
    private EtlJobStatusEnum status;
    private EtlScheduleStatusEnum scheduleStatus;
    private Long scheduleJobId;
    private String lastEngineJobId;

    /**
     * 增量配置 JSON
     */
    @Schema(description = "增量配置 JSON")
    private String incrementalConfigJson;

    /**
     * 源连接器参数 JSON
     */
    @Schema(description = "源连接器参数 JSON")
    private String sourceConnectorConfigJson;

    /**
     * 目标连接器参数 JSON
     */
    @Schema(description = "目标连接器参数 JSON")
    private String sinkConnectorConfigJson;

    /**
     * 多表映射配置 JSON
     */
    @Schema(description = "多表映射配置 JSON")
    private String multiTableMappingJson;

    /**
     * 目标表主键/唯一键（逗号分隔，UPSERT 模式使用）
     */
    @Schema(description = "目标表主键/唯一键（逗号分隔，UPSERT 模式使用）")
    private String sinkPrimaryKeys;

    /**
     * 写入方式：INSERT(追加)/UPSERT(更新或插入)/TRUNCATE_INSERT(清空后插入)
     */
    @Schema(description = "写入方式：INSERT(追加)/UPSERT(更新或插入)/TRUNCATE_INSERT(清空后插入)")
    private EtlWriteModeEnum writeMode;

    /**
     * 运行期失败自动重跑次数（0 表示不自动重跑）
     */
    @Schema(description = "运行期失败自动重跑次数（0 表示不自动重跑）")
    private Integer retryCount;

    /**
     * 运行期失败自动重跑间隔（秒）
     */
    @Schema(description = "运行期失败自动重跑间隔（秒）")
    private Integer retryIntervalSeconds;

    /**
     * 备注
     */
    @Schema(description = "备注")
    private String remark;
}
