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

import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTPayload;
import cn.hutool.jwt.signers.JWTSigner;
import cn.hutool.jwt.signers.JWTSignerUtil;
import top.continew.admin.goview.exception.GoviewAuthException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;

/**
 * Goview 短时令牌服务
 *
 * <p>
 * 签发 {@code aud=goview} 的 HS256 JWT（claims：sub/tid/scope/pid/exp/jti）。
 * 签名密钥由 Sa-Token 的 JWT 密钥经 SHA-256 域分离派生，与 Admin 访问令牌的签名互不可验证；
 * 载荷中不含 Sa-Token 的 loginType，Admin 侧不会将其识别为登录凭证。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public class GoviewTokenService {

    /**
     * 令牌受众
     */
    public static final String AUDIENCE = "goview";

    private static final String ISSUER = "continew-admin";
    private static final String CLAIM_TENANT_ID = "tid";
    private static final String CLAIM_SCOPE = "scope";
    private static final String CLAIM_PROJECT_ID = "pid";
    private static final String KEY_DERIVATION_PREFIX = "continew-admin/goview-jwt/v1:";
    /**
     * 签发时间允许的时钟偏移（秒）
     */
    private static final long ISSUED_AT_SKEW_SECONDS = 5;
    private static final String ALGORITHM_HS256 = "HS256";

    private final byte[] signingKey;
    private final Duration ttl;
    private final Clock clock;

    /**
     * 构造方法
     *
     * @param signingSecret 签名密钥来源（Sa-Token JWT 密钥）
     * @param ttl           令牌有效期
     */
    public GoviewTokenService(String signingSecret, Duration ttl) {
        this(signingSecret, ttl, Clock.systemUTC());
    }

    /**
     * 构造方法
     *
     * @param signingSecret 签名密钥来源（Sa-Token JWT 密钥）
     * @param ttl           令牌有效期
     * @param clock         时钟
     */
    GoviewTokenService(String signingSecret, Duration ttl, Clock clock) {
        if (StrUtil.isBlank(signingSecret)) {
            throw new IllegalStateException("sa-token.jwt-secret-key 未配置，无法签发 Goview 令牌");
        }
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalStateException("goview.token-ttl 必须大于 0");
        }
        this.signingKey = deriveKey(signingSecret);
        this.ttl = ttl;
        this.clock = clock;
    }

    /**
     * 派生签名密钥。
     *
     * @param secret Sa-Token JWT 密钥
     * @return 派生后的密钥字节
     */
    static byte[] deriveKey(String secret) {
        return SecureUtil.sha256(KEY_DERIVATION_PREFIX + secret).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 获取令牌有效期（秒）。
     *
     * @return 有效期秒数
     */
    public long getTtlSeconds() {
        return ttl.getSeconds();
    }

    /**
     * 签发令牌。
     *
     * @param principal 调用主体
     * @return JWT 字符串
     */
    public String issue(GoviewPrincipal principal) {
        Objects.requireNonNull(principal.userId(), "userId 不能为空");
        Objects.requireNonNull(principal.tenantId(), "tenantId 不能为空");
        Objects.requireNonNull(principal.scope(), "scope 不能为空");
        long now = clock.instant().getEpochSecond();
        JWT jwt = JWT.create()
            .setPayload(JWTPayload.ISSUER, ISSUER)
            .setPayload(JWTPayload.AUDIENCE, AUDIENCE)
            .setPayload(JWTPayload.SUBJECT, String.valueOf(principal.userId()))
            .setPayload(JWTPayload.JWT_ID, IdUtil.fastSimpleUUID())
            .setPayload(JWTPayload.ISSUED_AT, now)
            .setPayload(JWTPayload.EXPIRES_AT, now + ttl.getSeconds())
            .setPayload(CLAIM_TENANT_ID, principal.tenantId())
            .setPayload(CLAIM_SCOPE, principal.scope().getCode());
        if (principal.projectId() != null) {
            jwt.setPayload(CLAIM_PROJECT_ID, principal.projectId());
        }
        return jwt.setSigner(this.newSigner()).sign();
    }

    /**
     * 校验令牌。
     *
     * @param token JWT 字符串
     * @return 调用主体
     * @throws GoviewAuthException 令牌无效或已过期
     */
    public GoviewPrincipal verify(String token) {
        if (StrUtil.isBlank(token)) {
            throw new GoviewAuthException("令牌不能为空");
        }
        JWT jwt = parseAndVerifySignature(token);
        long now = clock.instant().getEpochSecond();
        Long issuedAt = Convert.toLong(jwt.getPayload(JWTPayload.ISSUED_AT), null);
        Long expiresAt = Convert.toLong(jwt.getPayload(JWTPayload.EXPIRES_AT), null);
        if (issuedAt == null || expiresAt == null || issuedAt > now + ISSUED_AT_SKEW_SECONDS
            || expiresAt - issuedAt > ttl.getSeconds() + ISSUED_AT_SKEW_SECONDS) {
            throw invalid();
        }
        if (now >= expiresAt) {
            throw new GoviewAuthException("令牌已过期");
        }
        if (!ISSUER.equals(jwt.getPayload(JWTPayload.ISSUER))
            || !AUDIENCE.equals(jwt.getPayload(JWTPayload.AUDIENCE))
            || StrUtil.isBlank(Convert.toStr(jwt.getPayload(JWTPayload.JWT_ID)))) {
            throw invalid();
        }
        Long userId = Convert.toLong(jwt.getPayload(JWTPayload.SUBJECT), null);
        Long tenantId = Convert.toLong(jwt.getPayload(CLAIM_TENANT_ID), null);
        GoviewScope scope = GoviewScope
            .of(Convert.toStr(jwt.getPayload(CLAIM_SCOPE)));
        if (userId == null || tenantId == null || scope == null) {
            throw invalid();
        }
        Long projectId = Convert.toLong(jwt.getPayload(CLAIM_PROJECT_ID), null);
        if (jwt.getPayload(CLAIM_PROJECT_ID) != null && projectId == null) {
            throw invalid();
        }
        return new GoviewPrincipal(userId, tenantId, scope, projectId);
    }

    private JWT parseAndVerifySignature(String token) {
        JWT jwt;
        try {
            jwt = JWT.of(token).setSigner(this.newSigner());
            boolean verified = ALGORITHM_HS256.equals(jwt.getAlgorithm()) && jwt.verify();
            if (!verified) {
                throw invalid();
            }
        } catch (GoviewAuthException e) {
            throw e;
        } catch (RuntimeException e) {
            throw invalid();
        }
        return jwt;
    }

    // Hutool 的 HMAC 签名器持有可变的 Mac 实例，并发复用会串扰签名状态
    private JWTSigner newSigner() {
        return JWTSignerUtil.hs256(signingKey);
    }

    private static GoviewAuthException invalid() {
        return new GoviewAuthException("令牌无效");
    }
}
