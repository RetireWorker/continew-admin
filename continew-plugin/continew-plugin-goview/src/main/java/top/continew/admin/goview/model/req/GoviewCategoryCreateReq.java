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

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 分类创建请求
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 分类创建请求")
public class GoviewCategoryCreateReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "业务类型（report：报表；dataset：数据集）", example = "report")
    @NotBlank(message = "{validation.type.required}")
    private String bizType;

    @Schema(description = "父分类 ID（0：根分类）", example = "0")
    @Min(value = 0, message = "{validation.goview.category.parentId.min}")
    private Long parentId = 0L;

    @Schema(description = "分类名称", example = "销售分析")
    @NotBlank(message = "{validation.category.required}")
    @Length(max = 100, message = "{validation.category.maxLength}")
    private String name;

    @Schema(description = "排序", example = "0")
    @Min(value = 0, message = "{validation.sort.min}")
    @Max(value = 999999, message = "{validation.sort.max}")
    private Integer sort = 0;
}
