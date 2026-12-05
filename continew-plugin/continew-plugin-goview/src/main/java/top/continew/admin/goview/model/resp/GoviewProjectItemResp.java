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

import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 项目列表项响应参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 项目列表项响应参数")
public class GoviewProjectItemResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 项目 ID（字符串形式，避免前端精度丢失）
     */
    @Schema(description = "项目 ID")
    private String id;

    /**
     * 分类 ID（空：未分类）
     */
    @Schema(description = "分类 ID（空：未分类）")
    private String categoryId;

    /**
     * 项目名称
     */
    @Schema(description = "项目名称")
    private String projectName;

    /**
     * 发布状态（-1：未发布；1：已发布）
     */
    @Schema(description = "发布状态（-1：未发布；1：已发布）")
    private Integer state;

    /**
     * 缩略图地址
     */
    @Schema(description = "缩略图地址")
    private String indexImage;

    /**
     * 备注
     */
    @Schema(description = "备注")
    private String remarks;

    /**
     * 发布版本号
     */
    @Schema(description = "发布版本号")
    private Integer publishedVersion;

    /**
     * 创建人 ID
     */
    @Schema(description = "创建人 ID")
    private String createUserId;

    /**
     * 创建时间（yyyy-MM-dd HH:mm:ss）
     */
    @Schema(description = "创建时间")
    private String createTime;

    /**
     * 修改时间（yyyy-MM-dd HH:mm:ss）
     */
    @Schema(description = "修改时间")
    private String updateTime;
}
