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
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 外部数据源创建请求
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 外部数据源创建请求")
public class GoviewDataSourceReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "名称", example = "销售库")
    @NotBlank(message = "数据源名称不能为空")
    @Length(max = 100, message = "数据源名称长度不能超过 {max} 个字符")
    private String name;

    @Schema(description = "唯一编码", example = "sales")
    @NotBlank(message = "数据源编码不能为空")
    @Length(max = 64, message = "数据源编码长度不能超过 {max} 个字符")
    @Pattern(regexp = "^[a-z][a-z0-9_-]*$", message = "数据源编码只能包含小写字母、数字、中划线和下划线")
    private String code;

    @Schema(description = "库型", example = "MYSQL")
    @NotNull(message = "库型不能为空")
    private GoviewDataSourceTypeEnum dbType;

    @Schema(description = "JDBC 地址", example = "jdbc:mysql://127.0.0.1:3306/sales")
    @NotBlank(message = "JDBC 地址不能为空")
    @Length(max = 500, message = "JDBC 地址长度不能超过 {max} 个字符")
    private String jdbcUrl;

    @Schema(description = "账号", example = "readonly")
    @NotBlank(message = "账号不能为空")
    @Length(max = 100, message = "账号长度不能超过 {max} 个字符")
    private String username;

    @Schema(description = "RSA 加密后的密码；编辑留空表示不修改")
    private String password;

    @Schema(description = "最大连接数", example = "5")
    @NotNull(message = "最大连接数不能为空")
    @Min(value = 1, message = "最大连接数最小值为 {value}")
    @Max(value = 20, message = "最大连接数最大值为 {value}")
    private Integer poolSize;

    @Schema(description = "单次查询超时（秒）", example = "30")
    @NotNull(message = "查询超时不能为空")
    @Min(value = 1, message = "查询超时最小值为 {value}")
    @Max(value = 300, message = "查询超时最大值为 {value}")
    private Integer queryTimeout;

    @Schema(description = "状态", example = "1")
    @NotNull(message = "状态不能为空")
    private DisEnableStatusEnum status;

    @Schema(description = "备注")
    @Length(max = 500, message = "备注长度不能超过 {max} 个字符")
    private String remarks;

}
