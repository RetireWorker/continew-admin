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

import java.util.List;
import java.util.Map;

/**
 * SQL 查询结果
 *
 * @author continew
 * @since 2026/7/24
 */
@Data
@Schema(description = "SQL 查询结果")
public class SqlQueryResult {

    @Schema(description = "列名列表")
    private List<String> columns;

    @Schema(description = "行数据")
    private List<Map<String, Object>> rows;

    @Schema(description = "影响行数")
    private Integer affectedRows;

    @Schema(description = "结果集是否因超过返回行数上限而被截断")
    private Boolean truncated;

    @Schema(description = "提示信息（如结果已截断时的说明）")
    private String message;
}
