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

package top.continew.admin.etl.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.model.req.EtlCallbackReq;
import top.continew.admin.etl.model.resp.EtlJobInstanceResp;
import top.continew.admin.etl.service.impl.EtlJobInstanceServiceImpl;
import top.continew.starter.core.exception.BadRequestException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * ETL 实例业务单元测试
 *
 * <p>
 * 覆盖回调幂等与终态保护、未知状态拒绝、停止语义（STOPPING 不写 endTime）与引擎停止结果判断。
 * </p>
 *
 * @author continew
 * @since 2026/11/21
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EtlJobInstanceServiceImplTest {

    @Mock
    private EtlJobInstanceMapper instanceMapper;

    @Mock
    private EtlJobMapper jobMapper;

    @Mock
    private SeaTunnelEngineClient seaTunnelClient;

    @Mock
    private EtlJobService etlJobService;

    @Mock
    private EtlJobRetryService retryService;

    @Mock
    private EtlAlertService alertService;

    private EtlPluginProperties properties;
    private EtlJobInstanceServiceImpl instanceService;

    @BeforeEach
    void setUp() {
        properties = new EtlPluginProperties();
        instanceService = new EtlJobInstanceServiceImpl(instanceMapper, jobMapper, seaTunnelClient,
            etlJobService, retryService, alertService, properties);
        when(instanceMapper.selectList(any())).thenReturn(List.of(callbackInstance()));
    }

    @Test
    @DisplayName("未知引擎状态的回调直接失败，不得把实例复位为 RUNNING")
    void shouldRejectUnknownEngineStatus() {
        EtlCallbackReq req = callbackReq("UNKNOWN_STATE");

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> instanceService.updateByCallback(req));

        assertTrue(exception.getMessage().contains("无法识别的引擎状态"));
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
        verify(alertService, never()).notifyInstanceFinished(any(), any());
    }

    @Test
    @DisplayName("状态为空时回调失败")
    void shouldRejectBlankEngineStatus() {
        EtlCallbackReq req = callbackReq(null);

        assertThrows(BadRequestException.class, () -> instanceService.updateByCallback(req));
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
    }

    @Test
    @DisplayName("engineJobId 查不到实例时回调失败，而不是静默成功")
    void shouldRejectCallbackWhenInstanceNotFound() {
        when(instanceMapper.selectList(any())).thenReturn(List.of());

        assertThrows(BadRequestException.class,
            () -> instanceService.updateByCallback(callbackReq("FINISHED")));
    }

    @Test
    @DisplayName("重复的终态回调幂等：不重复写指标、不重复告警")
    void shouldIgnoreDuplicateTerminalCallback() {
        EtlJobInstanceDO instance = callbackInstance();
        instance.setStatus(EtlInstanceStatusEnum.SUCCESS);
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        EtlCallbackReq req = callbackReq("FINISHED");
        req.setSinkCount(100L);

        instanceService.updateByCallback(req);

        assertEquals(EtlInstanceStatusEnum.SUCCESS, instance.getStatus());
        assertNull(instance.getSinkCount());
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
        verify(alertService, never()).notifyInstanceFinished(any(), any());
    }

    @Test
    @DisplayName("终态实例拒绝被不同的回调状态覆盖")
    void shouldRejectOverridingTerminalInstance() {
        EtlJobInstanceDO instance = callbackInstance();
        instance.setStatus(EtlInstanceStatusEnum.SUCCESS);
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));

        assertThrows(BadRequestException.class,
            () -> instanceService.updateByCallback(callbackReq("FAILED")));
        assertEquals(EtlInstanceStatusEnum.SUCCESS, instance.getStatus());
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
    }

    @Test
    @DisplayName("停止中实例收到 RUNNING 回调不被打回运行中")
    void shouldKeepStoppingWhenRunningCallbackArrives() {
        EtlJobInstanceDO instance = callbackInstance();
        instance.setStatus(EtlInstanceStatusEnum.STOPPING);
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));

        instanceService.updateByCallback(callbackReq("RUNNING"));

        assertEquals(EtlInstanceStatusEnum.STOPPING, instance.getStatus());
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
    }

    @Test
    @DisplayName("运行中实例收到终态回调时落终态、写结束时间并告警")
    void shouldFinishInstanceOnTerminalCallback() {
        EtlJobInstanceDO instance = callbackInstance();
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        EtlCallbackReq req = callbackReq("FAILED");
        req.setErrorMessage("同步失败");

        instanceService.updateByCallback(req);

        assertEquals(EtlInstanceStatusEnum.FAILED, instance.getStatus());
        assertNotNull(instance.getEndTime());
        assertEquals("同步失败", instance.getErrorMessage());
        verify(instanceMapper).updateById(instance);
        verify(alertService).notifyInstanceFinished(instance, EtlInstanceStatusEnum.FAILED);
    }

    @Test
    @DisplayName("停止运行中实例只落 STOPPING，不写 endTime")
    void shouldMarkStoppingWithoutEndTime() {
        EtlJobInstanceDO instance = callbackInstance();
        when(instanceMapper.selectById(1L)).thenReturn(instance);
        when(seaTunnelClient.stopJob("job-1")).thenReturn(Map.of("status", "success"));

        EtlJobInstanceResp resp = instanceService.stop(1L);

        assertEquals(EtlInstanceStatusEnum.STOPPING, resp.getStatus());
        assertNull(resp.getEndTime());
        verify(instanceMapper).updateById(instance);
    }

    @Test
    @DisplayName("引擎停止调用异常时保持原状态并返回业务异常")
    void shouldKeepStatusWhenStopCallFails() {
        EtlJobInstanceDO instance = callbackInstance();
        when(instanceMapper.selectById(1L)).thenReturn(instance);
        when(seaTunnelClient.stopJob("job-1")).thenThrow(new RuntimeException("连接超时"));

        assertThrows(BadRequestException.class, () -> instanceService.stop(1L));
        assertEquals(EtlInstanceStatusEnum.RUNNING, instance.getStatus());
        assertNull(instance.getEndTime());
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
    }

    @Test
    @DisplayName("引擎拒绝停止时保持原状态并返回业务异常")
    void shouldKeepStatusWhenEngineRejectsStop() {
        EtlJobInstanceDO instance = callbackInstance();
        when(instanceMapper.selectById(1L)).thenReturn(instance);
        when(seaTunnelClient.stopJob("job-1")).thenReturn(Map.of("status", "fail", "message",
            "job not running"));

        assertThrows(BadRequestException.class, () -> instanceService.stop(1L));
        assertEquals(EtlInstanceStatusEnum.RUNNING, instance.getStatus());
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
    }

    @Test
    @DisplayName("尚无引擎作业 ID 的实例停止时直接落 STOPPED")
    void shouldStopDirectlyWhenNoEngineJobId() {
        EtlJobInstanceDO instance = callbackInstance();
        instance.setStatus(EtlInstanceStatusEnum.SUBMITTING);
        instance.setEngineJobId(null);
        when(instanceMapper.selectById(1L)).thenReturn(instance);

        EtlJobInstanceResp resp = instanceService.stop(1L);

        assertEquals(EtlInstanceStatusEnum.STOPPED, resp.getStatus());
        assertNotNull(resp.getEndTime());
        verify(seaTunnelClient, never()).stopJob(any());
    }

    /**
     * 构造回调用的运行中实例
     *
     * @return 实例
     */
    private EtlJobInstanceDO callbackInstance() {
        EtlJobInstanceDO instance = new EtlJobInstanceDO();
        instance.setId(1L);
        instance.setJobId(1L);
        instance.setEngineJobId("job-1");
        instance.setStatus(EtlInstanceStatusEnum.RUNNING);
        instance.setStartTime(LocalDateTime.now().minusMinutes(5));
        return instance;
    }

    /**
     * 构造回调请求
     *
     * @param status 引擎状态
     * @return 回调请求
     */
    private EtlCallbackReq callbackReq(String status) {
        EtlCallbackReq req = new EtlCallbackReq();
        req.setEngineJobId("job-1");
        req.setStatus(status);
        return req;
    }
}
