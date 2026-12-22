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
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.enums.EtlTriggerTypeEnum;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * ETL 任务实例响应参数
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "ETL 任务实例响应参数")
public class EtlJobInstanceResp extends BaseDetailResp {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long jobId;
    private Long jobVersionId;
    private String engineJobId;

    /**
     * 任务名称（关联 etl_job 表，列表展示用）
     */
    @Schema(description = "任务名称")
    private String jobName;

    /**
     * 任务编码（关联 etl_job 表，列表展示用）
     */
    @Schema(description = "任务编码")
    private String jobCode;

    private EtlTriggerTypeEnum triggerType;
    private EtlInstanceStatusEnum status;
    private String engineStatus;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Long durationMs;
    private Long sourceCount;
    private Long sinkCount;
    private String metricsJson;
    private String errorMessage;
    private String rawResponseJson;

    /**
     * 重试次数（提交到引擎阶段的失败重试次数）
     */
    @Schema(description = "重试次数")
    private Integer retryCount;

    /**
     * 运行期自动重跑次数（重跑链路累计）
     */
    @Schema(description = "运行期自动重跑次数")
    private Integer runtimeRetryCount;

    /**
     * 下次自动重跑时间
     */
    @Schema(description = "下次自动重跑时间")
    private LocalDateTime nextRetryTime;
}
