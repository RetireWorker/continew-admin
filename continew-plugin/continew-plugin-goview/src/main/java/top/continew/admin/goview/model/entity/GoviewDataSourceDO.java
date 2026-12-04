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

package top.continew.admin.goview.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import top.continew.admin.common.base.model.entity.TenantBaseDO;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.starter.encrypt.field.annotation.FieldEncrypt;

import java.io.Serial;

/**
 * GoView 外部数据源实体
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@TableName("goview_datasource")
public class GoviewDataSourceDO extends TenantBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 名称
     */
    private String name;

    /**
     * 唯一编码
     */
    private String code;

    /**
     * 库型
     */
    private GoviewDataSourceTypeEnum dbType;

    /**
     * JDBC 地址
     */
    private String jdbcUrl;

    /**
     * 账号
     */
    private String username;

    /**
     * 密码（字段加密密文）
     */
    @FieldEncrypt
    private String password;

    /**
     * 最大连接数
     */
    private Integer poolSize;

    /**
     * 单次查询超时（秒）
     */
    private Integer queryTimeout;

    /**
     * 状态
     */
    private DisEnableStatusEnum status;

    /**
     * 备注
     */
    private String remarks;
}
