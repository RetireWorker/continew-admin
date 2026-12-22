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

import java.io.Serial;
import java.io.Serializable;

/**
 * SeaTunnel 引擎回调请求参数
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@Schema(description = "SeaTunnel 引擎回调请求参数")
public class EtlCallbackReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 引擎任务 ID
     */
    @Schema(description = "引擎任务 ID", example = "job-20260721-001")
    private String engineJobId;

    /**
     * 引擎任务状态（RUNNING/FINISHED/FAILED/CANCELED）
     */
    @Schema(description = "引擎任务状态", example = "FINISHED")
    private String status;

    /**
     * 源读取条数
     */
    @Schema(description = "源读取条数", example = "1000")
    private Long sourceCount;

    /**
     * 目标写入条数
     */
    @Schema(description = "目标写入条数", example = "1000")
    private Long sinkCount;

    /**
     * 错误信息
     */
    @Schema(description = "错误信息")
    private String errorMessage;

    /**
     * 指标 JSON
     */
    @Schema(description = "指标 JSON")
    private String metricsJson;
}
