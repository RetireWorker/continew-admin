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

/**
 * GoView 数据源配置异常
 *
 * <p>
 * 库型、地址、网段或驱动不可用，消息面向管理员；运行时接口须转换为通用提示，避免回显连接信息。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public class GoviewDataSourceConfigException extends GoviewException {

    /**
     * 构造方法
     *
     * @param message 异常信息
     */
    public GoviewDataSourceConfigException(String message) {
        super(200, message);
    }

    /**
     * 构造方法
     *
     * @param message 异常信息
     * @param cause   原因
     */
    public GoviewDataSourceConfigException(String message, Throwable cause) {
        super(200, message, cause);
    }
}
