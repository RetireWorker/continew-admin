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

package top.continew.admin.goview.exception;

import lombok.Getter;

/**
 * Goview 运行时业务异常
 *
 * <p>
 * HTTP 状态为 200 时表示 GoView 信封内的业务失败（{@code code=500}），
 * 其余取值（403/404/409/413 等）同时作为 HTTP 状态码与信封 {@code code} 返回。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Getter
public class GoviewException extends RuntimeException {

    private final int httpStatus;

    /**
     * 构造方法
     *
     * @param httpStatus HTTP 状态码
     * @param message    异常信息
     */
    public GoviewException(int httpStatus, String message) {
        super(message);
        this.httpStatus = httpStatus;
    }

    /**
     * 构造方法
     *
     * @param httpStatus HTTP 状态码
     * @param message    异常信息
     * @param cause      原因
     */
    public GoviewException(int httpStatus, String message, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
    }

    /**
     * 创建业务失败异常（HTTP 200，信封 {@code code=500}）。
     *
     * @param message 异常信息
     * @return 异常
     */
    public static GoviewException business(String message) {
        return new GoviewException(200, message);
    }

    /**
     * 创建带 HTTP 状态码的异常。
     *
     * @param httpStatus HTTP 状态码
     * @param message    异常信息
     * @return 异常
     */
    public static GoviewException of(int httpStatus, String message) {
        return new GoviewException(httpStatus, message);
    }

    /**
     * 获取信封状态码。
     *
     * @return HTTP 状态码小于 400 时为 500，否则等于 HTTP 状态码
     */
    public int getCode() {
        return httpStatus >= 400 ? httpStatus : 500;
    }
}
