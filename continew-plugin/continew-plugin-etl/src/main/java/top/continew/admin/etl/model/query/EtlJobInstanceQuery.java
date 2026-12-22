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
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;
import top.continew.starter.data.annotation.Query;
import top.continew.starter.data.enums.QueryType;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * ETL 任务实例查询条件
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@Schema(description = "ETL 任务实例查询条件")
public class EtlJobInstanceQuery implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 任务 ID
     */
    @Query(type = QueryType.EQ)
    @Schema(description = "任务 ID")
    private Long jobId;

    /**
     * 实例状态
     */
    @Query(type = QueryType.EQ)
    @Schema(description = "实例状态")
    private EtlInstanceStatusEnum status;

    /**
     * 触发方式
     */
    @Query(type = QueryType.EQ)
    @Schema(description = "触发方式")
    private EtlTriggerTypeEnum triggerType;

    /**
     * 开始时间-起
     */
    @Schema(description = "开始时间起")
    @Query(type = QueryType.GE, columns = "startTime")
    private LocalDateTime startTimeStart;

    /**
     * 开始时间-止
     */
    @Schema(description = "开始时间止")
    @Query(type = QueryType.LE, columns = "startTime")
    private LocalDateTime startTimeEnd;
}
