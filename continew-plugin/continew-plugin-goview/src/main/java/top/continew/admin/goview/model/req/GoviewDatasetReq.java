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

package top.continew.admin.goview.model.req;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.common.enums.DisEnableStatusEnum;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * GoView 数据集创建请求
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 数据集创建请求")
public class GoviewDatasetReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "数据源 ID")
    @NotNull(message = "{validation.goview.dataset.datasource.required}")
    private Long datasourceId;

    @Schema(description = "唯一编码", example = "sales_by_region")
    @NotBlank(message = "{validation.code.required}")
    @Length(max = 64, message = "{validation.code.maxLength}")
    @Pattern(regexp = "^[a-z][a-z0-9_-]*$", message = "{validation.goview.code.pattern}")
    private String code;

    @Schema(description = "名称", example = "按区域统计销售")
    @NotBlank(message = "{validation.name.required}")
    @Length(max = 100, message = "{validation.name.maxLength}")
    private String name;

    @Schema(description = "只读 SELECT")
    @NotBlank(message = "{validation.goview.dataset.sql.required}")
    @Length(max = 20000, message = "{validation.goview.dataset.sql.maxLength}")
    private String sqlText;

    @Schema(description = "参数定义")
    @Valid
    private List<GoviewDatasetParamReq> params;

    @Schema(description = "返回行数上限", example = "2000")
    @NotNull(message = "{validation.goview.dataset.maxRows.required}")
    @Min(value = 1, message = "{validation.goview.dataset.maxRows.min}")
    @Max(value = 10000, message = "{validation.goview.dataset.maxRows.max}")
    private Integer maxRows;

    @Schema(description = "结果缓存秒数（0 不缓存）", example = "0")
    @NotNull(message = "{validation.goview.dataset.cacheSeconds.required}")
    @Min(value = 0, message = "{validation.goview.dataset.cacheSeconds.min}")
    @Max(value = 86400, message = "{validation.goview.dataset.cacheSeconds.max}")
    private Integer cacheSeconds;

    @Schema(description = "状态", example = "1")
    @NotNull(message = "{validation.status.required}")
    private DisEnableStatusEnum status;

    @Schema(description = "备注")
    @Length(max = 500, message = "{validation.remark.maxLength}")
    private String remarks;

    @Schema(description = "分类 ID（0：未分类；修改时为空表示不修改）")
    @Min(value = 0, message = "{validation.goview.categoryId.min}")
    private Long categoryId;
}
