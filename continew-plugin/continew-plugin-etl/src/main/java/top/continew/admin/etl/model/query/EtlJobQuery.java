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
import top.continew.admin.etl.enums.EtlJobModeEnum;
import top.continew.admin.etl.enums.EtlJobStatusEnum;
import top.continew.admin.etl.enums.EtlScheduleStatusEnum;
import top.continew.starter.data.annotation.Query;
import top.continew.starter.data.enums.QueryType;

import java.io.Serial;
import java.io.Serializable;

/**
 * ETL 任务查询条件
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@Schema(description = "ETL 任务查询条件")
public class EtlJobQuery implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 任务名称
     */
    @Query(type = QueryType.LIKE)
    @Schema(description = "任务名称")
    private String jobName;

    /**
     * 任务编码
     */
    @Query(type = QueryType.LIKE)
    @Schema(description = "任务编码")
    private String jobCode;

    /**
     * 任务分类 ID
     */
    private Long categoryId;

    /**
     * 任务模式
     */
    @Query(type = QueryType.EQ)
    @Schema(description = "任务模式")
    private EtlJobModeEnum jobMode;

    /**
     * 任务状态
     */
    @Query(type = QueryType.EQ)
    @Schema(description = "任务状态")
    private EtlJobStatusEnum status;

    /**
     * 调度状态
     */
    @Query(type = QueryType.EQ)
    @Schema(description = "调度状态")
    private EtlScheduleStatusEnum scheduleStatus;
}
