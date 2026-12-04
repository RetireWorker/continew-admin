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

/**
 * Goview 运行时调用主体
 *
 * @param userId    用户 ID
 * @param tenantId  租户 ID
 * @param scope     权限范围
 * @param projectId 令牌绑定的项目 ID，为 {@code null} 时不限项目
 * @author wyf
 * @since 5.0.0
 */
public record GoviewPrincipal(Long userId, Long tenantId, GoviewScope scope, Long projectId) {

    /**
     * 判断是否允许访问指定项目。
     *
     * @param id 项目 ID
     * @return 未绑定项目或与绑定项目一致时返回 {@code true}
     */
    public boolean allows(Long id) {
        return projectId == null || projectId.equals(id);
    }
}
