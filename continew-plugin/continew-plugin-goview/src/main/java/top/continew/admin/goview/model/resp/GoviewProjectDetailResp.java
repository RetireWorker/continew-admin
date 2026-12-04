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

/**
 * GoView 项目详情响应参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 项目详情响应参数")
public class GoviewProjectDetailResp extends GoviewProjectItemResp {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 项目内容（JSON 字符串）
     */
    @Schema(description = "项目内容（JSON 字符串）")
    private String content;

    /**
     * 发布版本号
     */
    @Schema(description = "发布版本号")
    private Integer publishedVersion;

    /**
     * 乐观锁版本（保存时原样回传）
     */
    @Schema(description = "乐观锁版本")
    private Integer version;
}
