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

import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 测试连接响应
 *
 * @param success 是否连接成功
 * @param message 结果说明
 * @author wyf
 * @since 5.0.0
 */
@Builder
@Schema(description = "GoView 测试连接响应")
public record GoviewTestConnectionResp(boolean success, String message) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}
