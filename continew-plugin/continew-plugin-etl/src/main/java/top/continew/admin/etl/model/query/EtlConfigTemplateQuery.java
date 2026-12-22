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
import top.continew.admin.common.enums.DisEnableStatusEnum;

import java.io.Serializable;

/**
 * 配置模板查询参数
 *
 * @author continew
 * @since 2026/7/22
 */
@Data
@Schema(description = "配置模板查询参数")
public class EtlConfigTemplateQuery implements Serializable {

    /**
     * 模板名称
     */
    @Schema(description = "模板名称")
    private String name;

    /**
     * 源连接器类型
     */
    @Schema(description = "源连接器类型")
    private String sourceType;

    /**
     * 目标连接器类型
     */
    @Schema(description = "目标连接器类型")
    private String sinkType;

    @Schema(description = "同步模式")
    private String syncMode;

    /**
     * 状态
     */
    @Schema(description = "状态")
    private DisEnableStatusEnum status;
}
