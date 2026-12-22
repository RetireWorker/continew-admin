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

import java.io.Serial;
import java.io.Serializable;

/**
 * ETL 任务发布请求参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "ETL 任务发布请求参数")
public class EtlJobPublishReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "发布说明")
    @Length(max = 500, message = "{validation.etl.job.publishNote.maxLength}")
    private String publishNote;
}
