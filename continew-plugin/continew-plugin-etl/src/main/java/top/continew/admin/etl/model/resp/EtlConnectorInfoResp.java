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

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * ETL 连接器信息响应参数
 *
 * <p>
 * 用于连接器管理页表格化浏览：连接器目录 + 规则缓存状态（参数数量、版本标识、缓存过期时间）。
 * </p>
 *
 * @author continew
 * @since 2026/9/14
 */
@Data
@Schema(description = "ETL 连接器信息响应参数")
public class EtlConnectorInfoResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "连接器类型：source/sink/transform")
    private String pluginType;

    @Schema(description = "连接器名称", example = "Jdbc")
    private String pluginName;

    @Schema(description = "可选规则（参数）数量，未缓存时为 null")
    private Integer ruleCount;

    @Schema(description = "规则版本标识（由引擎返回）")
    private String versionTag;

    @Schema(description = "是否存在未过期的规则缓存")
    private Boolean cached;

    @Schema(description = "规则缓存过期时间")
    private LocalDateTime expireTime;
}
