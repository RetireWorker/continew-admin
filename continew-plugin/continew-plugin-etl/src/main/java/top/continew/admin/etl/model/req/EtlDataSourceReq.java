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
import org.hibernate.validator.constraints.Length;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.etl.enums.EtlDbTypeEnum;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.Serial;
import java.io.Serializable;

/**
 * ETL 数据源创建或修改请求参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "ETL 数据源创建或修改请求参数")
public class EtlDataSourceReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "数据源名称")
    @NotBlank(message = "{validation.etl.datasource.name.required}")
    @Length(max = 100, message = "{validation.etl.datasource.name.maxLength}")
    private String name;

    @Schema(description = "数据源编码")
    @NotBlank(message = "{validation.etl.datasource.code.required}")
    @Length(max = 64, message = "{validation.etl.datasource.code.maxLength}")
    private String code;

    @Schema(description = "数据库类型（JDBC 数据库类型或非 JDBC 连接器类型，如 kafka/file/http/elasticsearch/rabbitmq）")
    @NotNull(message = "{validation.etl.datasource.dbType.required}")
    private EtlDbTypeEnum dbType;

    @Schema(description = "主机（JDBC 类型必填；非 JDBC 类型留空）")
    private String host;

    @Schema(description = "端口（JDBC 类型必填；非 JDBC 类型留空）")
    private Integer port;

    @Schema(description = "数据库名（JDBC 类型必填；非 JDBC 类型留空）")
    private String databaseName;

    @Schema(description = "Schema 名称")
    private String schemaName;

    @Schema(description = "JDBC URL（JDBC 类型必填；非 JDBC 类型留空）")
    private String jdbcUrl;

    @Schema(description = "用户名（JDBC 类型必填；非 JDBC 类型留空）")
    private String username;

    @Schema(description = "密码（编辑时留空表示不修改）")
    private String password;

    @Schema(description = "驱动类名")
    private String driverClassName;

    @Schema(description = "扩展配置 JSON（非 JDBC 连接器的连接信息，如 Kafka 的 brokers/topic）")
    private String extConfigJson;

    @Schema(description = "状态")
    private DisEnableStatusEnum status = DisEnableStatusEnum.ENABLE;

    @Schema(description = "备注")
    private String remark;

    @Schema(hidden = true)
    private Long id;
}
