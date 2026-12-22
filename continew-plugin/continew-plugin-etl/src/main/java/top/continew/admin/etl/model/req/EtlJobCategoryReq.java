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
import top.continew.admin.common.enums.DisEnableStatusEnum;

import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;

/**
 * 任务分类请求参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "任务分类请求参数")
public class EtlJobCategoryReq implements Serializable {

    /**
     * 分类名称
     */
    @Schema(description = "分类名称", example = "数据同步")
    @NotBlank(message = "{validation.etl.category.name.required}")
    private String name;

    /**
     * 分类编码
     */
    @Schema(description = "分类编码", example = "data_sync")
    @NotBlank(message = "{validation.etl.category.code.required}")
    private String code;

    /**
     * 排序
     */
    @Schema(description = "排序", example = "1")
    private Integer sort;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "ENABLE")
    private DisEnableStatusEnum status;

    /**
     * 备注
     */
    @Schema(description = "备注")
    private String remark;
}
