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
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 启动响应参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Builder
@Schema(description = "GoView 启动响应参数")
public class GoviewLaunchResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Goview 短时令牌
     */
    @Schema(description = "Goview 短时令牌")
    private String token;

    /**
     * 令牌有效期（秒）
     */
    @Schema(description = "令牌有效期（秒）", example = "900")
    private Long expiresIn;

    /**
     * 租户 ID
     */
    @Schema(description = "租户 ID")
    private String tenantId;

    /**
     * 用户 ID
     */
    @Schema(description = "用户 ID")
    private String userId;

    /**
     * 模式（design：设计；view：查看）
     */
    @Schema(description = "模式（design：设计；view：查看）", example = "design")
    private String mode;

    /**
     * 项目 ID
     */
    @Schema(description = "项目 ID")
    private String projectId;
}
