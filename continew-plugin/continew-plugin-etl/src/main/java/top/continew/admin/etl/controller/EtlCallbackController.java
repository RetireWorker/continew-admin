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

package top.continew.admin.etl.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import cn.hutool.core.util.StrUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.constant.EtlConstants;
import top.continew.admin.etl.model.req.EtlCallbackReq;
import top.continew.admin.etl.service.EtlJobInstanceService;

import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * SeaTunnel 引擎回调 API
 *
 * <p>
 * 预留能力，默认关闭。当前实例状态由定时轮询获取，SeaTunnel 侧并未推送回调；
 * 若后续接入回调，需配置 {@code continew.plugin.etl.callback.token} 并在请求头携带
 * {@code X-ETL-Callback-Token}。未配置 token 时端点一律返回 403，不因未配置而放行。
 * </p>
 *
 * @author continew
 * @since 2026/7/21
 */
@Slf4j
@Tag(name = "SeaTunnel 引擎回调 API")
@RestController
@ConditionalOnEnabledEtl
@RequiredArgsConstructor
@RequestMapping("/etl/callback")
public class EtlCallbackController {

    private final EtlJobInstanceService instanceService;
    private final EtlPluginProperties properties;

    /**
     * 接收引擎回调
     *
     * @param token 回调鉴权 token
     * @param req   回调请求参数
     * @return 回调处理结果
     */
    @Operation(summary = "接收引擎回调", description = "接收 SeaTunnel 引擎的任务状态回调（需配置并携带回调 token）")
    @SaIgnore
    @PostMapping
    public ResponseEntity<Map<String, Object>> callback(
        @RequestHeader(value = EtlConstants.CALLBACK_TOKEN_HEADER,
            required = false) String token,
        @RequestBody @Valid EtlCallbackReq req) {
        String expectedToken = properties.getCallback() == null
            ? null
            : properties.getCallback().getToken();
        if (StrUtil.isBlank(expectedToken)) {
            log.warn("ETL 回调端点未配置 token（continew.plugin.etl.callback.token），拒绝请求：engineJobId={}",
                req
                    .getEngineJobId());
            return forbidden("回调端点未启用");
        }
        if (token == null || !MessageDigest.isEqual(expectedToken
            .getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            log.warn("ETL 回调 token 校验失败：engineJobId={}", req.getEngineJobId());
            return forbidden("回调鉴权失败");
        }
        instanceService.updateByCallback(req);
        return ResponseEntity.ok(Map.of("success", true));
    }

    /**
     * 构造 403 响应
     *
     * @param message 失败原因
     * @return 403 响应
     */
    private ResponseEntity<Map<String, Object>> forbidden(String message) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(Map.of("success", false, "message", message));
    }
}
