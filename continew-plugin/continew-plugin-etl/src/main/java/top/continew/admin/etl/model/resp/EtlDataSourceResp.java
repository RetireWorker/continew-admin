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

package top.continew.admin.etl.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.continew.admin.common.base.model.resp.BaseDetailResp;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.etl.enums.EtlDbTypeEnum;

import java.io.Serial;

/**
 * ETL 数据源响应参数
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "ETL 数据源响应参数")
public class EtlDataSourceResp extends BaseDetailResp {

    @Serial
    private static final long serialVersionUID = 1L;

    private String name;
    private String code;
    private EtlDbTypeEnum dbType;
    private String host;
    private Integer port;
    private String databaseName;
    private String schemaName;
    private String jdbcUrl;
    private String username;
    private String driverClassName;
    private String extConfigJson;
    private DisEnableStatusEnum status;
    private String remark;
}
