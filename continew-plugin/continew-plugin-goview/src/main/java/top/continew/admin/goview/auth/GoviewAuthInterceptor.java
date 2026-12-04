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

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.goview.exception.GoviewAuthException;
import top.continew.admin.goview.model.GoViewResult;
import top.continew.starter.extension.tenant.context.TenantContext;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;

/**
 * Goview 运行时鉴权拦截器
 *
 * <p>
 * 仅匹配 {@code /goview/runtime/**}。校验 Goview 短时令牌的签名、受众、有效期与范围，
 * 并以令牌中的租户 ID 覆盖请求头解析出的租户上下文；查看范围仅放行 GET 请求。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@RequiredArgsConstructor
public class GoviewAuthInterceptor implements HandlerInterceptor {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String LOG_CLIENT_ERROR_TEMPLATE = "[{}] {} - GoView 运行时鉴权失败：{}";

    private final GoviewTokenService tokenService;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
        Object handler)
        throws Exception {
        GoviewContextHolder.clear();
        UserContextHolder.clearContext();
        GoviewPrincipal principal;
        try {
            principal = tokenService.verify(this.extractToken(request));
        } catch (GoviewAuthException e) {
            log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
                .getMessage());
            this.writeError(response, HttpStatus.UNAUTHORIZED, e.getMessage());
            return false;
        }
        if (!principal.scope().isWritable() && !HttpMethod.GET.matches(request.getMethod())) {
            this.writeError(response, HttpStatus.FORBIDDEN, "当前令牌为只读，不能执行该操作");
            return false;
        }
        GoviewContextHolder.set(principal);
        // 运行时接口不走 Sa-Token 登录，用令牌用户补齐审计字段所需的上下文
        UserContext userContext = new UserContext();
        userContext.setId(principal.userId());
        userContext.setTenantId(principal.tenantId());
        UserContextHolder.setContextWithoutLoginCheck(userContext);
        // 请求头中的租户不可信，租户上下文只取令牌里的 tid
        if (TenantContextHolder.isTenantEnabled()) {
            TenantContext context = new TenantContext();
            context.setTenantId(principal.tenantId());
            TenantContextHolder.setContext(context);
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
        Object handler,
        Exception ex) {
        GoviewContextHolder.clear();
        UserContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    private String extractToken(HttpServletRequest request) {
        String token = request.getHeader(AUTHORIZATION_HEADER);
        if (token != null
            && token.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return token.substring(BEARER_PREFIX.length()).trim();
        }
        return StrUtil.trim(token);
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String message)
        throws Exception {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(GoViewResult
            .fail(status.value(), message)));
    }
}
