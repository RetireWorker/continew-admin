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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Goview 权限范围测试。
 *
 * <p>覆盖编码解析、草稿预览复用设计权限但保持只读。</p>
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewScopeTest {

    @Test
    void shouldResolveEverySupportedCode() {
        assertEquals(GoviewScope.DESIGN, GoviewScope.of("design"));
        assertEquals(GoviewScope.DRAFT, GoviewScope.of("draft"));
        assertEquals(GoviewScope.VIEW, GoviewScope.of("view"));
        assertNull(GoviewScope.of("admin"));
        assertNull(GoviewScope.of(null));
    }

    @Test
    void draftPreviewUsesDesignerPermissionButStaysReadOnly() {
        assertEquals(GoviewScope.DESIGN.getPermission(), GoviewScope.DRAFT.getPermission());
        assertTrue(GoviewScope.DESIGN.isWritable());
        assertFalse(GoviewScope.DRAFT.isWritable());
        assertFalse(GoviewScope.VIEW.isWritable());
    }
}
