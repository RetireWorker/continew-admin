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
    @NotNull(message = "数据源不能为空")
    private Long datasourceId;

    @Schema(description = "唯一编码", example = "sales_by_region")
    @NotBlank(message = "数据集编码不能为空")
    @Length(max = 64, message = "数据集编码长度不能超过 {max} 个字符")
    @Pattern(regexp = "^[a-z][a-z0-9_-]*$", message = "数据集编码只能包含小写字母、数字、中划线和下划线")
    private String code;

    @Schema(description = "名称", example = "按区域统计销售")
    @NotBlank(message = "数据集名称不能为空")
    @Length(max = 100, message = "数据集名称长度不能超过 {max} 个字符")
    private String name;

    @Schema(description = "只读 SELECT")
    @NotBlank(message = "SQL 不能为空")
    @Length(max = 20000, message = "SQL 长度不能超过 {max} 个字符")
    private String sqlText;

    @Schema(description = "参数定义")
    @Valid
    private List<GoviewDatasetParamReq> params;

    @Schema(description = "返回行数上限", example = "2000")
    @NotNull(message = "返回行数上限不能为空")
    @Min(value = 1, message = "返回行数上限最小值为 {value}")
    @Max(value = 10000, message = "返回行数上限最大值为 {value}")
    private Integer maxRows;

    @Schema(description = "结果缓存秒数（0 不缓存）", example = "0")
    @NotNull(message = "缓存秒数不能为空")
    @Min(value = 0, message = "缓存秒数最小值为 {value}")
    @Max(value = 86400, message = "缓存秒数最大值为 {value}")
    private Integer cacheSeconds;

    @Schema(description = "状态", example = "1")
    @NotNull(message = "状态不能为空")
    private DisEnableStatusEnum status;

    @Schema(description = "备注")
    @Length(max = 500, message = "备注长度不能超过 {max} 个字符")
    private String remarks;

    @Schema(description = "分类 ID（0：未分类；修改时为空表示不修改）")
    @Min(value = 0, message = "分类 ID 不能小于 {value}")
    private Long categoryId;
}
