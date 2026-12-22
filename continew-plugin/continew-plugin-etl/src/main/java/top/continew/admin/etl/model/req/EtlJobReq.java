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

package top.continew.admin.etl.model.req;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.etl.enums.EtlJobModeEnum;
import top.continew.admin.etl.enums.EtlSyncModeEnum;
import top.continew.admin.etl.enums.EtlWriteModeEnum;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.Serial;
import java.io.Serializable;

/**
 * ETL 任务创建或修改请求参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "ETL 任务创建或修改请求参数")
public class EtlJobReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "任务名称")
    @NotBlank(message = "{validation.etl.job.name.required}")
    @Length(max = 100, message = "{validation.etl.job.name.maxLength}")
    private String jobName;

    @Schema(description = "任务编码")
    @NotBlank(message = "{validation.etl.job.code.required}")
    @Length(max = 64, message = "{validation.etl.job.code.maxLength}")
    private String jobCode;

    /**
     * 任务分类 ID
     */
    private Long categoryId;

    @Schema(description = "任务模式")
    @NotNull(message = "{validation.etl.job.mode.required}")
    private EtlJobModeEnum jobMode;

    @Schema(description = "同步模式（读取方式）：FULL/INCREMENTAL/CUSTOM_SQL")
    private EtlSyncModeEnum syncMode;

    @Schema(description = "源表名（整表同步/视图同步时使用）")
    @Length(max = 128, message = "{validation.etl.job.sourceTable.maxLength}")
    private String sourceTable;

    @Schema(description = "自定义 SQL（SQL同步/自定义SQL模式时使用）")
    private String sourceSql;

    @Schema(description = "目标表名")
    @Length(max = 128, message = "{validation.etl.job.sinkTable.maxLength}")
    private String sinkTable;

    @Schema(description = "增量字段名（增量同步时使用）")
    @Length(max = 64, message = "{validation.etl.job.incrementalColumn.maxLength}")
    private String incrementalColumn;

    @Schema(description = "增量模式：TIMESTAMP/AUTO_INCREMENT")
    private String incrementalMode;

    @Schema(description = "增量起始值（用户指定首次同步起点，留空则按模式智能兜底）")
    @Length(max = 100, message = "{validation.etl.job.incrementalStartValue.maxLength}")
    private String incrementalStartValue;

    @Schema(description = "增量时间窗口（秒），回退避免数据延迟遗漏，默认 60")
    private Integer incrementalWindowSeconds;

    @Schema(description = "源连接器类型")
    private String sourceType;

    @Schema(description = "目标连接器类型")
    private String sinkType;

    @Schema(description = "源数据源 ID")
    private Long sourceDatasourceId;

    @Schema(description = "目标数据源 ID")
    private Long sinkDatasourceId;

    @Schema(description = "转换配置 JSON")
    private String transformConfigJson;

    @Schema(description = "任务配置 JSON（向导模式必填，DAG 模式可空）")
    private String jobConfigJson;

    @Schema(description = "DAG 画布结构 JSON（拖拽式编辑器专用）")
    private String dagJson;

    @Schema(description = "编辑器模式：WIZARD(向导)/DAG(拖拽)")
    private String editorMode;

    @Schema(description = "字段映射配置 JSON")
    private String fieldMappingJson;

    /**
     * 增量配置 JSON
     */
    @Schema(description = "增量配置 JSON")
    private String incrementalConfigJson;

    /**
     * 源连接器参数 JSON（可选，不持久化到 DB，仅用于创建/更新时构建配置）
     */
    @Schema(description = "源连接器参数 JSON")
    private String sourceConnectorConfigJson;

    /**
     * 目标连接器参数 JSON
     */
    @Schema(description = "目标连接器参数 JSON")
    private String sinkConnectorConfigJson;

    /**
     * 多表映射配置 JSON（MULTI_TABLE 模式专用）
     */
    @Schema(description = "多表映射配置 JSON")
    private String multiTableMappingJson;

    /**
     * 目标表主键/唯一键（逗号分隔，用于 upsert 模式）
     */
    @Schema(description = "目标表主键/唯一键（逗号分隔，用于 upsert 模式）")
    @Length(max = 200, message = "{validation.etl.job.sinkPrimaryKeys.maxLength}")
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

    @Schema(description = "备注")
    private String remark;

    @Schema(hidden = true)
    private Long id;
}
