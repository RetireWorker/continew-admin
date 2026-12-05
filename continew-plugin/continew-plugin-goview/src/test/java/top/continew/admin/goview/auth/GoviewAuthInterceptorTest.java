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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * Goview 运行时鉴权拦截器测试。
 *
 * <p>覆盖只读草稿令牌的写拒绝。</p>
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewAuthInterceptorTest {

    private static final String SECRET = "unit-test-access-token-secret";
    private static final long USER_ID = 1001L;
    private static final long TENANT_ID = 5L;
    private static final long PROJECT_ID = 10L;

    private GoviewAuthInterceptor interceptor;
    private GoviewTokenService tokenService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-04T08:00:00Z"), ZoneOffset.UTC);
        tokenService = new GoviewTokenService(SECRET, Duration.ofMinutes(15), clock);
        interceptor = new GoviewAuthInterceptor(tokenService, new ObjectMapper());
    }

    @Test
    void draftTokenCannotCallWriteEndpoint() throws Exception {
        MockHttpServletRequest request =
            this.request("POST", "/goview/runtime/project/save/data");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString(StandardCharsets.UTF_8).contains("只读"));
        assertNull(GoviewContextHolder.get());
    }

    private MockHttpServletRequest request(String method, String uri) {
        String token =
            tokenService.issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DRAFT,
                PROJECT_ID));
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }
}
