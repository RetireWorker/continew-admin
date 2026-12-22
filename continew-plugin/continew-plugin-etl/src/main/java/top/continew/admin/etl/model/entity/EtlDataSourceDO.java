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

package top.continew.admin.etl.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.continew.admin.common.base.model.entity.TenantBaseDO;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.etl.enums.EtlDbTypeEnum;
import top.continew.starter.encrypt.field.annotation.FieldEncrypt;

import java.io.Serial;

/**
 * ETL 数据源实体
 *
 * @author continew
 * @since 2026/7/21
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("etl_datasource")
public class EtlDataSourceDO extends TenantBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 数据源名称
     */
    private String name;

    /**
     * 数据源编码
     */
    private String code;

    /**
     * 数据库类型
     */
    private EtlDbTypeEnum dbType;

    /**
     * 主机
     */
    private String host;

    /**
     * 端口
     */
    private Integer port;

    /**
     * 数据库名
     */
    private String databaseName;

    /**
     * Schema 名称
     */
    private String schemaName;

    /**
     * JDBC URL
     */
    private String jdbcUrl;

    /**
     * 用户名
     */
    private String username;

    /**
     * 密码
     */
    @FieldEncrypt
    private String password;

    /**
     * 驱动类名
     */
    private String driverClassName;

    /**
     * 扩展配置 JSON
     */
    private String extConfigJson;

    /**
     * 状态
     */
    private DisEnableStatusEnum status;

    /**
     * 备注
     */
    private String remark;
}
