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

package top.continew.admin.goview.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * GoView 外部数据源响应
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 外部数据源响应")
public class GoviewDataSourceResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * ID
     */
    @Schema(description = "ID")
    private Long id;

    /**
     * 名称
     */
    @Schema(description = "名称")
    private String name;

    /**
     * 唯一编码
     */
    @Schema(description = "唯一编码")
    private String code;

    /**
     * 库型
     */
    @Schema(description = "库型")
    private GoviewDataSourceTypeEnum dbType;

    /**
     * JDBC 地址
     */
    @Schema(description = "JDBC 地址")
    private String jdbcUrl;

    /**
     * 账号
     */
    @Schema(description = "账号")
    private String username;

    /**
     * 是否已配置密码
     */
    @Schema(description = "是否已配置密码")
    private Boolean hasPassword;

    /**
     * 最大连接数
     */
    @Schema(description = "最大连接数")
    private Integer poolSize;

    /**
     * 单次查询超时（秒）
     */
    @Schema(description = "单次查询超时（秒）")
    private Integer queryTimeout;

    /**
     * 状态
     */
    @Schema(description = "状态")
    private DisEnableStatusEnum status;

    /**
     * 备注
     */
    @Schema(description = "备注")
    private String remarks;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 修改时间
     */
    @Schema(description = "修改时间")
    private LocalDateTime updateTime;
}
