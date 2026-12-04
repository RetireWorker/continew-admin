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

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 数据集参数定义
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 数据集参数定义")
public class GoviewDatasetParamReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "参数名", example = "year")
    @NotBlank(message = "参数名不能为空")
    @Length(max = 64, message = "参数名长度不能超过 {max} 个字符")
    @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]*$", message = "参数名只能以字母开头并可包含字母、数字和下划线")
    private String name;

    @Schema(description = "参数类型", example = "string")
    @Length(max = 20, message = "参数类型长度不能超过 {max} 个字符")
    private String type;

    @Schema(description = "是否必填", example = "true")
    private Boolean required;

    @Schema(description = "默认值")
    @Length(max = 200, message = "默认值长度不能超过 {max} 个字符")
    private String defaultValue;
}
