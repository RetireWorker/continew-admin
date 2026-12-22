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

import jakarta.validation.constraints.NotBlank;
import java.io.Serial;
import java.io.Serializable;

/**
 * ETL 定时调度请求参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "ETL 定时调度请求参数")
public class EtlJobScheduleReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "Cron 表达式")
    @NotBlank(message = "{validation.etl.job.cron.required}")
    private String cron;

    @Schema(description = "调度描述")
    @Length(max = 255, message = "{validation.etl.job.scheduleDescription.maxLength}")
    private String description;
}
