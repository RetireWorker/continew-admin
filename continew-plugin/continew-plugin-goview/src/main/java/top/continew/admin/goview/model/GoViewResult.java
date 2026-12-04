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

package top.continew.admin.goview.model;

import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;

/**
 * GoView 运行时响应信封
 *
 * <p>
 * 形状由 GoView 决定：{@code code} 为 int，成功 200、业务失败 500，不受 Admin 统一响应封装影响。
 * </p>
 *
 * @param <T> 数据类型
 * @author wyf
 * @since 5.0.0
 */
@Getter
public class GoViewResult<T> implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 成功状态码
     */
    public static final int SUCCESS = 200;

    /**
     * 失败状态码
     */
    public static final int FAILURE = 500;

    private final int code;
    private final String message;
    private final T data;

    private GoViewResult(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    /**
     * 创建成功响应。
     *
     * @param data 数据
     * @param <T>  数据类型
     * @return 成功响应
     */
    public static <T> GoViewResult<T> ok(T data) {
        return new GoViewResult<>(SUCCESS, "", data);
    }

    /**
     * 创建无数据的成功响应。
     *
     * @param <T> 数据类型
     * @return 成功响应
     */
    public static <T> GoViewResult<T> ok() {
        return new GoViewResult<>(SUCCESS, "", null);
    }

    /**
     * 创建失败响应。
     *
     * @param code    状态码
     * @param message 提示信息
     * @param <T>     数据类型
     * @return 失败响应
     */
    public static <T> GoViewResult<T> fail(int code, String message) {
        return new GoViewResult<>(code, message, null);
    }
}
