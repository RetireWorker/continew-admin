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
 * 数据源状态变更请求
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@Schema(description = "数据源状态变更请求")
public class EtlDataSourceStatusReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 目标状态（1：启用；2：禁用）
     */
    @Schema(description = "目标状态（1：启用；2：禁用）", example = "1")
    private Integer status;
}
