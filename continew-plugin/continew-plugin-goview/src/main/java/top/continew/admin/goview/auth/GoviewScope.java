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

import lombok.Getter;

/**
 * Goview 令牌权限范围
 *
 * @author wyf
 * @since 5.0.0
 */
@Getter
public enum GoviewScope {

    /**
     * 设计：可读写草稿
     */
    DESIGN("design", "report:goview:design"),

    /**
     * 草稿预览：只读草稿
     */
    DRAFT("draft", "report:goview:design"),

    /**
     * 查看：只读已发布快照
     */
    VIEW("view", "report:goview:view");

    private final String code;
    private final String permission;

    GoviewScope(String code, String permission) {
        this.code = code;
        this.permission = permission;
    }

    /**
     * 根据编码解析权限范围。
     *
     * @param code 编码（design / draft / view）
     * @return 权限范围，编码未知时返回 {@code null}
     */
    public static GoviewScope of(String code) {
        for (GoviewScope scope : values()) {
            if (scope.code.equals(code)) {
                return scope;
            }
        }
        return null;
    }

    /**
     * 是否允许写入。
     *
     * @return 仅设计范围返回 {@code true}
     */
    public boolean isWritable() {
        return switch (this) {
            case DESIGN -> true;
            case DRAFT, VIEW -> false;
        };
    }
}
