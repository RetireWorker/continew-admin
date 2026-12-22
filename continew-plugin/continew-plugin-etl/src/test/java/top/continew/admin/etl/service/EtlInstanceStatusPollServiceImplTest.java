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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.enums.EtlInstanceStatusEnum;
import top.continew.admin.etl.mapper.EtlDataSourceMapper;
import top.continew.admin.etl.mapper.EtlJobInstanceMapper;
import top.continew.admin.etl.mapper.EtlJobMapper;
import top.continew.admin.etl.model.entity.EtlJobInstanceDO;
import top.continew.admin.etl.service.impl.EtlInstanceStatusPollServiceImpl;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * ETL 实例状态轮询单元测试
 *
 * <p>
 * 覆盖状态机闭合路径：STOPPING 的推进与超时兜底、运行中实例的失联兜底、终态映射。
 * </p>
 *
 * @author continew
 * @since 2026/11/21
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EtlInstanceStatusPollServiceImplTest {

    @Mock
    private EtlJobInstanceMapper instanceMapper;

    @Mock
    private EtlJobMapper jobMapper;

    @Mock
    private EtlDataSourceMapper dataSourceMapper;

    @Mock
    private SeaTunnelEngineClient seaTunnelClient;

    @Mock
    private EtlJobInstanceService instanceService;

    private EtlPluginProperties properties;
    private EtlInstanceStatusPollServiceImpl pollService;

    /**
     * 预热 MyBatis-Plus 实体的 lambda 列缓存
     */
    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        assistant.setCurrentNamespace("top.continew.admin.etl");
        TableInfoHelper.initTableInfo(assistant, EtlJobInstanceDO.class);
    }

    @BeforeEach
    void setUp() {
        properties = new EtlPluginProperties();
        pollService = new EtlInstanceStatusPollServiceImpl(instanceMapper, jobMapper,
            dataSourceMapper, seaTunnelClient, new ObjectMapper(), instanceService, properties);
    }

    @Test
    @DisplayName("停止中实例查到引擎终态时落 CANCELED 并结束")
    void shouldFinishStoppingInstanceWhenEngineReachesTerminalState() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.STOPPING);
        instance.setUpdateTime(LocalDateTime.now().minusMinutes(1));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(seaTunnelClient.queryJob("job-1")).thenReturn(Map.of("jobStatus", "CANCELED"));

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.CANCELED, instance.getStatus());
        assertNotNull(instance.getEndTime());
        verify(instanceMapper).updateById(instance);
        verify(instanceService).handleTerminalStatus(instance, EtlInstanceStatusEnum.STOPPING);
    }

    @Test
    @DisplayName("停止中实例引擎仍 RUNNING 且未超时则保持 STOPPING，不刷新 update_time")
    void shouldKeepStoppingWhenEngineStillRunningAndNotTimedOut() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.STOPPING);
        instance.setUpdateTime(LocalDateTime.now().minusMinutes(1));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(seaTunnelClient.queryJob("job-1")).thenReturn(Map.of("jobStatus", "RUNNING"));

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.STOPPING, instance.getStatus());
        assertNull(instance.getEndTime());
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
        verify(instanceService, never()).handleTerminalStatus(any(), any());
    }

    @Test
    @DisplayName("停止中实例超过阈值仍未结束则落 STOPPED 并触发后置告警")
    void shouldMarkStoppedWhenStopTimesOut() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.STOPPING);
        instance.setUpdateTime(LocalDateTime.now().minusMinutes(30));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(seaTunnelClient.queryJob("job-1")).thenReturn(Map.of("jobStatus", "RUNNING"));

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.STOPPED, instance.getStatus());
        assertNotNull(instance.getEndTime());
        assertTrue(instance.getErrorMessage().contains("停止超时"));
        verify(instanceService).handleTerminalStatus(instance, EtlInstanceStatusEnum.STOPPING);
    }

    @Test
    @DisplayName("停止中实例引擎查不到状态且超过阈值同样落 STOPPED")
    void shouldMarkStoppedWhenEngineStateMissing() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.STOPPING);
        instance.setUpdateTime(LocalDateTime.now().minusMinutes(30));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(seaTunnelClient.queryJob("job-1")).thenReturn(Map.of("status", "fail"));
        when(seaTunnelClient.findFinishedJob("job-1")).thenReturn(null);

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.STOPPED, instance.getStatus());
        verify(instanceService).handleTerminalStatus(instance, EtlInstanceStatusEnum.STOPPING);
    }

    @Test
    @DisplayName("运行中实例超过失联时长无状态进展则落 FAILED")
    void shouldMarkFailedWhenRunningInstanceLost() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.RUNNING);
        instance.setUpdateTime(LocalDateTime.now().minusHours(25));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(seaTunnelClient.queryJob("job-1")).thenThrow(new RuntimeException("连接被拒绝"));
        when(seaTunnelClient.findFinishedJob("job-1")).thenReturn(null);

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.FAILED, instance.getStatus());
        assertNotNull(instance.getEndTime());
        assertTrue(instance.getErrorMessage().contains("失联"));
        verify(instanceService).handleTerminalStatus(instance, EtlInstanceStatusEnum.RUNNING);
    }

    @Test
    @DisplayName("运行中实例尚无 engineJobId 且超过失联时长则落 FAILED")
    void shouldMarkFailedWhenEngineJobIdMissingTooLong() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.RUNNING);
        instance.setEngineJobId(null);
        instance.setUpdateTime(null);
        instance.setStartTime(LocalDateTime.now().minusHours(25));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.FAILED, instance.getStatus());
        assertTrue(instance.getErrorMessage().contains("未获得引擎作业 ID"));
        verify(seaTunnelClient, never()).queryJob(any());
    }

    @Test
    @DisplayName("运行中实例尚无 engineJobId 但未到失联时长则继续等待")
    void shouldWaitWhenEngineJobIdMissingWithinGracePeriod() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.RUNNING);
        instance.setEngineJobId(null);
        instance.setUpdateTime(LocalDateTime.now().minusMinutes(5));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.RUNNING, instance.getStatus());
        verify(instanceMapper, never()).updateById(any(EtlJobInstanceDO.class));
    }

    @Test
    @DisplayName("运行中实例引擎返回 FINISHED 时落 SUCCESS 并结束")
    void shouldFinishRunningInstanceWhenEngineFinished() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.RUNNING);
        instance.setUpdateTime(LocalDateTime.now().minusMinutes(1));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(seaTunnelClient.queryJob("job-1")).thenReturn(Map.of("jobStatus", "FINISHED"));

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.SUCCESS, instance.getStatus());
        assertNotNull(instance.getEndTime());
        verify(instanceMapper).updateById(instance);
        verify(instanceService).handleTerminalStatus(instance, EtlInstanceStatusEnum.RUNNING);
    }

    @Test
    @DisplayName("运行中实例引擎返回 RUNNING 时仅刷新引擎状态，不触发终态处理")
    void shouldRefreshEngineStatusForRunningInstance() {
        EtlJobInstanceDO instance = instance(EtlInstanceStatusEnum.RUNNING);
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(seaTunnelClient.queryJob("job-1")).thenReturn(Map.of("jobStatus", "RUNNING"));

        pollService.pollRunningInstances();

        assertEquals(EtlInstanceStatusEnum.RUNNING, instance.getStatus());
        assertEquals("RUNNING", instance.getEngineStatus());
        verify(instanceMapper).updateById(instance);
        verify(instanceService, never()).handleTerminalStatus(any(), any());
    }

    /**
     * 构造运行中的实例
     *
     * @param status 实例状态
     * @return 实例
     */
    private EtlJobInstanceDO instance(EtlInstanceStatusEnum status) {
        EtlJobInstanceDO instance = new EtlJobInstanceDO();
        instance.setId(1L);
        instance.setJobId(1L);
        instance.setEngineJobId("job-1");
        instance.setStatus(status);
        instance.setStartTime(LocalDateTime.now().minusMinutes(10));
        instance.setUpdateTime(LocalDateTime.now().minusMinutes(1));
        return instance;
    }
}
