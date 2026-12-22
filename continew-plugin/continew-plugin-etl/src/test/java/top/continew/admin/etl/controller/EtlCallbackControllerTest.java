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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.model.req.EtlCallbackReq;
import top.continew.admin.etl.service.EtlJobInstanceService;

/**
 * ETL 引擎回调端点鉴权单元测试
 *
 * <p>
 * 回调属于预留能力：未配置 token 时端点必须拒绝，token 不匹配返回 403，仅匹配时放行。
 * </p>
 *
 * @author continew
 * @since 2026/11/21
 */
class EtlCallbackControllerTest {

    private EtlJobInstanceService instanceService;
    private EtlPluginProperties properties;
    private EtlCallbackController controller;
    private EtlCallbackReq req;

    @BeforeEach
    void setUp() {
        instanceService = mock(EtlJobInstanceService.class);
        properties = new EtlPluginProperties();
        controller = new EtlCallbackController(instanceService, properties);
        req = new EtlCallbackReq();
        req.setEngineJobId("job-1");
        req.setStatus("FINISHED");
    }

    @Test
    @DisplayName("未配置 token 时回调端点默认关闭并返回 403")
    void shouldForbidWhenTokenNotConfigured() {
        ResponseEntity<java.util.Map<String, Object>> resp = controller.callback("any-token", req);

        assertEquals(403, resp.getStatusCode().value());
        verify(instanceService, never()).updateByCallback(any());
    }

    @Test
    @DisplayName("token 不匹配时返回 403")
    void shouldForbidWhenTokenMismatched() {
        properties.getCallback().setToken("expected-token");

        ResponseEntity<java.util.Map<String, Object>> resp =
            controller.callback("wrong-token", req);

        assertEquals(403, resp.getStatusCode().value());
        verify(instanceService, never()).updateByCallback(any());
    }

    @Test
    @DisplayName("token 匹配时放行回调")
    void shouldAllowWhenTokenMatches() {
        properties.getCallback().setToken("expected-token");

        ResponseEntity<java.util.Map<String, Object>> resp = controller.callback("expected-token",
            req);

        assertEquals(200, resp.getStatusCode().value());
        assertEquals(Boolean.TRUE, resp.getBody().get("success"));
        verify(instanceService).updateByCallback(req);
    }
}
