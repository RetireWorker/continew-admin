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

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 启动请求参数
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@Schema(description = "GoView 启动请求参数")
public class GoviewLaunchReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 模式（design：设计；view：查看）
     */
    @Schema(description = "模式（design：设计；view：查看）", example = "design")
    @NotNull(message = "{validation.goview.launch.mode.required}")
    @Pattern(regexp = "design|view", message = "{validation.goview.launch.mode.pattern}")
    private String mode;

    /**
     * 数据范围（design：草稿可写；draft：草稿只读；view：已发布只读），省略时按 mode 推导
     */
    @Schema(description = "数据范围（design：草稿可写；draft：草稿只读；view：已发布只读），省略时按 mode 推导",
        example = "draft")
    @Pattern(regexp = "design|draft|view", message = "{validation.goview.launch.scope.pattern}")
    private String scope;

    /**
     * 项目 ID
     */
    @Schema(description = "项目 ID", example = "1")
    private Long projectId;
}
