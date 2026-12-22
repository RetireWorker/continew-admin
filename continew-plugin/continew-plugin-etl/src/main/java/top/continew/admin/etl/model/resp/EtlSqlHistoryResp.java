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
import top.continew.admin.common.base.model.resp.BaseResp;

import java.io.Serial;

/**
 * ETL SQL 执行历史响应参数
 *
 * @author continew
 * @since 2026/7/24
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "ETL SQL 执行历史响应参数")
public class EtlSqlHistoryResp extends BaseResp {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "数据源 ID")
    private Long datasourceId;

    @Schema(description = "数据源名称")
    private String datasourceName;

    @Schema(description = "SQL 内容")
    private String sqlContent;

    @Schema(description = "SQL 类型")
    private String sqlType;

    @Schema(description = "执行状态（1：成功；2：失败）")
    private Integer status;

    @Schema(description = "影响行数")
    private Integer affectedRows;

    @Schema(description = "错误信息")
    private String errorMessage;

    @Schema(description = "执行耗时（毫秒）")
    private Long costMs;
}
