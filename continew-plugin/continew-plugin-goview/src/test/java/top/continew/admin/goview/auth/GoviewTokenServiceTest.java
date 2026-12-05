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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.jwt.SaJwtUtil;
import cn.dev33.satoken.jwt.exception.SaJwtException;
import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTPayload;
import cn.hutool.jwt.signers.JWTSignerUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import top.continew.admin.goview.exception.GoviewAuthException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Goview 短时令牌签发与校验测试。
 *
 * <p>覆盖契约 claims、伪造签名、载荷篡改、过期、受众/范围非法、缺少有效期与超长有效期，
 * 以及与 Sa-Token 访问令牌的隔离。</p>
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewTokenServiceTest {

    private static final String SECRET = "unit-test-access-token-secret";
    private static final String OTHER_SECRET = "another-secret-for-forged-token";
    private static final String SA_TOKEN_LOGIN_TYPE = "login";
    private static final Instant NOW = Instant.parse("2026-12-04T08:00:00Z");
    private static final long USER_ID = 1001L;
    private static final long TENANT_ID = 5L;
    private static final long TTL_SECONDS = 900;

    private Clock clock;
    private GoviewTokenService service;

    @BeforeEach
    void setUp() {
        clock = mock(Clock.class);
        when(clock.instant()).thenReturn(NOW);
        service = new GoviewTokenService(SECRET, Duration.ofMinutes(15), clock);
    }

    @Test
    void shouldIssueTokenWithContractClaims() {
        GoviewPrincipal principal = new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, 7L);

        String token = service.issue(principal);

        JWT jwt = JWT.of(token);
        assertEquals("HS256", jwt.getAlgorithm());
        assertEquals(GoviewTokenService.AUDIENCE, jwt.getPayload(JWTPayload.AUDIENCE));
        assertEquals(String.valueOf(USER_ID), jwt.getPayload(JWTPayload.SUBJECT));
        assertEquals(TENANT_ID, ((Number) jwt.getPayload("tid")).longValue());
        assertEquals("design", jwt.getPayload("scope"));
        assertEquals(7L, ((Number) jwt.getPayload("pid")).longValue());
        assertEquals(NOW.getEpochSecond(),
            ((Number) jwt.getPayload(JWTPayload.ISSUED_AT)).longValue());
        assertEquals(NOW.plusSeconds(TTL_SECONDS).getEpochSecond(),
            ((Number) jwt.getPayload(JWTPayload.EXPIRES_AT)).longValue());
        assertFalse(jwt.getPayload(JWTPayload.JWT_ID).toString().isBlank());
        assertEquals(TTL_SECONDS, service.getTtlSeconds());
        assertEquals(principal, service.verify(token));
    }

    @Test
    void shouldOmitProjectClaimWhenNotBound() {
        String token =
            service.issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.VIEW, null));

        assertFalse(JWT.of(token).getPayloads().containsKey("pid"));
        assertEquals(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.VIEW, null),
            service.verify(token));
    }

    @Test
    void shouldRoundTripDraftScope() {
        String token = service
            .issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DRAFT, 7L));

        assertEquals("draft", JWT.of(token).getPayload("scope"));
        assertEquals(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DRAFT, 7L),
            service.verify(token));
    }

    @Test
    void shouldIssueDistinctTokensForSamePrincipal() {
        GoviewPrincipal principal =
            new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null);

        assertNotEquals(service.issue(principal), service.issue(principal));
    }

    @Test
    void shouldIssueAndVerifyTokensConcurrently() throws Exception {
        GoviewTokenService concurrentService =
            new GoviewTokenService(SECRET, Duration.ofMinutes(15), Clock.fixed(NOW,
                ZoneOffset.UTC));
        int threadCount = 8;
        int tokensPerThread = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> tasks = new ArrayList<>(threadCount);
        try {
            for (int i = 0; i < threadCount; i++) {
                tasks.add(executor.submit(() -> {
                    start.await();
                    for (int j = 0; j < tokensPerThread; j++) {
                        GoviewPrincipal principal =
                            new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DRAFT, 7L);
                        String token = concurrentService.issue(principal);
                        assertEquals(principal, concurrentService.verify(token));
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> task : tasks) {
                task.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldRejectBlankToken() {
        assertThrows(GoviewAuthException.class, () -> service.verify(null));
        assertThrows(GoviewAuthException.class, () -> service.verify("  "));
    }

    @Test
    void shouldRejectMalformedToken() {
        assertThrows(GoviewAuthException.class, () -> service.verify("not-a-jwt"));
        assertThrows(GoviewAuthException.class, () -> service.verify("a.b.c"));
    }

    @Test
    void shouldRejectTokenSignedWithDifferentKey() {
        GoviewTokenService forger =
            new GoviewTokenService(OTHER_SECRET, Duration.ofMinutes(15), clock);
        String forged =
            forger.issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null));

        assertThrows(GoviewAuthException.class, () -> service.verify(forged));
    }

    @Test
    void shouldRejectTamperedPayload() {
        String viewToken =
            service.issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.VIEW, null));
        String designToken = service
            .issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null));
        String[] viewParts = viewToken.split("\\.");
        String[] designParts = designToken.split("\\.");
        String tampered = designParts[0] + "." + designParts[1] + "." + viewParts[2];

        GoviewAuthException e =
            assertThrows(GoviewAuthException.class, () -> service.verify(tampered));
        assertEquals("令牌无效", e.getMessage());
    }

    @Test
    void shouldRejectExpiredToken() {
        String token =
            service.issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null));
        when(clock.instant()).thenReturn(NOW.plusSeconds(TTL_SECONDS));

        GoviewAuthException e =
            assertThrows(GoviewAuthException.class, () -> service.verify(token));
        assertEquals("令牌已过期", e.getMessage());
    }

    @Test
    void shouldAcceptTokenJustBeforeExpiry() {
        String token =
            service.issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null));
        when(clock.instant()).thenReturn(NOW.plusSeconds(TTL_SECONDS - 1));

        assertDoesNotThrow(() -> service.verify(token));
    }

    @Test
    void shouldRejectWrongAudience() {
        String token = this.selfSignedToken("design", "admin", TTL_SECONDS, "jti");

        assertThrows(GoviewAuthException.class, () -> service.verify(token));
    }

    @Test
    void shouldRejectUnknownScope() {
        String token =
            this.selfSignedToken("admin", GoviewTokenService.AUDIENCE, TTL_SECONDS, "jti");

        assertThrows(GoviewAuthException.class, () -> service.verify(token));
    }

    @Test
    void shouldRejectTokenWithoutExpiry() {
        String token = this.selfSignedToken("design", GoviewTokenService.AUDIENCE, null, "jti");

        assertThrows(GoviewAuthException.class, () -> service.verify(token));
    }

    @Test
    void shouldRejectTokenWithLifetimeBeyondTtl() {
        String token = this.selfSignedToken("design", GoviewTokenService.AUDIENCE, 86400L, "jti");

        assertThrows(GoviewAuthException.class, () -> service.verify(token));
    }

    @Test
    void shouldRejectTokenWithoutJti() {
        String token =
            this.selfSignedToken("design", GoviewTokenService.AUDIENCE, TTL_SECONDS, null);

        assertThrows(GoviewAuthException.class, () -> service.verify(token));
    }

    @Test
    void shouldNotBeAcceptedBySaToken() {
        String token =
            service.issue(new GoviewPrincipal(USER_ID, TENANT_ID, GoviewScope.DESIGN, null));

        // 签名密钥与 Sa-Token 访问令牌不同，载荷也没有 loginType，Sa-Token 不会把它识别为登录凭证
        assertFalse(JWT.of(token)
            .setSigner(JWTSignerUtil.hs256(SECRET.getBytes(StandardCharsets.UTF_8)))
            .verify());
        assertFalse(JWT.of(token).getPayloads().containsKey("loginType"));
        assertThrows(SaJwtException.class,
            () -> SaJwtUtil.getLoginId(token, SA_TOKEN_LOGIN_TYPE, SECRET));
    }

    @Test
    void shouldFailFastOnInvalidConfiguration() {
        assertThrows(IllegalStateException.class,
            () -> new GoviewTokenService(" ", Duration.ofMinutes(15), clock));
        assertThrows(IllegalStateException.class,
            () -> new GoviewTokenService(SECRET, Duration.ZERO, clock));
        assertThrows(IllegalStateException.class,
            () -> new GoviewTokenService(SECRET, Duration.ofSeconds(-1), clock));
    }

    // 用本服务的派生密钥自行签发令牌，用于构造单字段非法的载荷
    private String selfSignedToken(String scope, String audience, Long expiresInSeconds,
        String jti) {
        JWT jwt = JWT.create()
            .setPayload(JWTPayload.ISSUER, "continew-admin")
            .setPayload(JWTPayload.AUDIENCE, audience)
            .setPayload(JWTPayload.SUBJECT, String.valueOf(USER_ID))
            .setPayload(JWTPayload.JWT_ID, jti)
            .setPayload(JWTPayload.ISSUED_AT, NOW.getEpochSecond())
            .setPayload("tid", TENANT_ID)
            .setPayload("scope", scope);
        if (expiresInSeconds != null) {
            jwt.setPayload(JWTPayload.EXPIRES_AT,
                NOW.plusSeconds(expiresInSeconds).getEpochSecond());
        }
        return jwt.setSigner(JWTSignerUtil.hs256(GoviewTokenService.deriveKey(SECRET))).sign();
    }
}
