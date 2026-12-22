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

package top.continew.admin.etl.model.query;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import top.continew.starter.data.annotation.Query;
import top.continew.starter.data.enums.QueryType;

import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * ETL SQL 执行历史查询条件
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "ETL SQL 执行历史查询条件")
public class EtlSqlHistoryQuery implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Query(type = QueryType.EQ)
    @Schema(description = "数据源 ID")
    private Long datasourceId;

    @Query(type = QueryType.EQ)
    @Schema(description = "SQL 类型")
    private String sqlType;

    @Query(type = QueryType.EQ)
    @Schema(description = "执行状态（1：成功；2：失败）")
    private Integer status;

    /**
     * 创建时间范围
     */
    @Schema(description = "创建时间", example = "2026-07-01 00:00:00,2026-07-05 23:59:59")
    @Query(type = QueryType.BETWEEN)
    @Size(max = 2, message = "{validation.etl.sqlHistory.createTime.range}")
    private List<LocalDateTime> createTime;
}
