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

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 项目创建请求参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 项目创建请求参数")
public class GoviewProjectCreateReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 项目名称
     */
    @Schema(description = "项目名称", example = "销售大屏")
    @NotBlank(message = "{validation.name.required}")
    @Length(max = 100, message = "{validation.name.maxLength}")
    private String projectName;

    /**
     * 缩略图地址
     */
    @Schema(description = "缩略图地址")
    @Length(max = 500, message = "{validation.goview.project.thumbnail.maxLength}")
    private String indexImage;

    /**
     * 备注
     */
    @Schema(description = "备注")
    @Length(max = 500, message = "{validation.remark.maxLength}")
    private String remarks;

    /**
     * 分类 ID（0 或空：未分类）
     */
    @Schema(description = "分类 ID（0 或空：未分类）")
    @Min(value = 0, message = "{validation.goview.categoryId.min}")
    private Long categoryId;
}
