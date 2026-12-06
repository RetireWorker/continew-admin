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
    @NotBlank(message = "{validation.name.required}")
    @Length(max = 100, message = "{validation.name.maxLength}")
    private String name;

    @Schema(description = "唯一编码", example = "sales")
    @NotBlank(message = "{validation.code.required}")
    @Length(max = 64, message = "{validation.code.maxLength}")
    @Pattern(regexp = "^[a-z][a-z0-9_-]*$", message = "{validation.goview.code.pattern}")
    private String code;

    @Schema(description = "库型", example = "MYSQL")
    @NotNull(message = "{validation.type.required}")
    private GoviewDataSourceTypeEnum dbType;

    @Schema(description = "JDBC 地址", example = "jdbc:mysql://127.0.0.1:3306/sales")
    @NotBlank(message = "{validation.goview.datasource.jdbcUrl.required}")
    @Length(max = 500, message = "{validation.goview.datasource.jdbcUrl.maxLength}")
    private String jdbcUrl;

    @Schema(description = "账号", example = "readonly")
    @NotBlank(message = "{validation.goview.datasource.username.required}")
    @Length(max = 100, message = "{validation.goview.datasource.username.maxLength}")
    private String username;

    @Schema(description = "RSA 加密后的密码；编辑留空表示不修改")
    private String password;

    @Schema(description = "最大连接数", example = "5")
    @NotNull(message = "{validation.goview.datasource.maxPoolSize.required}")
    @Min(value = 1, message = "{validation.goview.datasource.maxPoolSize.min}")
    @Max(value = 20, message = "{validation.goview.datasource.maxPoolSize.max}")
    private Integer poolSize;

    @Schema(description = "单次查询超时（秒）", example = "30")
    @NotNull(message = "{validation.goview.datasource.queryTimeout.required}")
    @Min(value = 1, message = "{validation.goview.datasource.queryTimeout.min}")
    @Max(value = 300, message = "{validation.goview.datasource.queryTimeout.max}")
    private Integer queryTimeout;

    @Schema(description = "状态", example = "1")
    @NotNull(message = "{validation.status.required}")
    private DisEnableStatusEnum status;

    @Schema(description = "备注")
    @Length(max = 500, message = "{validation.remark.maxLength}")
    private String remarks;

}
