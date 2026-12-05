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

package top.continew.admin.goview.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.annotation.SaCheckPermission;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.web.bind.annotation.PostMapping;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.auth.GoviewTokenService;
import top.continew.admin.goview.model.req.GoviewProjectCreateReq;
import top.continew.admin.goview.service.GoviewProjectService;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.lang.reflect.Method;
import java.util.Set;

/**
 * GoView 管理 API 的新建报表契约测试。
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewAdminControllerTest {

    private static final long USER_ID = 1001L;
    private static final long TENANT_ID = 9L;

    @Test
    void createPassesAdminPrincipalAndReturnsProjectId() {
        GoviewProjectService projectService = mock(GoviewProjectService.class);
        GoviewAdminController controller = new GoviewAdminController(projectService,
            mock(GoviewTokenService.class), new TenantExtensionProperties());
        GoviewProjectCreateReq req = new GoviewProjectCreateReq();
        req.setProjectName("销售大屏");
        req.setCategoryId(3L);
        when(projectService.create(any(GoviewProjectCreateReq.class), any(GoviewPrincipal.class)))
            .thenReturn("42");

        String id;
        try (MockedStatic<UserContextHolder> context = mockStatic(UserContextHolder.class)) {
            context.when(UserContextHolder::getUserId).thenReturn(USER_ID);
            context.when(UserContextHolder::getTenantId).thenReturn(TENANT_ID);
            id = controller.create(req);
        }

        assertEquals("42", id);
        ArgumentCaptor<GoviewProjectCreateReq> reqCaptor =
            ArgumentCaptor.forClass(GoviewProjectCreateReq.class);
        ArgumentCaptor<GoviewPrincipal> principalCaptor =
            ArgumentCaptor.forClass(GoviewPrincipal.class);
        verify(projectService).create(reqCaptor.capture(), principalCaptor.capture());
        assertSame(req, reqCaptor.getValue());
        assertEquals(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null),
            principalCaptor.getValue());
    }

    @Test
    void createRejectsBlankOrOverlongProjectName() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

        GoviewProjectCreateReq blank = new GoviewProjectCreateReq();
        blank.setProjectName("  ");
        Set<ConstraintViolation<GoviewProjectCreateReq>> blankViolations = validator
            .validate(blank);
        assertTrue(blankViolations.stream()
            .anyMatch(violation -> "项目名称不能为空".equals(violation.getMessage())));

        GoviewProjectCreateReq overlong = new GoviewProjectCreateReq();
        overlong.setProjectName("报".repeat(101));
        Set<ConstraintViolation<GoviewProjectCreateReq>> overlongViolations = validator
            .validate(overlong);
        assertTrue(overlongViolations.stream()
            .anyMatch(violation -> violation.getMessage().contains("100")));
    }

    @Test
    void createDeclaresCreatePermission() throws NoSuchMethodException {
        Method method = GoviewAdminController.class.getMethod("create",
            GoviewProjectCreateReq.class);

        SaCheckPermission permission = method.getAnnotation(SaCheckPermission.class);
        assertNotNull(permission);
        assertEquals("report:goview:create", permission.value()[0]);
        assertEquals("/projects", method.getAnnotation(PostMapping.class).value()[0]);
    }
}
