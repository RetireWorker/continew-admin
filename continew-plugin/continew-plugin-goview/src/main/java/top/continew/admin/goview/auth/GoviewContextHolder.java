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

package top.continew.admin.goview.auth;

import top.continew.admin.goview.exception.GoviewAuthException;

/**
 * Goview 调用主体 Holder
 *
 * @author wyf
 * @since 5.0.0
 */
public final class GoviewContextHolder {

    private static final ThreadLocal<GoviewPrincipal> HOLDER = new ThreadLocal<>();

    private GoviewContextHolder() {
    }

    /**
     * 设置调用主体。
     *
     * @param principal 调用主体
     */
    public static void set(GoviewPrincipal principal) {
        HOLDER.set(principal);
    }

    /**
     * 获取调用主体。
     *
     * @return 调用主体，未设置时返回 {@code null}
     */
    public static GoviewPrincipal get() {
        return HOLDER.get();
    }

    /**
     * 获取调用主体。
     *
     * @return 调用主体
     * @throws GoviewAuthException 未设置调用主体
     */
    public static GoviewPrincipal require() {
        GoviewPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new GoviewAuthException("Goview 调用主体不存在");
        }
        return principal;
    }

    /**
     * 清除调用主体。
     */
    public static void clear() {
        HOLDER.remove();
    }
}
